package io.github.sirionero.mycar.audio

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.BuildConfig
import io.github.sirionero.mycar.MyCarLog
import io.github.sirionero.mycar.shizuku.IShizukuAudioService
import io.github.sirionero.mycar.shizuku.ShizukuAudioService
import io.github.sirionero.mycar.shizuku.ShizukuHelper
import java.io.FileInputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Optional Shizuku-based car audio capture client.
 * Eliminates the MediaProjection ("Share màn hình") consent dialog when Shizuku is running
 * on Android 12+, supports both AudioPolicy (with automatic REMOTE_SUBMIX fallback) and direct
 * REMOTE_SUBMIX, and falls back to MediaProjection whenever Shizuku is unavailable.
 */
object ShizukuAudioCapture {
    enum class Mode(val id: String, val serviceMode: Int) {
        OFF("off", 0),
        REMOTE_SUBMIX("remote_submix", ShizukuAudioService.MODE_REMOTE_SUBMIX),
        AUDIO_POLICY("audio_policy", ShizukuAudioService.MODE_AUDIO_POLICY),
        ;

        companion object {
            fun byId(id: String?): Mode = entries.firstOrNull { it.id == id } ?: OFF
        }
    }

    private const val KEY_MODE = "shizuku_audio_mode"
    private const val BIND_TIMEOUT_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _mode = MutableStateFlow(Mode.OFF)
    val mode: StateFlow<Mode> = _mode.asStateFlow()

    private val _activeStatus = MutableStateFlow("")
    val activeStatus: StateFlow<String> = _activeStatus.asStateFlow()

    @Volatile private var appCtx: Context? = null
    @Volatile private var service: IShizukuAudioService? = null
    @Volatile private var boundConn: ServiceConnection? = null
    @Volatile private var boundArgs: Shizuku.UserServiceArgs? = null
    @Volatile private var running = false
    @Volatile private var readFd: ParcelFileDescriptor? = null
    @Volatile private var readerThread: Thread? = null

    fun init(context: Context) {
        val ctx = context.applicationContext.also { appCtx = it }
        _mode.value = Mode.byId(AppSettings.getString(ctx, KEY_MODE, Mode.OFF.id))
        runCatching {
            Shizuku.addBinderDeadListener {
                service = null
                boundConn = null
                if (running) {
                    MyCarLog.w("shizuku-audio: binder died during capture")
                    stop()
                    CarAudio.captureStopped()
                }
            }
        }
    }

    fun setMode(context: Context, value: Mode) {
        _mode.value = value
        AppSettings.putString(context.applicationContext, KEY_MODE, value.id)
    }

    /**
     * Attempts to start Shizuku audio capture for the current [mode].
     * Returns `true` if capture startup has been claimed (either succeeds and calls
     * [CarAudio.captureStarted], or invokes [onFallback] on failure).
     * Returns `false` synchronously when Shizuku audio is off, unsupported, or not ready.
     */
    fun tryStart(onFallback: () -> Unit): Boolean {
        val selected = _mode.value
        val ctx = appCtx ?: return false
        if (selected == Mode.OFF) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            MyCarLog.i("shizuku-audio: Android < 12; falling back to MediaProjection")
            return false
        }
        if (ShizukuHelper.status(ctx) != ShizukuHelper.Status.READY) {
            MyCarLog.i("shizuku-audio: Shizuku not ready; falling back to MediaProjection")
            return false
        }

