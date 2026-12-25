package com.veylco.chatmate.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import com.veylco.chatmate.config.AppConfig
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

data class PreparedMedia(
    val bytes: ByteArray,
    val fileName: String,
    val mimeType: String,
    val durationMs: Long = 0L,
    val thumbnailBase64: String? = null
)

/**
 * Compresses images, reads metadata (file name, MIME, duration), creates tiny thumbnails,
 * and strictly enforces the 25 MB upload limit.
 */
object MediaProcessor {

    private const val MAX_IMAGE_DIMENSION = 1600
    private const val TARGET_IMAGE_BYTES = 1_048_576 // ~1 MB budget
    private const val IMAGE_JPEG_QUALITY = 80
    private const val MIN_IMAGE_QUALITY = 42
    private const val THUMB_SIZE = 120

    fun prepareImage(context: Context, uri: Uri): Result<PreparedMedia> = runCatching {
        val raw = readBytesWithLimit(context, uri, AppConfig.MAX_MEDIA_BYTES * 2)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)

        var sample = 1
        while (bounds.outWidth / sample > MAX_IMAGE_DIMENSION ||
            bounds.outHeight / sample > MAX_IMAGE_DIMENSION
        ) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, decodeOpts)
            ?: error("Unable to decode image.")

        val orientation = runCatching {
            ByteArrayInputStream(raw).use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        var needsTransform = true
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> needsTransform = false
        }

        if (needsTransform) {
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }

        // Iteratively compress (quality + scale) toward ~1 MB budget to preserve free storage & egress.
        var workingBitmap = bitmap
        var quality = IMAGE_JPEG_QUALITY
        var compressed: ByteArray
        while (true) {
            val out = ByteArrayOutputStream()
            workingBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            compressed = out.toByteArray()
            if (compressed.size <= TARGET_IMAGE_BYTES || (quality <= MIN_IMAGE_QUALITY && maxOf(workingBitmap.width, workingBitmap.height) <= 960)) {
                break
            }
            if (quality > MIN_IMAGE_QUALITY) {
                quality = (quality - 10).coerceAtLeast(MIN_IMAGE_QUALITY)
            } else {
                val nextW = (workingBitmap.width * 0.8f).toInt().coerceAtLeast(320)
                val nextH = (workingBitmap.height * 0.8f).toInt().coerceAtLeast(320)
                workingBitmap = Bitmap.createScaledBitmap(workingBitmap, nextW, nextH, true)
            }
        }
        require(compressed.size <= AppConfig.MAX_MEDIA_BYTES) {
            "Image exceeds the 25 MB limit."
        }

        val thumbBase64 = createThumbnailBase64(workingBitmap)
        val fileName = queryFileName(context, uri) ?: "photo_${System.currentTimeMillis()}.jpg"
        PreparedMedia(
            bytes = compressed,
            fileName = fileName,
            mimeType = "image/jpeg",
            thumbnailBase64 = thumbBase64
        )
    }

    fun prepareVideo(context: Context, uri: Uri): Result<PreparedMedia> = runCatching {
        val bytes = readBytesWithLimit(context, uri, AppConfig.MAX_MEDIA_BYTES)
        val retriever = MediaMetadataRetriever()
        var duration = 0L
        var thumbBase64: String? = null
        try {
            retriever.setDataSource(context, uri)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            retriever.getFrameAtTime(0)?.let { frame ->
                thumbBase64 = createThumbnailBase64(frame)
            }
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }
        val mime = context.contentResolver.getType(uri) ?: "video/mp4"
        val fileName = queryFileName(context, uri) ?: "video_${System.currentTimeMillis()}.mp4"
        PreparedMedia(
            bytes = bytes,
            fileName = fileName,
            mimeType = mime,
            durationMs = duration,
            thumbnailBase64 = thumbBase64
        )
    }

    fun prepareFile(context: Context, uri: Uri): Result<PreparedMedia> = runCatching {
        val bytes = readBytesWithLimit(context, uri, AppConfig.MAX_MEDIA_BYTES)
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        val fileName = queryFileName(context, uri) ?: "attachment_${System.currentTimeMillis()}"
        PreparedMedia(bytes = bytes, fileName = fileName, mimeType = mime)
    }

    private fun readBytesWithLimit(context: Context, uri: Uri, maxBytes: Long): ByteArray {
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Could not open selected file.")
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
                require(total <= maxBytes) {
                    "File is larger than the 25 MB limit."
                }
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }

    private fun createThumbnailBase64(source: Bitmap): String {
        val scale = THUMB_SIZE.toFloat() / maxOf(source.width, source.height).coerceAtLeast(1)
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        val thumb = Bitmap.createScaledBitmap(source, w, h, true)
        val out = ByteArrayOutputStream()
        thumb.compress(Bitmap.CompressFormat.JPEG, 55, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }
}
