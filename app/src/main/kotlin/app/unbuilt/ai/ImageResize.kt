package app.unbuilt.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Sizes photos for Claude's high-resolution vision tier. Larger images are
 * downscaled server-side anyway, so sending them only costs upload time, and
 * resizing here means the pixel anchors Claude returns are in a frame we know.
 *
 * The limits are a long edge of [MAX_EDGE] px and at most [MAX_PATCHES]
 * visual tokens, where one token is a [PATCH]×[PATCH] px patch.
 */
object ImageResize {
    const val MAX_EDGE = 2576
    const val MAX_PATCHES = 4784
    const val PATCH = 28

    fun patches(w: Int, h: Int): Int = ceil(w / PATCH.toDouble()).toInt() * ceil(h / PATCH.toDouble()).toInt()

    /** The largest size with the same aspect ratio that fits both limits. Never upscales. */
    fun fit(w: Int, h: Int): Pair<Int, Int> {
        require(w > 0 && h > 0)
        var scale = minOf(1.0, MAX_EDGE / max(w, h).toDouble())
        var nw = max(1, floor(w * scale).toInt())
        var nh = max(1, floor(h * scale).toInt())
        var p = patches(nw, nh)
        if (p > MAX_PATCHES) {
            scale *= sqrt(MAX_PATCHES / p.toDouble())
            nw = max(1, floor(w * scale).toInt()); nh = max(1, floor(h * scale).toInt())
            p = patches(nw, nh)
            // Patch rounding can leave us one row or column over; step down until it fits.
            while (p > MAX_PATCHES) {
                scale *= 0.995
                nw = max(1, floor(w * scale).toInt()); nh = max(1, floor(h * scale).toInt())
                p = patches(nw, nh)
            }
        }
        return nw to nh
    }

    /** A decoded, upright, resized photo ready to send, with its JPEG bytes. */
    class Prepared(val bitmap: Bitmap, val jpeg: ByteArray) {
        val width get() = bitmap.width
        val height get() = bitmap.height
    }

    /** Decodes [file], applies EXIF rotation and resizes it to [fit]. */
    fun prepare(file: File, quality: Int = 88): Prepared {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        require(bounds.outWidth > 0) { "Not an image" }
        val rotation = runCatching { ExifInterface(file.path).rotationDegrees }.getOrDefault(0)

        // Decode at the smallest power of two that still covers the target size.
        val (tw, th) = fit(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= tw && bounds.outHeight / (sample * 2) >= th) sample *= 2
        val raw = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("Could not decode image")

        val m = Matrix()
        if (rotation != 0) m.postRotate(rotation.toFloat())
        val upright = if (rotation != 0) Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true) else raw
        val (w, h) = fit(upright.width, upright.height)
        val sized = if (w != upright.width || h != upright.height) Bitmap.createScaledBitmap(upright, w, h, true) else upright
        if (upright !== raw && upright !== sized) upright.recycle()
        if (raw !== sized && raw !== upright) raw.recycle()

        val out = ByteArrayOutputStream()
        sized.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return Prepared(sized, out.toByteArray())
    }
}
