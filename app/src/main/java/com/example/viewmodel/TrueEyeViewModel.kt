package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.media.ExtractedMedia
import com.example.media.MediaUtils
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "TrueEyeViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class DetectionVerdict(
    val isAi: Boolean,
    val confidence: Int,
    val simpleReason: String
)

data class SelectedMedia(
    val previewBitmap: Bitmap,
    val analysisFrames: List<Bitmap>,
    val isVideo: Boolean,
    val durationLabel: String?,
    val isSample: Boolean
)

sealed interface TrueEyeUiState {
    data object Home : TrueEyeUiState
    data class Analyzing(val media: SelectedMedia) : TrueEyeUiState
    data class Result(val media: SelectedMedia, val verdict: DetectionVerdict) : TrueEyeUiState
    data class Error(val media: SelectedMedia?, val message: String) : TrueEyeUiState
}

class TrueEyeViewModel(application: Application) : AndroidViewModel(application) {

    private val detectionSchema = Schema.obj(
        properties = mapOf(
            "verdict" to Schema.enumeration(
                values = listOf("AI", "REAL"),
                description = "AI if the image or video frames appear AI-generated, synthetically rendered, or heavily AI-altered; REAL if captured by a real camera."
            ),
            "confidence" to Schema.integer(
                description = "Confidence score between 55 and 99."
            ),
            "simpleReason" to Schema.string(
                description = "Exactly one friendly, plain-English sentence (under 24 words) explaining why to a 60-year-old parent, with zero technical jargon."
            )
        )
    )

    private val systemPrompt = content {
        text(
            "You are TrueEye, a warm and honest helper that tells everyday people whether a photo or video looks Real or AI-generated. " +
                "Inspect lighting, skin texture, hands, eyes, edges, background coherence, camera grain, and realism across all provided frames. " +
                "In simpleReason, write ONLY ONE short, clear sentence in everyday plain English (maximum 24 words). " +
                "Never use technical words like artifacts, diffusion, GAN, metadata, interpolation, neural, rendering, or synthetic. " +
                "Example good AI reason: 'Skin looks too smooth and the background looks unusually dreamy, which is common in AI photos.' " +
                "Example good Real reason: 'Natural outdoor shadows, crisp everyday fur texture, and realistic background details look like a real camera photo.'"
        )
    }

    private fun createDetectionModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = detectionSchema
                maxOutputTokens = 4096
                thinkingConfig = com.google.firebase.ai.type.thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt
        )

    private val primaryModel by lazy {
        createDetectionModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createDetectionModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val _uiState = MutableStateFlow<TrueEyeUiState>(TrueEyeUiState.Home)
    val uiState: StateFlow<TrueEyeUiState> = _uiState.asStateFlow()

    fun analyzeUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val extracted = MediaUtils.extractMediaFromUri(getApplication(), uri)
                val selected = extracted.toSelectedMedia(isSample = false)
                runAnalysis(selected)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load selected media", e)
                _uiState.value = TrueEyeUiState.Error(
                    media = null,
                    message = e.localizedMessage ?: "We could not open that file. Please try another photo or video."
                )
            }
        }
    }

    fun analyzeSample(isAiSample: Boolean) {
        val drawableRes: Int = if (isAiSample) {
            R.drawable.img_sample_ai_1796996196324
        } else {
            R.drawable.img_sample_real_1796996196300
        }
        viewModelScope.launch {
            try {
                val extracted = MediaUtils.extractSampleDrawable(getApplication(), drawableRes)
                val selected = extracted.toSelectedMedia(isSample = true)
                runAnalysis(selected)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load sample image", e)
                _uiState.value = TrueEyeUiState.Error(
                    media = null,
                    message = "Could not load the sample image. Please try again."
                )
            }
        }
    }

    fun retryCurrentMedia() {
        val current = _uiState.value
        val media = when (current) {
            is TrueEyeUiState.Error -> current.media
            is TrueEyeUiState.Result -> current.media
            else -> null
        } ?: return

        viewModelScope.launch {
            runAnalysis(media)
        }
    }

    fun resetToHome() {
        _uiState.value = TrueEyeUiState.Home
    }

    private suspend fun runAnalysis(media: SelectedMedia) {
        _uiState.value = TrueEyeUiState.Analyzing(media)
        try {
            val promptContent = content {
                for (frame in media.analysisFrames) {
                    image(frame)
                }
                if (media.isVideo) {
                    text("These are frames taken from a user's video. Does this video look REAL or AI-generated? Respond using the JSON schema.")
                } else {
                    text("Does this photo look REAL or AI-generated? Respond using the JSON schema.")
                }
            }

            val jsonString = runWithFallback(
                primary = primaryModel,
                fallback = fallbackModel
            ) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val text = chunk.text
                    if (!text.isNullOrEmpty()) {
                        buffer.append(text)
                    }
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                _uiState.value = TrueEyeUiState.Error(
                    media = media,
                    message = "We did not get a clear answer. Please tap Try Again."
                )
                return
            }

            val json = JSONObject(jsonString)
            val rawVerdict = json.optString("verdict", "AI").trim().uppercase()
            val isAi = rawVerdict == "AI"
            val confidence = json.optInt("confidence", 85).coerceIn(50, 99)
            val reason = json.optString("simpleReason", "").trim().ifBlank {
                if (isAi) {
                    "Some details and lighting look unusually smooth, which is common in AI images."
                } else {
                    "Everyday details, shadows, and natural textures look like a real camera photo."
                }
            }

            _uiState.value = TrueEyeUiState.Result(
                media = media,
                verdict = DetectionVerdict(
                    isAi = isAi,
                    confidence = confidence,
                    simpleReason = reason
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Analysis timed out after fallback attempt", e)
            _uiState.value = TrueEyeUiState.Error(
                media = media,
                message = "The check took too long because of a slow connection. Please try again."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Analysis failed", e)
            _uiState.value = TrueEyeUiState.Error(
                media = media,
                message = friendlyErrorMessage(e)
            )
        }
    }

    private fun friendlyErrorMessage(e: Exception): String {
        val raw = e.localizedMessage.orEmpty()
        val lower = raw.lowercase()
        return when {
            "app check" in lower || "403" in lower ->
                "App verification error (403): $raw"
            "network" in lower || "unable to resolve host" in lower || "connect" in lower ->
                "Please check your internet connection and try again."
            else ->
                raw.ifBlank { "Something went wrong while checking. Please try again." }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun ExtractedMedia.toSelectedMedia(isSample: Boolean) = SelectedMedia(
        previewBitmap = previewBitmap,
        analysisFrames = analysisFrames,
        isVideo = isVideo,
        durationLabel = durationLabel,
        isSample = isSample
    )
}
