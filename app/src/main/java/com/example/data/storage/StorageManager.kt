package com.example.data.storage

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.model.CameraInputType
import com.example.data.model.CameraRole
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class StorageManager(private val context: Context) {

    val videosDir: File
        get() = File(context.filesDir, "dashcam_videos").apply {
            if (!exists()) mkdirs()
        }

    val thumbsDir: File
        get() = File(videosDir, "thumbs").apply {
            if (!exists()) mkdirs()
        }

    fun createNewVideoFile(
        role: CameraRole,
        inputType: CameraInputType,
        startedAtMs: Long = System.currentTimeMillis()
    ): File {
        val formatter = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
        val roleTag = if (role == CameraRole.REAR) "REA" else "PRI"
        val srcTag = when (inputType) {
            CameraInputType.ESP_CAM -> "ESP"
            CameraInputType.PHONE_FRONT -> "FRT"
            CameraInputType.PHONE_BACK -> "BCK"
        }
        val name = "VIGIA_${roleTag}_${srcTag}_${formatter.format(Date(startedAtMs))}.mp4"
        return File(videosDir, name)
    }

    fun getDeviceFreeBytes(): Long {
        return try {
            videosDir.usableSpace
        } catch (_: Exception) {
            0L
        }
    }

    fun extractVideoDurationMs(videoFile: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read duration for ${videoFile.name}", e)
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun generateThumbnail(videoFile: File, fallbackBitmap: Bitmap? = null): String? {
        val thumbFile = File(thumbsDir, "${videoFile.nameWithoutExtension}.jpg")
        val bitmap: Bitmap? = run {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(videoFile.absolutePath)
                retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
            } catch (e: Exception) {
                Log.w(TAG, "Retriever thumbnail failed for ${videoFile.name}", e)
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        } ?: fallbackBitmap

        if (bitmap == null) return null

        return try {
            val scaled = scaleBitmapIfNeeded(bitmap, 480)
            FileOutputStream(thumbFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            if (scaled !== bitmap && scaled !== fallbackBitmap) {
                scaled.recycle()
            }
            if (bitmap !== fallbackBitmap) {
                bitmap.recycle()
            }
            thumbFile.absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "Failed to save thumbnail for ${videoFile.name}", e)
            null
        }
    }

    private fun scaleBitmapIfNeeded(source: Bitmap, maxWidth: Int): Bitmap {
        if (source.width <= maxWidth || source.width <= 0 || source.height <= 0) return source
        val ratio = maxWidth.toFloat() / source.width.toFloat()
        val targetHeight = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, maxWidth, targetHeight, true)
    }

    fun deleteFiles(filePath: String, thumbnailPath: String?) {
        try {
            File(filePath).takeIf { it.exists() }?.delete()
        } catch (_: Exception) {
        }
        thumbnailPath?.let { path ->
            try {
                File(path).takeIf { it.exists() }?.delete()
            } catch (_: Exception) {
            }
        }
    }

    fun buildShareIntent(filePath: String): Intent? {
        val file = File(filePath)
        if (!file.exists()) return null
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, context.getString(R.string.share_chooser_title))
    }

    companion object {
        private const val TAG = "StorageManager"
        const val MIN_DEVICE_FREE_BYTES = 150L * 1024L * 1024L // 150 MB safety floor

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.getDefault(), "%.2f GB", gb)
                mb >= 1.0 -> String.format(Locale.getDefault(), "%.1f MB", mb)
                else -> String.format(Locale.getDefault(), "%.0f KB", kb)
            }
        }

        fun formatDuration(durationMs: Long): String {
            val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
            val minutes = totalSeconds / 60L
            val seconds = totalSeconds % 60L
            return String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
