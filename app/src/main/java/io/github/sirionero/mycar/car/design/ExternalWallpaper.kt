package io.github.sirionero.mycar.car.design

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.sirionero.mycar.AppSettings
import io.github.sirionero.mycar.MyCarLog
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class WallpaperCrop(val srcX: Int, val srcY: Int, val srcW: Int, val srcH: Int)

/** Computes a center-crop source rectangle matching the aspect ratio of [dstWidth] x [dstHeight]. */
internal fun computeCenterCrop(srcWidth: Int, srcHeight: Int, dstWidth: Float, dstHeight: Float): WallpaperCrop {
    if (srcWidth <= 0 || srcHeight <= 0 || dstWidth <= 0f || dstHeight <= 0f) {
        return WallpaperCrop(0, 0, srcWidth.coerceAtLeast(1), srcHeight.coerceAtLeast(1))
    }
    val scale = max(dstWidth / srcWidth, dstHeight / srcHeight)
    val srcW = (dstWidth / scale).roundToInt().coerceIn(1, srcWidth)
    val srcH = (dstHeight / scale).roundToInt().coerceIn(1, srcHeight)
    val srcX = ((srcWidth - srcW) / 2).coerceAtLeast(0)
    val srcY = ((srcHeight - srcH) / 2).coerceAtLeast(0)
    return WallpaperCrop(srcX, srcY, srcW, srcH)
}

