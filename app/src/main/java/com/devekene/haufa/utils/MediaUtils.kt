package com.devekene.haufa.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

object MediaUtils {
    /**
     * Reads an image picked via the zero-permission Android Photo Picker,
     * scales it down cleanly, and compresses to JPEG bytes <= 180 KB so that
     * encrypted Base64 payloads stay safely below Firestore document bounds.
     */
    suspend fun compressUriToJpegBytes(
        context: Context,
        uri: Uri,
        maxDimension: Int = 900,
        maxBytes: Int = 180_000
    ): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext null
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, options)

            var sampleSize = 1
            val longest = max(options.outWidth, options.outHeight)
            while (longest / sampleSize > maxDimension) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
                ?: return@withContext null

            val scaled = if (max(bitmap.width, bitmap.height) > maxDimension) {
                val ratio = maxDimension.toFloat() / max(bitmap.width, bitmap.height).toFloat()
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }

            var quality = 82
            val baos = ByteArrayOutputStream()
            do {
                baos.reset()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                quality -= 10
            } while (baos.size() > maxBytes && quality >= 30)

            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            baos.toByteArray()
        }.getOrNull()
    }
}
