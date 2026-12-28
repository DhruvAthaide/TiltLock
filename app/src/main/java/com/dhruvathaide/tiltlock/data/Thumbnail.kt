package com.dhruvathaide.tiltlock.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream

/** A thumbnail's longer side is kept under twice this many times the size asked for. */
private const val MAX_LONG_SIDE_FACTOR: Int = 4

/**
 * Decodes an image small and turns it upright. The shorter side is at least [targetPx], so it
 * can be cropped to a square without blur, unless the image is very wide or tall. Null if the
 * bytes are not an image that Android can decode.
 */
fun decodeThumbnail(image: ByteArray, targetPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply {
        inSampleSize = maxOf(
            sampleSizeFor(minOf(bounds.outWidth, bounds.outHeight), targetPx),
            sampleSizeFor(maxOf(bounds.outWidth, bounds.outHeight), targetPx * MAX_LONG_SIDE_FACTOR)
        )
    }
    val bitmap = BitmapFactory.decodeByteArray(image, 0, image.size, options) ?: return null
    val orientation = uprightTransform(image)
    if (orientation.isIdentity) return bitmap
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, orientation, true)
}

/** The largest power of two that still leaves [sizePx] at [targetPx] or more. */
private fun sampleSizeFor(sizePx: Int, targetPx: Int): Int {
    require(targetPx > 0) { "Thumbnail size must be positive, was $targetPx" }
    var sample = 1
    while (sizePx / (sample * 2) >= targetPx) sample *= 2
    return sample
}

/** Cameras often store a photo sideways and record in its EXIF data how to show it. */
private fun uprightTransform(image: ByteArray): Matrix {
    val orientation = ExifInterface(ByteArrayInputStream(image))
        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.setRotate(-90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
    }
    return matrix
}