        stop()
        running = true
        scope.launch {
            val stub = bindService(ctx)
            if (!running) {
                return@launch
            }
            if (stub == null) {
                running = false
                MyCarLog.w("shizuku-audio: service bind failed; falling back to MediaProjection")
                withContext(Dispatchers.Main) { onFallback() }
                return@launch
            }

            val rate = CarAudio.sampleRate
            val channels = CarAudio.channels
            val fd = runCatching { stub.start(selected.serviceMode, rate, channels) }.getOrNull()
            if (!running) {
                runCatching { fd?.close() }
                runCatching { stub.stop() }
                return@launch
            }
            if (fd == null) {
                val err = runCatching { stub.lastError() }.getOrDefault("unknown")
                MyCarLog.w("shizuku-audio: start(${selected.id}) failed: $err; falling back to MediaProjection")
                running = false
                withContext(Dispatchers.Main) { onFallback() }
                return@launch
            }

            val active = runCatching { stub.activeMode() }.getOrDefault(selected.id)
            var statusLabel = active
            if (active == "audio_policy" && guidanceConsumer != null) {
                val gFd = runCatching { stub.startGuidance(rate, 1) }.getOrNull()
                if (gFd != null) {
                    statusLabel = "audio_policy (MEDIA + GUIDANCE)"
                    startGuidanceReader(gFd, rate)
                }
            }
            _activeStatus.value = statusLabel
            MyCarLog.i("audio: Shizuku capture started ($statusLabel) at ${rate}Hz x$channels")
            readFd = fd
            CarAudio.captureStarted()
            startReader(fd, rate, channels)
        }
        return true
    }

    private fun startReader(fd: ParcelFileDescriptor, sampleRate: Int, channels: Int) {
        val chunkBytes = (sampleRate / 50) * channels * 2
        val thread = Thread({
            val buf = ByteArray(chunkBytes)
            var peak = 0
            var peakReportAt = System.currentTimeMillis() + 3_000L
            try {
                FileInputStream(fd.fileDescriptor).use { input ->
                    while (running) {
                        val n = input.read(buf, 0, buf.size)
                        if (n <= 0) break
                        var piecePeak = 0
                        var i = 0
                        while (i + 1 < n) {
                            val lo = buf[i].toInt() and 0xFF
                            val hi = buf[i + 1].toInt()
                            val sample = (hi shl 8) or lo
                            val abs = if (sample == -32768) 32767 else kotlin.math.abs(sample)
                            if (abs > piecePeak) piecePeak = abs
                            i += 2
                        }
                        if (piecePeak > peak) peak = piecePeak
                        val level = peak / 32768f
                        val now = System.currentTimeMillis()
                        if (now >= peakReportAt) {
                            MyCarLog.i("audio: peak %.3f".format(level))
                            peak = 0
                            peakReportAt = now + 3_000L
                        }
                        CarAudio.deliver(buf, n, level)
                    }
                }
            } catch (_: Throwable) {
                // Pipe closed during stop().
            } finally {
                val endedUnexpectedly = running
                stop()
                if (endedUnexpectedly) {
                    MyCarLog.w("shizuku-audio: capture pipe ended")
                    CarAudio.captureStopped()
                }
            }
        }, "mycar-shizuku-audio-in")
        readerThread = thread
        thread.start()
    }

    @Volatile private var guidanceFd: ParcelFileDescriptor? = null

    private fun startGuidanceReader(fd: ParcelFileDescriptor, sampleRate: Int) {
        guidanceFd = fd
        val chunkBytes = (sampleRate / 50) * 2
        Thread({
            val buf = ByteArray(chunkBytes)
            try {
                FileInputStream(fd.fileDescriptor).use { input ->
                    while (running && guidanceFd === fd) {
                        val n = input.read(buf, 0, buf.size)
                        if (n <= 0) break
                        // Forward non-silent chunks to the car's GUIDANCE channel when available;
                        // falls back silently to the media mix if no guidance sink is attached.
                        var nonZero = false
                        var i = 0
                        while (i + 1 < n) {
                            if (buf[i].toInt() != 0 || buf[i + 1].toInt() != 0) {
                                nonZero = true
                                break
                            }
                            i += 2
                        }
                        if (nonZero) {
                            guidanceConsumer?.invoke(buf, n)
                        }
                    }
                }
            } catch (_: Throwable) {
                // Pipe closed during stop().
            } finally {
                runCatching { fd.close() }
                if (guidanceFd === fd) guidanceFd = null
            }
        }, "mycar-shizuku-guidance-in").start()
    }

    @Volatile var guidanceConsumer: ((ByteArray, Int) -> Unit)? = null

    fun stop() {
        running = false
        val fd = readFd
        readFd = null
        readerThread = null
        if (fd != null) {
            runCatching { fd.close() }
        }
        val gFd = guidanceFd
        guidanceFd = null
        if (gFd != null) {
            runCatching { gFd.close() }
        }
        val stub = service
        if (stub != null) {
            runCatching { stub.stopGuidance() }
            runCatching { stub.stop() }
        }
        _activeStatus.value = ""
    }

    private suspend fun bindService(context: Context): IShizukuAudioService? {
        service?.takeIf { it.asBinder().pingBinder() }?.let { return it }
        val appPkg = context.packageName
        val args = Shizuku.UserServiceArgs(
            ComponentName(appPkg, ShizukuAudioService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("mycar_audio")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val deferred = CompletableDeferred<IShizukuAudioService?>()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null && binder.pingBinder()) {
                    val stub = IShizukuAudioService.Stub.asInterface(binder)
                    service = stub
                    if (!deferred.isCompleted) deferred.complete(stub)
                } else if (!deferred.isCompleted) {
                    deferred.complete(null)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
                boundConn = null
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }
        boundArgs = args
        boundConn = conn

        val started = withContext(Dispatchers.Main) {
            runCatching {
                Shizuku.bindUserService(args, conn)
                true
            }.onFailure {
                MyCarLog.w("shizuku-audio: bindUserService failed: ${it.message}")
            }.getOrDefault(false)
        }
        if (!started) return null

        val connected = withTimeoutOrNull(BIND_TIMEOUT_MS) { deferred.await() }
        if (connected == null) {
            withContext(Dispatchers.Main) {
                runCatching { Shizuku.unbindUserService(args, conn, true) }
            }
            boundConn = null
        }
        return connected
    }
}
