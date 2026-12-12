package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.media.MediaUtils
import com.example.ui.theme.AiRed
import com.example.ui.theme.AiRedBorder
import com.example.ui.theme.AiRedDark
import com.example.ui.theme.AiRedSoft
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.RealGreen
import com.example.ui.theme.RealGreenBorder
import com.example.ui.theme.RealGreenDark
import com.example.ui.theme.RealGreenSoft
import com.example.ui.theme.SurfaceCardBorder
import com.example.ui.theme.SurfaceSoft
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TrueBlue
import com.example.ui.theme.TrueBlueBorder
import com.example.ui.theme.TrueBlueDark
import com.example.ui.theme.TrueBlueSoft
import com.example.viewmodel.DetectionVerdict
import com.example.viewmodel.SelectedMedia
import com.example.viewmodel.TrueEyeUiState
import kotlinx.coroutines.launch

@Composable
fun TrueEyeAnalysisScreen(
    state: TrueEyeUiState,
    contentPadding: PaddingValues,
    onRetry: () -> Unit,
    onCheckAnother: () -> Unit
) {
    BackHandler {
        onCheckAnother()
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSharing by remember { mutableStateOf(false) }

    val activeMedia: SelectedMedia? = when (state) {
        is TrueEyeUiState.Analyzing -> state.media
        is TrueEyeUiState.Result -> state.media
        is TrueEyeUiState.Error -> state.media
        is TrueEyeUiState.Home -> null
    }

    val activeStep = when (state) {
        is TrueEyeUiState.Analyzing -> 1
        is TrueEyeUiState.Result -> 3
        else -> 1
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfaceWhite)
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Simple Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onCheckAnother,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("back_home_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back_home_button),
                        tint = InkPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp),
                    color = TrueBlue
                )
            }

            // 3-Step Indicator Strip
            StepProgressStrip(activeStep = activeStep)

            // Step 1: Media Preview
            if (activeMedia != null) {
                MediaPreviewCard(media = activeMedia)
            }

            when (state) {
                is TrueEyeUiState.Analyzing -> {
                    AnalyzingStatusCard(isVideo = state.media.isVideo)
                }

                is TrueEyeUiState.Result -> {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn() + slideInVertically { it / 6 }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            // Step 2: Big Clear Result Card
                            VerdictResultCard(verdict = state.verdict)

                            // Step 3: One Simple Plain-English Why Line
                            WhyExplanationCard(reason = state.verdict.simpleReason)

                            // Action Buttons: Share Result + Check Another
                            Button(
                                onClick = {
                                    if (!isSharing) {
                                        isSharing = true
                                        scope.launch {
                                            try {
                                                MediaUtils.shareResultScreenshot(
                                                    context = context,
                                                    previewBitmap = state.media.previewBitmap,
                                                    isAi = state.verdict.isAi,
                                                    confidence = state.verdict.confidence,
                                                    reason = state.verdict.simpleReason
                                                )
                                            } finally {
                                                isSharing = false
                                            }
                                        }
                                    }
                                },
                                enabled = !isSharing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(62.dp)
                                    .testTag("share_result_button"),
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = RealGreen,
                                    contentColor = Color.White
                                )
                            ) {
                                if (isSharing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = Color.White,
                                        strokeWidth = 2.5.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.share_result_button),
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 19.sp)
                                )
                            }

                            OutlinedButton(
                                onClick = onCheckAnother,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(62.dp)
                                    .testTag("check_another_button"),
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(2.dp, TrueBlue),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = TrueBlue
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.check_another_button),
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 19.sp)
                                )
                            }
                        }
                    }
                }

                is TrueEyeUiState.Error -> {
                    ErrorResultCard(
                        message = state.message,
                        canRetry = state.media != null,
                        onRetry = onRetry,
                        onBackHome = onCheckAnother
                    )
                }

                is TrueEyeUiState.Home -> Unit
            }

            Spacer(modifier = Modifier.height(6.dp))
            TrustDisclaimerFooter()
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StepProgressStrip(activeStep: Int) {
    val steps = listOf(
        1 to stringResource(R.string.step_1_label),
        2 to stringResource(R.string.step_2_label),
        3 to stringResource(R.string.step_3_label)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        steps.forEach { (stepNumber, label) ->
            val isActive = activeStep >= stepNumber
            val bgColor = if (isActive) TrueBlueSoft else SurfaceSoft
            val textColor = if (isActive) TrueBlueDark else InkSecondary
            val borderColor = if (isActive) TrueBlueBorder else SurfaceCardBorder
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(50),
                color = bgColor,
                border = BorderStroke(1.dp, borderColor)
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaPreviewCard(media: SelectedMedia) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceSoft),
        border = BorderStroke(1.dp, SurfaceCardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = media.previewBitmap.asImageBitmap(),
                contentDescription = if (media.isVideo) "Video preview" else "Photo preview",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 190.dp, max = 280.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFEFF4FA)),
                contentScale = ContentScale.Fit
            )

            if (media.isVideo) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    shape = RoundedCornerShape(50),
                    color = InkPrimary.copy(alpha = 0.85f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = media.durationLabel ?: "Video",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzingStatusCard(isVideo: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = TrueBlueSoft),
        border = BorderStroke(1.5.dp, TrueBlueBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(48.dp),
                color = TrueBlue,
                strokeWidth = 4.5.dp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(
                    if (isVideo) R.string.analyzing_video_title else R.string.analyzing_photo_title
                ),
                style = MaterialTheme.typography.headlineMedium,
                color = TrueBlueDark
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.analyzing_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = InkSecondary
            )
        }
    }
}