/** Parses Bing HPImageArchive JSON wallpaper URLs without relying on Android `org.json` stubs. */
internal fun parseBingWallpaperUrls(json: String): List<String> {
    val pattern = Regex(""""url"\s*:\s*"([^"]+)"""")
    return pattern.findAll(json)
        .map { match ->
            match.groupValues[1]
                .replace("\\/", "/")
                .replace("\\u0026", "&")
                .trim()
        }
        .mapNotNull { raw ->
            when {
                raw.startsWith("/") -> "https://www.bing.com$raw"
                raw.startsWith("http://") || raw.startsWith("https://") -> raw
                else -> null
            }
        }
        .distinct()
        .toList()
}

/** Separable sliding-window box blur approximating a Gaussian blur on opaque ARGB pixels. */
internal fun boxBlurPixels(src: IntArray, width: Int, height: Int, radius: Int, passes: Int = 3): IntArray {
    if (radius <= 0 || width <= 1 || height <= 1 || src.size < width * height) {
        return src.copyOf()
    }
    val r = radius.coerceIn(1, 25)
    val div = r * 2 + 1
    var current = src.copyOf()
    var temp = IntArray(width * height)

    repeat(passes.coerceAtLeast(1)) {
        // Horizontal pass
        for (y in 0 until height) {
            val rowOffset = y * width
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (k in -r..r) {
                val px = current[rowOffset + k.coerceIn(0, width - 1)]
                sumR += (px shr 16) and 0xFF
                sumG += (px shr 8) and 0xFF
                sumB += px and 0xFF
            }
            for (x in 0 until width) {
                temp[rowOffset + x] = (0xFF shl 24) or
                    ((sumR / div) shl 16) or
                    ((sumG / div) shl 8) or
                    (sumB / div)
                val outPx = current[rowOffset + (x - r).coerceIn(0, width - 1)]
                val inPx = current[rowOffset + (x + r + 1).coerceIn(0, width - 1)]
                sumR += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                sumG += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                sumB += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
        // Vertical pass
        for (x in 0 until width) {
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (k in -r..r) {
                val px = temp[k.coerceIn(0, height - 1) * width + x]
                sumR += (px shr 16) and 0xFF
                sumG += (px shr 8) and 0xFF
                sumB += px and 0xFF
            }
            for (y in 0 until height) {
                current[y * width + x] = (0xFF shl 24) or
                    ((sumR / div) shl 16) or
                    ((sumG / div) shl 8) or
                    (sumB / div)
                val outPx = temp[(y - r).coerceIn(0, height - 1) * width + x]
                val inPx = temp[(y + r + 1).coerceIn(0, height - 1) * width + x]
                sumR += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                sumG += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                sumB += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
    }
    return current
}

/**
 * Manages an external/custom car wallpaper loaded from the phone gallery, a direct image URL,
 * or Bing Daily HD wallpapers, cached offline under `filesDir/wallpapers/custom_source.jpg`.
 */
object ExternalWallpaper {
    private const val KEY_DIM = "car_wallpaper_custom_dim"
    private const val KEY_BLUR = "car_wallpaper_custom_blur"
    private const val KEY_URL = "car_wallpaper_custom_url"
    private const val KEY_AUTO_BING = "car_wallpaper_auto_bing"
    private const val KEY_BING_DAY = "car_wallpaper_bing_day"
    private const val KEY_BING_IDX = "car_wallpaper_bing_idx"

    private const val DEFAULT_DIM = 0.25f
    private const val MAX_DIM = 0.80f
    private const val MAX_BLUR = 25
    private const val MAX_BYTES = 20 * 1024 * 1024
    private const val MAX_DIMENSION = 1920
    private const val BLUR_MAX_DIMENSION = 640
    private const val BING_ARCHIVE_URL = "https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=vi-VN"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private var initialized = false
    private var blurJob: Job? = null

    @Volatile
    private var sourceBitmap: Bitmap? = null

    private val _bitmap = MutableStateFlow<ImageBitmap?>(null)
    val bitmap: StateFlow<ImageBitmap?> = _bitmap.asStateFlow()

    private val _hasCustomImage = MutableStateFlow(false)
    val hasCustomImage: StateFlow<Boolean> = _hasCustomImage.asStateFlow()

    private val _dim = MutableStateFlow(DEFAULT_DIM)
    val dim: StateFlow<Float> = _dim.asStateFlow()

    private val _blur = MutableStateFlow(0)
    val blur: StateFlow<Int> = _blur.asStateFlow()

    private val _autoDailyBing = MutableStateFlow(false)
    val autoDailyBing: StateFlow<Boolean> = _autoDailyBing.asStateFlow()

    private val _lastUrl = MutableStateFlow("")
    val lastUrl: StateFlow<String> = _lastUrl.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow(false)
    val error: StateFlow<Boolean> = _error.asStateFlow()

    private fun wallpaperFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "wallpapers")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "custom_source.jpg")
    }

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        _dim.value = AppSettings.getString(app, KEY_DIM, DEFAULT_DIM.toString()).toFloatOrNull()?.coerceIn(0f, MAX_DIM) ?: DEFAULT_DIM
        _blur.value = AppSettings.getString(app, KEY_BLUR, "0").toIntOrNull()?.coerceIn(0, MAX_BLUR) ?: 0
        _lastUrl.value = AppSettings.getString(app, KEY_URL, "")
        _autoDailyBing.value = AppSettings.getString(app, KEY_AUTO_BING, "false").toBoolean()

        scope.launch {
            val file = wallpaperFile(app)
            if (file.exists() && file.length() > 0L) {
                val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
                if (decoded != null) {
                    sourceBitmap = decoded
                    _hasCustomImage.value = true
                    _bitmap.value = rebuildRenderedBitmap(decoded, _blur.value)
                }
            }
            val today = LocalDate.now().toString()
            val savedDay = AppSettings.getString(app, KEY_BING_DAY, "")
            if (_autoDailyBing.value && savedDay != today) {
                fetchBingDaily(app, advanceIndex = false, selectWallpaper = false)
            }
        }
    }

    fun importFromUri(context: Context, uri: Uri) {
        val app = context.applicationContext
        _loading.value = true
        _error.value = false
        scope.launch {
            val ok = runCatching {
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching false
                val decoded = decodeAndSave(app, bytes) ?: return@runCatching false
                applyDecoded(decoded)
                WallpaperSetting.set(Wallpapers.CUSTOM)
                true
            }.onFailure {
                MyCarLog.w("wallpaper: failed to import from gallery: ${it.message}")
            }.getOrDefault(false)
            _loading.value = false
            _error.value = !ok
        }
    }

    fun importFromUrl(context: Context, url: String) {
        val app = context.applicationContext
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty() || (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://"))) {
            _error.value = true
            return
        }
        _lastUrl.value = cleanUrl
        AppSettings.putString(app, KEY_URL, cleanUrl)
        _loading.value = true
        _error.value = false
        scope.launch {
            val ok = runCatching {
                val bytes = downloadBytes(cleanUrl) ?: return@runCatching false
                val decoded = decodeAndSave(app, bytes) ?: return@runCatching false
                applyDecoded(decoded)
                WallpaperSetting.set(Wallpapers.CUSTOM)
                true
            }.onFailure {
                MyCarLog.w("wallpaper: failed to import from URL: ${it.message}")
            }.getOrDefault(false)
            _loading.value = false
            _error.value = !ok
        }
    }

    fun fetchBingDaily(context: Context, advanceIndex: Boolean = true, selectWallpaper: Boolean = true) {
        val app = context.applicationContext
        _loading.value = true
        _error.value = false
        scope.launch {
            val ok = runCatching {
                val jsonBytes = downloadBytes(BING_ARCHIVE_URL) ?: return@runCatching false
                val urls = parseBingWallpaperUrls(jsonBytes.toString(Charsets.UTF_8))
                if (urls.isEmpty()) return@runCatching false
                val prevIdx = AppSettings.getString(app, KEY_BING_IDX, "0").toIntOrNull()?.coerceAtLeast(0) ?: 0
                val targetIdx = prevIdx % urls.size
                val imageUrl = urls[targetIdx]
                val imageBytes = downloadBytes(imageUrl) ?: return@runCatching false
                val decoded = decodeAndSave(app, imageBytes) ?: return@runCatching false
                applyDecoded(decoded)
                AppSettings.putString(app, KEY_BING_DAY, LocalDate.now().toString())
                if (advanceIndex) {
                    AppSettings.putString(app, KEY_BING_IDX, ((targetIdx + 1) % urls.size).toString())
                }
                if (selectWallpaper) WallpaperSetting.set(Wallpapers.CUSTOM)
                MyCarLog.i("wallpaper: loaded Bing HD wallpaper #$targetIdx")
                true
            }.onFailure {
                MyCarLog.w("wallpaper: failed to fetch Bing wallpaper: ${it.message}")
            }.getOrDefault(false)
            _loading.value = false
            _error.value = !ok
        }
    }

    fun setDim(context: Context, value: Float) {
        val clamped = value.coerceIn(0f, MAX_DIM)
        _dim.value = clamped
        AppSettings.putString(context.applicationContext, KEY_DIM, clamped.toString())
    }

    fun setBlur(context: Context, radius: Int) {
        val clamped = radius.coerceIn(0, MAX_BLUR)
        if (_blur.value == clamped && _bitmap.value != null) return
        _blur.value = clamped
        AppSettings.putString(context.applicationContext, KEY_BLUR, clamped.toString())
        val source = sourceBitmap ?: return
        blurJob?.cancel()
        blurJob = scope.launch(Dispatchers.Default) {
            _bitmap.value = rebuildRenderedBitmap(source, clamped)
        }
    }

    fun setAutoDailyBing(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        _autoDailyBing.value = enabled
        AppSettings.putString(app, KEY_AUTO_BING, enabled.toString())
        if (enabled) {
            fetchBingDaily(app, advanceIndex = false, selectWallpaper = true)
        }
    }

    private fun applyDecoded(decoded: Bitmap) {
        blurJob?.cancel()
        sourceBitmap = decoded
        _hasCustomImage.value = true
        _bitmap.value = rebuildRenderedBitmap(decoded, _blur.value)
    }

    private fun downloadBytes(url: String): ByteArray? {
        val req = Request.Builder().url(url).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body
            if (body.contentLength() > MAX_BYTES) return null
            val bytes = body.bytes()
            return if (bytes.isEmpty() || bytes.size > MAX_BYTES) null else bytes
        }
    }

    private fun decodeAndSave(context: Context, bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > MAX_DIMENSION * 2 || bounds.outHeight / sample > MAX_DIMENSION * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null

        val matrix = Matrix()
        val maxSide = max(decoded.width, decoded.height)
        if (maxSide > MAX_DIMENSION) {
            val scale = MAX_DIMENSION.toFloat() / maxSide
            matrix.postScale(scale, scale)
        }
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        }
        val finalBitmap = if (matrix.isIdentity) {
            decoded
        } else {
            val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (transformed !== decoded) decoded.recycle()
            transformed
        }

        val target = wallpaperFile(context)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { out ->
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            out.flush()
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        return finalBitmap
    }

    private fun rebuildRenderedBitmap(source: Bitmap?, radius: Int): ImageBitmap? {
        if (source == null) return null
        if (radius <= 0) return source.asImageBitmap()
        val maxSide = max(source.width, source.height)
        val scaled = if (maxSide > BLUR_MAX_DIMENSION) {
            val ratio = BLUR_MAX_DIMENSION.toFloat() / maxSide
            val w = (source.width * ratio).roundToInt().coerceAtLeast(2)
            val h = (source.height * ratio).roundToInt().coerceAtLeast(2)
            Bitmap.createScaledBitmap(source, w, h, true)
        } else {
            source
        }
        val w = scaled.width
        val h = scaled.height
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== source) scaled.recycle()
        val blurred = boxBlurPixels(pixels, w, h, radius, passes = 3)
        return Bitmap.createBitmap(blurred, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}
