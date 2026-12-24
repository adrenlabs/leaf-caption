package com.renderleaf.leafcaption.transcription

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.renderleaf.leafcaption.domain.AppError
import com.renderleaf.leafcaption.domain.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class VideoMetadataReader(private val context: Context) {

    suspend fun read(uri: Uri): Result<VideoInfo> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName = "video.mp4"
        var sizeBytes = 0L

        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx)
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
        }

        val retriever = MediaMetadataRetriever()
        return@withContext try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val rawWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val rawHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0

            if (rawWidth <= 0 || rawHeight <= 0 || durationMs <= 0L) {
                Result.failure(AppError.UnsupportedVideo)
            } else {
                val (width, height) = if (rotation == 90 || rotation == 270) {
                    rawHeight to rawWidth
                } else {
                    rawWidth to rawHeight
                }
                Result.success(
                    VideoInfo(
                        uriString = uri.toString(),
                        displayName = displayName,
                        durationMs = durationMs,
                        width = width,
                        height = height,
                        sizeBytes = sizeBytes,
                    ),
                )
            }
        } catch (_: Exception) {
            Result.failure(AppError.UnsupportedVideo)
        } finally {
            runCatching { retriever.release() }
        }
    }
}
