package io.github.sirionero.mycar.shizuku

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import androidx.annotation.Keep
import java.io.FileOutputStream
import kotlin.system.exitProcess

/**
 * Shizuku UserService running under the shell UID (2000), which holds CAPTURE_AUDIO_OUTPUT,
 * RECORD_AUDIO, and MODIFY_AUDIO_ROUTING on Android 12+.
 *
 * Supports two capture modes without requiring MediaProjection ("Share màn hình"):
 * - [MODE_AUDIO_POLICY]: registers a shell AudioPolicy capturing MEDIA/GAME/UNKNOWN usages
 *   (and NAVIGATION/ASSISTANCE guidance) directly to an AudioRecord sink, automatically falling
 *   back to [MODE_REMOTE_SUBMIX] if the ROM blocks hidden AudioPolicy APIs.
 * - [MODE_REMOTE_SUBMIX]: records [MediaRecorder.AudioSource.REMOTE_SUBMIX] directly (like scrcpy),
 *   capturing all playback including navigation voice while silencing the phone's speaker.
 */
@Keep
class ShizukuAudioService @Keep constructor(
    private val context: Context?,
) : IShizukuAudioService.Stub() {

    constructor() : this(null)

    init {
        runCatching { org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("L") }
            .onFailure { Log.w(TAG, "HiddenApiBypass failed: ${it.message}") }
    }

    @Volatile private var activeRecord: AudioRecord? = null
    @Volatile private var registeredPolicy: Any? = null
    @Volatile private var policyAudioManager: AudioManager? = null
    @Volatile private var pumpThread: Thread? = null
    @Volatile private var guidanceRecord: AudioRecord? = null
    @Volatile private var guidancePolicy: Any? = null
    @Volatile private var guidanceAudioManager: AudioManager? = null
    @Volatile private var guidancePumpThread: Thread? = null
    @Volatile private var activeModeName: String = ""
    @Volatile private var lastErr: String = ""
    private var policyThread: HandlerThread? = null

    override fun destroy() {
        stopGuidance()
        stop()
        exitProcess(0)
    }

    override fun activeMode(): String = activeModeName

    override fun lastError(): String = lastErr

    override fun start(mode: Int, sampleRate: Int, channels: Int): ParcelFileDescriptor? {
        stop()
        lastErr = ""
        activeModeName = ""
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            lastErr = "requires Android 12+"
            return null
        }
        val baseCtx = context ?: systemContext() ?: run {
            lastErr = "no context available"
            return null
        }
        val shellCtx = ShellContext(baseCtx)
        val chunkBytes = (sampleRate / 50) * channels * 2

        val recorder: AudioRecord? = if (mode == MODE_AUDIO_POLICY) {
            tryStartAudioPolicy(shellCtx, sampleRate, channels, chunkBytes)
                ?.also { activeModeName = "audio_policy" }
                ?: run {
                    Log.w(TAG, "AudioPolicy failed ($lastErr); falling back to REMOTE_SUBMIX")
                    tryStartRemoteSubmix(shellCtx, sampleRate, channels, chunkBytes)
                        ?.also { activeModeName = "remote_submix (fallback)" }
                }
        } else {
            tryStartRemoteSubmix(shellCtx, sampleRate, channels, chunkBytes)
                ?.also { activeModeName = "remote_submix" }
        }

        if (recorder == null) {
            return null
        }

        return try {
            val (readFd, writeFd) = ParcelFileDescriptor.createPipe()
            activeRecord = recorder
            pumpThread = Thread({
                pumpLoop(recorder, writeFd, chunkBytes)
                if (activeRecord === recorder) {
                    Log.i(TAG, "capture pipe closed; stopping")
                    stop()
                }
            }, "mycar-shizuku-audio").apply { start() }
            readFd
        } catch (e: Throwable) {
            lastErr = "pipe failed: ${e.javaClass.simpleName}: ${e.message}"
            Log.w(TAG, lastErr, e)
            stop()
            null
        }
    }

    @SuppressLint("MissingPermission", "WrongConstant")
    private fun tryStartRemoteSubmix(
        shellCtx: Context,
        sampleRate: Int,
        channels: Int,
        chunkBytes: Int,
    ): AudioRecord? {
        return try {
            val channelMask = if (channels == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(channelMask)
                .build()
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
            val record = AudioRecord.Builder()
                .setContext(shellCtx)
                .setAudioSource(MediaRecorder.AudioSource.REMOTE_SUBMIX)
                .setAudioFormat(format)
                .setBufferSizeInBytes(maxOf(chunkBytes * 8, minBuf))
                .build()
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                lastErr = "REMOTE_SUBMIX AudioRecord not initialized"
                return null
            }
            record.startRecording()
            record
        } catch (e: Throwable) {
            lastErr = "REMOTE_SUBMIX failed: ${e.javaClass.simpleName}: ${e.message}"
            Log.w(TAG, lastErr, e)
            null
        }
    }

    override fun startGuidance(sampleRate: Int, channels: Int): ParcelFileDescriptor? {
        stopGuidance()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val baseCtx = context ?: systemContext() ?: return null
        val shellCtx = ShellContext(baseCtx)
        val chunkBytes = (sampleRate / 50) * channels * 2
        val usages = intArrayOf(
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
            AudioAttributes.USAGE_ASSISTANT,
        )
        val opened = openAudioPolicy(shellCtx, sampleRate, channels, usages) ?: return null
        val (record, policy, am) = opened
        return try {
            val (readFd, writeFd) = ParcelFileDescriptor.createPipe()
            guidanceRecord = record
            guidancePolicy = policy
            guidanceAudioManager = am
            guidancePumpThread = Thread({
                pumpLoop(record, writeFd, chunkBytes) { guidanceRecord === record }
                if (guidanceRecord === record) {
                    stopGuidance()
                }
            }, "mycar-shizuku-guidance").apply { start() }
            readFd
        } catch (e: Throwable) {
            Log.w(TAG, "guidance pipe failed", e)
            runCatching { record.stop() }
            runCatching { record.release() }
            unregisterPolicy(am, policy)
            null
        }
    }

    @Synchronized
    override fun stopGuidance() {
        val r = guidanceRecord
        guidanceRecord = null
        guidancePumpThread = null
        if (r != null) {
            runCatching { r.stop() }
            runCatching { r.release() }
        }
        val policy = guidancePolicy
        val am = guidanceAudioManager
        guidancePolicy = null
        guidanceAudioManager = null
        if (policy != null && am != null) {
            unregisterPolicy(am, policy)
        }
    }

    private fun tryStartAudioPolicy(
        shellCtx: Context,
        sampleRate: Int,
        channels: Int,
        @Suppress("UNUSED_PARAMETER") chunkBytes: Int,
    ): AudioRecord? {
        val usages = intArrayOf(
            AudioAttributes.USAGE_MEDIA,
            AudioAttributes.USAGE_GAME,
            AudioAttributes.USAGE_UNKNOWN,
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
            AudioAttributes.USAGE_ASSISTANT,
        )
        val opened = openAudioPolicy(shellCtx, sampleRate, channels, usages) ?: return null
        registeredPolicy = opened.second
        policyAudioManager = opened.third
        return opened.first
    }

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi", "MissingPermission")
    private fun openAudioPolicy(
        shellCtx: Context,
        sampleRate: Int,
        channels: Int,
        usages: IntArray,
    ): Triple<AudioRecord, Any, AudioManager>? {
        var policy: Any? = null
        var am: AudioManager? = null
        return try {
            am = shellCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return null.also { failPolicy("AudioManager unavailable") }

            val channelMask = if (channels == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(channelMask)
                .build()

            val mixingRuleClass = Class.forName("android.media.audiopolicy.AudioMixingRule")
            val mixingRuleBuilderClass = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
            val ruleMatchUsage = mixingRuleClass.getField("RULE_MATCH_ATTRIBUTE_USAGE").getInt(null)
            val ruleBuilder = mixingRuleBuilderClass.getDeclaredConstructor().newInstance()
            val addRule = mixingRuleBuilderClass.getMethod(
                "addRule",
                AudioAttributes::class.java,
                Int::class.javaPrimitiveType,
            )
            for (u in usages) {
                val attrs = AudioAttributes.Builder().setUsage(u).build()
                addRule.invoke(ruleBuilder, attrs, ruleMatchUsage)
            }
            val mixingRule = mixingRuleBuilderClass.getMethod("build").invoke(ruleBuilder)

            val audioMixClass = Class.forName("android.media.audiopolicy.AudioMix")
            val audioMixBuilderClass = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
            val routeLoopBack = audioMixClass.getField("ROUTE_FLAG_LOOP_BACK").getInt(null)
            val mixBuilder = audioMixBuilderClass.getDeclaredConstructor(mixingRuleClass).newInstance(mixingRule)
            audioMixBuilderClass.getMethod("setFormat", AudioFormat::class.java).invoke(mixBuilder, format)
            audioMixBuilderClass.getMethod("setRouteFlags", Int::class.javaPrimitiveType).invoke(mixBuilder, routeLoopBack)
            val audioMix = audioMixBuilderClass.getMethod("build").invoke(mixBuilder)

            val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
            val policyBuilderClass = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
            val policyBuilder = policyBuilderClass.getDeclaredConstructor(Context::class.java).newInstance(shellCtx)
            policyBuilderClass.getMethod("addMix", audioMixClass).invoke(policyBuilder, audioMix)
            val looper = ensurePolicyLooper()
            policyBuilderClass.getMethod("setLooper", Looper::class.java).invoke(policyBuilder, looper)
            policy = policyBuilderClass.getMethod("build").invoke(policyBuilder)

            val regResult = am.javaClass.getMethod("registerAudioPolicy", policyClass).invoke(am, policy) as? Int ?: -1
            if (regResult != 0) {
                return null.also { failPolicy("registerAudioPolicy returned $regResult") }
            }

            val record = policyClass.getMethod("createAudioRecordSink", audioMixClass).invoke(policy, audioMix) as? AudioRecord
            if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
                record?.release()
                unregisterPolicy(am, policy)
                return null.also { failPolicy("createAudioRecordSink returned uninitialized AudioRecord") }
            }

            record.startRecording()
            Triple(record, policy, am)
        } catch (e: Throwable) {
            if (policy != null && am != null) {
                unregisterPolicy(am, policy)
            }
            val cause = e.cause ?: e
            failPolicy("AudioPolicy failed: ${cause.javaClass.simpleName}: ${cause.message}")
            null
        }
    }

    private fun unregisterPolicy(am: AudioManager, policy: Any) {
        runCatching {
            val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
            am.javaClass.getMethod("unregisterAudioPolicyAsync", policyClass).invoke(am, policy)
        }
    }

    private fun failPolicy(msg: String): AudioRecord? {
        lastErr = msg
        Log.w(TAG, msg)
        return null
    }

    private fun ensurePolicyLooper(): Looper {
        val existing = policyThread
        if (existing != null && existing.isAlive) return existing.looper
        return HandlerThread("mycar-shizuku-policy").apply { start() }.also { policyThread = it }.looper
    }

    private fun pumpLoop(
        record: AudioRecord,
        writeFd: ParcelFileDescriptor,
        chunkBytes: Int,
        keepGoing: () -> Boolean = { activeRecord === record },
    ) {
        val buf = ByteArray(chunkBytes)
        try {
            FileOutputStream(writeFd.fileDescriptor).use { out ->
                while (keepGoing()) {
                    val n = record.read(buf, 0, buf.size)
                    if (n > 0) {
                        out.write(buf, 0, n)
                    } else if (n < 0) {
                        Log.w(TAG, "AudioRecord.read returned $n")
                        break
                    }
                }
            }
        } catch (_: Throwable) {
            // Read side closed the pipe.
        } finally {
            runCatching { writeFd.close() }
        }
    }

    @Synchronized
    override fun stop() {
        val r = activeRecord
        activeRecord = null
        pumpThread = null
        if (r != null) {
            runCatching { r.stop() }
            runCatching { r.release() }
        }
        val policy = registeredPolicy
        val am = policyAudioManager
        registeredPolicy = null
        policyAudioManager = null
        if (policy != null && am != null) {
            runCatching {
                val policyClass = Class.forName("android.media.audiopolicy.AudioPolicy")
                am.javaClass.getMethod("unregisterAudioPolicyAsync", policyClass).invoke(am, policy)
            }
        }
        activeModeName = ""
    }

    @SuppressLint("PrivateApi")
    private fun systemContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val inst = at.getMethod("currentActivityThread").invoke(null)
            ?: at.getMethod("systemMain").invoke(null)
        at.getMethod("getSystemContext").invoke(inst) as? Context
    }.getOrNull()

    /** Attributes AudioRecord / AudioPolicy calls to `com.android.shell` (UID 2000) on Android 12+. */
    private class ShellContext(base: Context) : ContextWrapper(base) {
        private val shellAttribution: AttributionSource = AttributionSource.Builder(Process.myUid())
            .setPackageName(SHELL_PACKAGE)
            .build()

        override fun getPackageName(): String = SHELL_PACKAGE

        override fun getOpPackageName(): String = SHELL_PACKAGE

        override fun getAttributionSource(): AttributionSource = shellAttribution
    }

    companion object {
        private const val TAG = "MyCarShizukuAudio"
        private const val SHELL_PACKAGE = "com.android.shell"
        const val MODE_AUDIO_POLICY = 1
        const val MODE_REMOTE_SUBMIX = 2
    }
}