@Composable
private fun VerdictResultCard(verdict: DetectionVerdict) {
    val isAi = verdict.isAi
    val cardBg = if (isAi) AiRedSoft else RealGreenSoft
    val cardBorder = if (isAi) AiRedBorder else RealGreenBorder
    val accentColor = if (isAi) AiRed else RealGreen
    val headlineText = stringResource(
        if (isAi) R.string.result_ai_headline else R.string.result_real_headline
    )
    val percentText = if (isAi) "${verdict.confidence}% AI" else "${verdict.confidence}% Real"
    val icon = if (isAi) Icons.Rounded.Warning else Icons.Rounded.CheckCircle

    var startAnimation by remember { mutableStateOf(false) }
    LaunchedEffect(verdict) {
        startAnimation = true
    }
    val targetFraction = (verdict.confidence.coerceIn(5, 100)) / 100f
    val animatedFraction by animateFloatAsState(
        targetValue = if (startAnimation) targetFraction else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "confidence_bar"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("result_verdict_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(2.dp, cardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = headlineText,
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (isAi) AiRedDark else RealGreenDark
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = percentText,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 46.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                color = accentColor
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Simple Confidence Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction)
                        .height(16.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accentColor)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "${stringResource(R.string.result_confidence_label)}: ${verdict.confidence}%",
                style = MaterialTheme.typography.labelMedium,
                color = if (isAi) AiRedDark else RealGreenDark
            )
        }
    }
}

@Composable
private fun WhyExplanationCard(reason: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("why_explanation_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.5.dp, SurfaceCardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Lightbulb,
                    contentDescription = null,
                    tint = TrueBlue,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.why_section_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = TrueBlueDark
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = reason,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 19.sp,
                    lineHeight = 28.sp
                ),
                color = InkPrimary
            )
        }
    }
}

@Composable
private fun ErrorResultCard(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onBackHome: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = AiRedSoft),
        border = BorderStroke(1.5.dp, AiRedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = AiRedDark,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.error_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = AiRedDark
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = InkPrimary
            )
            if (canRetry) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .testTag("try_again_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TrueBlue)
                ) {
                    Text(
                        text = stringResource(R.string.try_again_button),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            OutlinedButton(
                onClick = onBackHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("error_back_home_button"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, TrueBlue)
            ) {
                Text(
                    text = stringResource(R.string.back_home_button),
                    style = MaterialTheme.typography.labelLarge,
                    color = TrueBlue
                )
            }
        }
    }
}
