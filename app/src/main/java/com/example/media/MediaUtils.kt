package com.example.media

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

private const val TAG = "MediaUtils"

data class ExtractedMedia(
    val previewBitmap: Bitmap,
    val analysisFrames: List<Bitmap>,
    val isVideo: Boolean,
    val durationLabel: String?
)

object MediaUtils {

    fun isVideoUri(context: Context, uri: Uri): Boolean {
        val mime = context.contentResolver.getType(uri).orEmpty()
        if (mime.startsWith("video/")) return true
        val path = uri.toString().lowercase()
        return path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".mkv") || path.endsWith(".webm")
    }

    fun createTempMediaUri(context: Context, isVideo: Boolean): Uri {
        val prefix = if (isVideo) "trueeye_vid_" else "trueeye_img_"
        val suffix = if (isVideo) ".mp4" else ".jpg"
        val file = File.createTempFile(prefix, suffix, context.cacheDir)
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    suspend fun extractMediaFromUri(context: Context, uri: Uri): ExtractedMedia =
        withContext(Dispatchers.IO) {
            if (isVideoUri(context, uri)) {
                extractVideoMedia(context, uri)
            } else {
                val bitmap = decodeScaledBitmapFromUri(context, uri, maxDim = 1280)
                    ?: throw IllegalStateException("Could not open this photo. Please try another one.")
                ExtractedMedia(
                    previewBitmap = bitmap,
                    analysisFrames = listOf(bitmap),
                    isVideo = false,
                    durationLabel = null
                )
            }
        }

    suspend fun extractSampleDrawable(context: Context, @DrawableRes resId: Int): ExtractedMedia =
        withContext(Dispatchers.IO) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, options)
            options.inSampleSize = calculateInSampleSize(options, 1280, 1280)
            options.inJustDecodeBounds = false
            val decoded = BitmapFactory.decodeResource(context.resources, resId, options)
                ?: throw IllegalStateException("Could not load sample photo.")
            val scaled = scaleDownIfNeeded(decoded, 1280)
            ExtractedMedia(
                previewBitmap = scaled,
                analysisFrames = listOf(scaled),
                isVideo = false,
                durationLabel = null
            )
        }

    private fun extractVideoMedia(context: Context, uri: Uri): ExtractedMedia {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L

            val frames = mutableListOf<Bitmap>()
            val sampleFractions = if (durationMs > 1500L) {
                listOf(0.10, 0.35, 0.65, 0.90)
            } else {
                listOf(0.0, 0.5)
            }

            for (fraction in sampleFractions) {
                val timeUs = (durationMs * 1000L * fraction).toLong()
                val rawFrame = retriever.getFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )
                if (rawFrame != null) {
                    frames.add(scaleDownIfNeeded(rawFrame, 1024))
                }
            }

            if (frames.isEmpty()) {
                val fallbackFrame = retriever.frameAtTime
                    ?: throw IllegalStateException("Could not read frames from this video. Please try a shorter clip.")
                frames.add(scaleDownIfNeeded(fallbackFrame, 1024))
            }

            val durationText = formatDuration(durationMs)
            ExtractedMedia(
                previewBitmap = frames.first(),
                analysisFrames = frames,
                isVideo = true,
                durationLabel = durationText
            )
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                Log.w(TAG, "Error releasing MediaMetadataRetriever", e)
            }
        }
    }

    private fun decodeScaledBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDim: Int
    ): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds, maxDim, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val rawBitmap = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val rotationDegrees = resolver.openInputStream(uri)?.use { stream ->
            try {
                val exif = ExifInterface(stream)
                when (
                    exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } catch (_: Exception) {
                0f
            }
        } ?: 0f

        val oriented = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
                .also { if (it != rawBitmap) rawBitmap.recycle() }
        } else {
            rawBitmap
        }

        return scaleDownIfNeeded(oriented, maxDim)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val targetW = max(1, (bitmap.width * ratio).toInt())
        val targetH = max(1, (bitmap.height * ratio).toInt())
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun calculateInSampleSize(
        options: BitmapFactory.Options,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        val height = options.outHeight
        val width = options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private fun formatDuration(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(1L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "$minutes:${seconds.toString().padStart(2, '0')}"
    }

    suspend fun shareResultScreenshot(
        context: Context,
        previewBitmap: Bitmap,
        isAi: Boolean,
        confidence: Int,
        reason: String
    ) {
        val imageUri = withContext(Dispatchers.IO) {
            val cardBitmap = renderResultCardBitmap(previewBitmap, isAi, confidence, reason)
            val file = File(context.cacheDir, "trueeye_share_result.png")
            FileOutputStream(file).use { out ->
                cardBitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            cardBitmap.recycle()
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }

        val verdictLine = if (isAi) {
            "TrueEye Check: This looks AI-Generated ($confidence% AI)."
        } else {
            "TrueEye Check: This looks Real ($confidence% Real)."
        }
        val shareText = "$verdictLine\nWhy: $reason\n\nChecked with TrueEye (estimate only, always double-check important news)."

        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            putExtra(Intent.EXTRA_TEXT, shareText)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val whatsappInstalled = isPackageInstalled(context, "com.whatsapp")
        if (whatsappInstalled) {
            val whatsappIntent = Intent(baseIntent).apply {
                setPackage("com.whatsapp")
            }
            try {
                context.startActivity(whatsappIntent)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Direct WhatsApp share failed, falling back to chooser", e)
            }
        }

        val chooser = Intent.createChooser(baseIntent, "Share TrueEye Result")
        context.startActivity(chooser)
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun renderResultCardBitmap(
        previewBitmap: Bitmap,
        isAi: Boolean,
        confidence: Int,
        reason: String
    ): Bitmap {
        val width = 1080
        val height = 1380
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Clean white background
        canvas.drawColor(Color.WHITE)

        val accentColor = if (isAi) Color.parseColor("#DC2626") else Color.parseColor("#16A34A")
        val cardBgColor = if (isAi) Color.parseColor("#FEF2F2") else Color.parseColor("#ECFDF3")
        val cardBorderColor = if (isAi) Color.parseColor("#FCA5A5") else Color.parseColor("#86EFAC")
        val blueColor = Color.parseColor("#1A6EE8")
        val inkColor = Color.parseColor("#0F172A")
        val mutedColor = Color.parseColor("#475569")

        // Top header bar
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = blueColor
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("TrueEye", 64f, 96f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 30f
        }
        canvas.drawText("AI vs Real Check", 64f, 140f, subPaint)

        // Photo preview rounded frame
        val previewRect = RectF(64f, 180f, width - 64f, 640f)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(previewRect, 28f, 28f, borderPaint)

        val pad = 8f
        val innerRect = RectF(
            previewRect.left + pad,
            previewRect.top + pad,
            previewRect.right - pad,
            previewRect.bottom - pad
        )
        val srcRect = centerCropSrcRect(
            previewBitmap.width,
            previewBitmap.height,
            innerRect.width(),
            innerRect.height()
        )
        val saveCount = canvas.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(innerRect, 22f, 22f, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        canvas.drawBitmap(previewBitmap, srcRect, innerRect, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restoreToCount(saveCount)

        // Result card
        val resultCard = RectF(64f, 680f, width - 64f, 980f)
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBgColor
            style = Paint.Style.FILL
        }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBorderColor
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawRoundRect(resultCard, 28f, 28f, cardFill)
        canvas.drawRoundRect(resultCard, 28f, 28f, cardStroke)

        val headline = if (isAi) "This looks AI-Generated" else "This looks Real"
        val headlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(headline, 104f, 756f, headlinePaint)

        val percentLabel = if (isAi) "$confidence% AI" else "$confidence% Real"
        val percentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 84f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(percentLabel, 104f, 862f, percentPaint)

        // Confidence bar
        val barTrack = RectF(104f, 906f, width - 104f, 934f)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(barTrack, 14f, 14f, trackPaint)

        val progressWidth = barTrack.width() * (confidence.coerceIn(5, 100) / 100f)
        val barFill = RectF(barTrack.left, barTrack.top, barTrack.left + progressWidth, barTrack.bottom)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(barFill, 14f, 14f, fillPaint)

        // Why section
        val whyLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = blueColor
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("Why TrueEye thinks this:", 64f, 1052f, whyLabelPaint)

        val whyBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val whyLayout = StaticLayout.Builder.obtain(
            reason,
            0,
            reason.length,
            whyBodyPaint,
            width - 128
        ).setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(6f, 1.15f)
            .setMaxLines(4)
            .build()

        canvas.save()
        canvas.translate(64f, 1076f)
        whyLayout.draw(canvas)
        canvas.restore()

        // Disclaimer footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 26f
        }
        canvas.drawText(
            "TrueEye gives an estimate, not 100% proof. Always double-check important news.",
            64f,
            height - 54f,
            footerPaint
        )

        return out
    }

    private fun centerCropSrcRect(
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Float,
        dstHeight: Float
    ): Rect {
        val srcAspect = srcWidth.toFloat() / srcHeight.toFloat()
        val dstAspect = dstWidth / dstHeight
        return if (srcAspect > dstAspect) {
            val cropW = (srcHeight * dstAspect).toInt()
            val left = (srcWidth - cropW) / 2
            Rect(left, 0, left + cropW, srcHeight)
        } else {
            val cropH = (srcWidth / dstAspect).toInt()
            val top = (srcHeight - cropH) / 2
            Rect(0, top, srcWidth, top + cropH)
        }
    }
}
