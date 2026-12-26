package com.example.services

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.widget.Toast
import com.example.data.model.MediaSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private const val TAG = "NativeBridge"

/**
 * Native Android bridge handling zero-OOM media inspection, video keyframe extraction,
 * clipboard writes, share sheets, and safe external link opening.
 */
object NativeBridge {

    fun copyText(context: Context, text: String, showToast: Boolean = true) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("MyPublishAgain", text))
        if (showToast) {
            Toast.makeText(context, "تم نسخ النص بنجاح ✓", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareMedia(
        context: Context,
        text: String,
        mediaUriString: String?,
        mimeType: String?
    ) {
        copyText(context, text, showToast = false)
        Toast.makeText(
            context,
            "تم نسخ النص! جاري فتح المشاركة — الصق النص داخل التطبيق",
            Toast.LENGTH_LONG
        ).show()

        try {
            val mediaUri = mediaUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, text)
                if (mediaUri != null) {
                    type = mimeType?.takeIf { it.isNotBlank() } ?: "*/*"
                    putExtra(Intent.EXTRA_STREAM, mediaUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    type = "text/plain"
                }
            }
            val chooser = Intent.createChooser(sendIntent, "مشاركة المنشور").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch share intent", e)
            Toast.makeText(
                context,
                "تعذر فتح نافذة المشاركة — تم نسخ النص للحافظة",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun openUrl(context: Context, rawUrl: String) {
        val cleaned = rawUrl.trim()
        if (cleaned.isEmpty()) {
            Toast.makeText(context, "لا يوجد رابط مضاف لهذه المنصة", Toast.LENGTH_SHORT).show()
            return
        }
        val normalized = if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
            cleaned
        } else {
            "https://$cleaned"
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open URL: $normalized", e)
            Toast.makeText(context, "تعذر فتح الرابط في المتصفح", Toast.LENGTH_SHORT).show()
        }
    }

    fun tryPersistReadPermission(context: Context, uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Photo Picker URIs may not be persistable on all Android builds; safe to ignore.
        } catch (e: Exception) {
            Log.w(TAG, "Could not persist read permission", e)
        }
    }

    suspend fun inspectMedia(context: Context, uri: Uri): MediaSelection =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            var displayName = "media_file"
            var sizeBytes = 0L
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"

            try {
                resolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) {
                            displayName = cursor.getString(nameIdx) ?: displayName
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed querying media columns", e)
            }

            var durationMs = 0L
            if (mimeType.startsWith("video/", ignoreCase = true)) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    durationMs = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                } catch (e: Exception) {
                    Log.w(TAG, "Failed reading video duration", e)
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Exception) {
                    }
                }
            }

            MediaSelection(
                uri = uri,
                name = displayName,
                mimeType = mimeType,
                sizeBytes = sizeBytes,
                durationMs = durationMs
            )
        }

    /**
     * Extracts up to 5 compressed lightweight frames from any video size without loading
     * the video file into RAM.
     */
    suspend fun extractVideoKeyframes(
        context: Context,
        uri: Uri,
        count: Int = 5,
        maxDimension: Int = 640
    ): List<Bitmap> = withContext(Dispatchers.IO) {
        val frames = mutableListOf<Bitmap>()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            val fractions = when (count) {
                5 -> listOf(0.05, 0.25, 0.50, 0.75, 0.90)
                else -> (0 until count).map { i ->
                    if (count <= 1) 0.5 else 0.05 + (0.85 * i / (count - 1))
                }
            }

            val positionsUs = if (durationMs > 0) {
                fractions.map { (durationMs * it * 1000.0).toLong() }
            } else {
                listOf(0L)
            }

            for (timeUs in positionsUs) {
                val raw = try {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                } catch (e: Exception) {
                    Log.w(TAG, "Skipping video frame at $timeUs us", e)
                    null
                }
                if (raw != null) {
                    val compressed = downscaleAndCompress(raw, maxDimension, quality = 70)
                    if (compressed !== raw) {
                        raw.recycle()
                    }
                    frames.add(compressed)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Video keyframe extraction failed; falling back to text/voice", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        frames
    }

    suspend fun loadScaledImageBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int = 1024
    ): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sampleSize = 1
            while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxDimension) {
                sampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@withContext null

            val compressed = downscaleAndCompress(decoded, maxDimension, quality = 80)
            if (compressed !== decoded) {
                decoded.recycle()
            }
            compressed
        } catch (e: Exception) {
            Log.e(TAG, "Failed loading scaled image bitmap", e)
            null
        }
    }

    private fun downscaleAndCompress(source: Bitmap, maxDimension: Int, quality: Int): Bitmap {
        val longest = max(source.width, source.height)
        val scaled = if (longest > maxDimension) {
            val ratio = maxDimension.toFloat() / longest.toFloat()
            val w = max(1, (source.width * ratio).toInt())
            val h = max(1, (source.height * ratio).toInt())
            Bitmap.createScaledBitmap(source, w, h, true)
        } else {
            source
        }

        return try {
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            val bytes = baos.toByteArray()
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (decoded != null && scaled !== source) {
                scaled.recycle()
            }
            decoded ?: scaled
        } catch (_: Exception) {
            scaled
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "غير معروف"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSeconds = (durationMs / 1000L).toInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    fun clipPreview(text: String, maxChars: Int = 110): String {
        val clean = text.trim().replace("\n", " ")
        return if (clean.length <= maxChars) clean else clean.take(min(maxChars, clean.length)) + "…"
    }
}
