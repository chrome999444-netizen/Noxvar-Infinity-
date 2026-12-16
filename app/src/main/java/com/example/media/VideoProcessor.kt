package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.data.OptimizationPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.min

enum class ProcessingStage {
    IDLE,
    ANALYZING,
    OPTIMIZING,
    THUMBNAIL,
    PUBLISHING,
    COMPLETED,
    FAILED
}

data class VideoInspection(
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val mimeType: String
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "Auto"
}

data class ProcessedVideoResult(
    val localFileName: String,
    val outputFile: File,
    val thumbnailBase64: String,
    val durationMs: Long,
    val originalSizeBytes: Long,
    val optimizedSizeBytes: Long,
    val resolution: String,
    val codec: String
)

object VideoStorage {
    private const val DIR_NAME = "optimized_videos"

    fun getVideoFile(context: Context, fileName: String): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, fileName)
    }
}

class VideoProcessor(context: Context) {
    private val appContext = context.applicationContext
    private var activeTransformer: Transformer? = null

    suspend fun inspectVideo(uri: Uri): VideoInspection = withContext(Dispatchers.IO) {
        val contentResolver = appContext.contentResolver
        var displayName = "video_${System.currentTimeMillis()}.mp4"
        var sizeBytes = 0L

        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) {
                    cursor.getString(nameIndex)?.let { if (it.isNotBlank()) displayName = it }
                }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    sizeBytes = cursor.getLong(sizeIndex)
                }
            }
        }

        if (sizeBytes <= 0L) {
            sizeBytes = try {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            } catch (_: Exception) {
                0L
            }
        }

        val mimeType = contentResolver.getType(uri) ?: "video/mp4"
        var durationMs = 0L
        var width = 0
        var height = 0

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) {
                width = rawH
                height = rawW
            } else {
                width = rawW
                height = rawH
            }
        } catch (e: Exception) {
            Log.w(TAG, "Metadata extraction partial fallback: ${e.message}")
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        VideoInspection(
            displayName = displayName,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            width = width,
            height = height,
            mimeType = mimeType
        )
    }

    suspend fun processAndOptimize(
        uri: Uri,
        inspection: VideoInspection,
        preset: OptimizationPreset,
        onStageChanged: (ProcessingStage, Int) -> Unit
    ): ProcessedVideoResult {
        onStageChanged(ProcessingStage.OPTIMIZING, 5)

        val outputFileName = "vid_${UUID.randomUUID().toString().replace("-", "").take(16)}.mp4"
        val outputFile = VideoStorage.getVideoFile(appContext, outputFileName)
        if (outputFile.exists()) outputFile.delete()

        val transcodeOutcome = runTransformerWithFallback(
            inputUri = uri,
            outputFile = outputFile,
            sourceHeight = inspection.height,
            preset = preset,
            onProgress = { pct ->
                onStageChanged(ProcessingStage.OPTIMIZING, pct)
            }
        )

        onStageChanged(ProcessingStage.THUMBNAIL, 92)
        val thumbBase64 = extractThumbnailBase64(outputFile, uri, inspection.durationMs)
        val finalMetrics = readOutputMetrics(outputFile, inspection)

        val optimizedSize = outputFile.length().coerceAtLeast(0L)
        val originalSize = inspection.sizeBytes.coerceAtLeast(optimizedSize)

        return ProcessedVideoResult(
            localFileName = outputFileName,
            outputFile = outputFile,
            thumbnailBase64 = thumbBase64,
            durationMs = finalMetrics.first,
            originalSizeBytes = originalSize,
            optimizedSizeBytes = optimizedSize,
            resolution = finalMetrics.second,
            codec = transcodeOutcome
        )
    }

    fun cancelActive() {
        Handler(Looper.getMainLooper()).post {
            try {
                activeTransformer?.cancel()
            } catch (_: Exception) {
            } finally {
                activeTransformer = null
            }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runTransformerWithFallback(
        inputUri: Uri,
        outputFile: File,
        sourceHeight: Int,
        preset: OptimizationPreset,
        onProgress: (Int) -> Unit
    ): String {
        val transformed = try {
            runMedia3Transformer(inputUri, outputFile, sourceHeight, preset, onProgress)
        } catch (e: CancellationException) {
            if (outputFile.exists()) outputFile.delete()
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Transformer fallback to fast container stream copy: ${e.message}")
            false
        }

        if (transformed && outputFile.exists() && outputFile.length() > 0L) {
            return "H.264 / AAC"
        }

        // Safe stream-copy fallback if device/emulator lacks hardware encoder support for source codec
        withContext(Dispatchers.IO) {
            if (outputFile.exists()) outputFile.delete()
            onProgress(55)
            appContext.contentResolver.openInputStream(inputUri)?.use { input ->
                FileOutputStream(outputFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalStateException("ভিডিও ফাইলটি পড়া যায়নি।")
            onProgress(90)
        }
        return "MP4 Stream"
    }

    @OptIn(UnstableApi::class)
    private suspend fun runMedia3Transformer(
        inputUri: Uri,
        outputFile: File,
        sourceHeight: Int,
        preset: OptimizationPreset,
        onProgress: (Int) -> Unit
    ): Boolean = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val mainHandler = Handler(Looper.getMainLooper())
            val mediaItem = MediaItem.fromUri(inputUri)

            val videoEffects = if (sourceHeight > preset.targetHeight || sourceHeight <= 0) {
                listOf(Presentation.createForHeight(preset.targetHeight))
            } else {
                emptyList()
            }

            val editedMediaItem = EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()

            var finished = false
            val progressHolder = ProgressHolder()
            var progressRunnable: Runnable? = null

            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (finished) return
                    finished = true
                    progressRunnable?.let { mainHandler.removeCallbacks(it) }
                    activeTransformer = null
                    onProgress(90)
                    if (continuation.isActive) {
                        continuation.resume(true)
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    if (finished) return
                    finished = true
                    progressRunnable?.let { mainHandler.removeCallbacks(it) }
                    activeTransformer = null
                    Log.w(TAG, "Media3 Transformer ExportException: ${exportException.errorCodeName}", exportException)
                    if (continuation.isActive) {
                        continuation.resume(false)
                    }
                }
            }

            val transformer = Transformer.Builder(appContext)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(listener)
                .build()

            activeTransformer = transformer

            continuation.invokeOnCancellation {
                finished = true
                progressRunnable?.let { mainHandler.removeCallbacks(it) }
                mainHandler.post {
                    try {
                        transformer.cancel()
                    } catch (_: Exception) {
                    }
                }
                activeTransformer = null
            }

            transformer.start(editedMediaItem, outputFile.absolutePath)

            val poller = object : Runnable {
                override fun run() {
                    if (finished) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        val mapped = (5 + (progressHolder.progress * 0.85f)).toInt().coerceIn(5, 90)
                        onProgress(mapped)
                    }
                    if (!finished && state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                        mainHandler.postDelayed(this, 200L)
                    }
                }
            }
            progressRunnable = poller
            mainHandler.postDelayed(poller, 200L)
        }
    }

    private suspend fun extractThumbnailBase64(
        outputFile: File,
        fallbackUri: Uri,
        durationMs: Long
    ): String = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            try {
                retriever.setDataSource(outputFile.absolutePath)
            } catch (_: Exception) {
                retriever.setDataSource(appContext, fallbackUri)
            }
            val targetUs = if (durationMs > 2000L) 1_000_000L else (durationMs * 250L)
            val rawBitmap = retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
                ?: return@withContext ""

            val maxDimension = 440f
            val scale = min(
                maxDimension / rawBitmap.width.coerceAtLeast(1),
                maxDimension / rawBitmap.height.coerceAtLeast(1)
            ).coerceAtMost(1f)

            val scaledBitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    rawBitmap,
                    (rawBitmap.width * scale).toInt().coerceAtLeast(1),
                    (rawBitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                rawBitmap
            }

            val out = ByteArrayOutputStream()
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 68, out)
            if (scaledBitmap !== rawBitmap) scaledBitmap.recycle()
            rawBitmap.recycle()

            val bytes = out.toByteArray()
            if (bytes.size > 85_000) "" else Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail extraction failed: ${e.message}")
            ""
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun readOutputMetrics(
        outputFile: File,
        fallback: VideoInspection
    ): Pair<Long, String> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(outputFile.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: fallback.durationMs
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: fallback.width
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: fallback.height
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val res = if (w > 0 && h > 0) {
                if (rot == 90 || rot == 270) "${h}×${w}" else "${w}×${h}"
            } else {
                fallback.resolutionLabel
            }
            duration.coerceAtLeast(0L) to res
        } catch (_: Exception) {
            fallback.durationMs to fallback.resolutionLabel
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private companion object {
        const val TAG = "VideoProcessor"
    }
}
