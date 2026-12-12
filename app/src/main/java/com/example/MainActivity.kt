package com.example

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.firebase.configureAppCheck
import com.example.media.MediaUtils
import com.example.ui.TrueEyeAnalysisScreen
import com.example.ui.TrueEyeHomeScreen
import com.example.ui.theme.SurfaceWhite
import com.example.ui.theme.TrueEyeTheme
import com.example.viewmodel.TrueEyeUiState
import com.example.viewmodel.TrueEyeViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check before UI, ViewModels, or any Firebase operations.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            TrueEyeTheme {
                val viewModel: TrueEyeViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }

                val photoPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia()
                ) { uri ->
                    if (uri != null) {
                        viewModel.analyzeUri(uri)
                    }
                }

                val takePhotoLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.TakePicture()
                ) { success ->
                    val uri = pendingCameraUriString?.let(Uri::parse)
                    pendingCameraUriString = null
                    if (success && uri != null) {
                        viewModel.analyzeUri(uri)
                    }
                }

                val captureVideoLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CaptureVideo()
                ) { success ->
                    val uri = pendingCameraUriString?.let(Uri::parse)
                    pendingCameraUriString = null
                    if (success && uri != null) {
                        viewModel.analyzeUri(uri)
                    }
                }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = SurfaceWhite,
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { innerPadding ->
                    when (val state = uiState) {
                        is TrueEyeUiState.Home -> {
                            TrueEyeHomeScreen(
                                contentPadding = innerPadding,
                                onPickFromGallery = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                        )
                                    )
                                },
                                onTakePhoto = {
                                    val uri = MediaUtils.createTempMediaUri(
                                        context = this@MainActivity,
                                        isVideo = false
                                    )
                                    pendingCameraUriString = uri.toString()
                                    takePhotoLauncher.launch(uri)
                                },
                                onRecordVideo = {
                                    val uri = MediaUtils.createTempMediaUri(
                                        context = this@MainActivity,
                                        isVideo = true
                                    )
                                    pendingCameraUriString = uri.toString()
                                    captureVideoLauncher.launch(uri)
                                },
                                onTrySample = { isAiSample ->
                                    viewModel.analyzeSample(isAiSample)
                                }
                            )
                        }

                        is TrueEyeUiState.Analyzing,
                        is TrueEyeUiState.Result,
                        is TrueEyeUiState.Error -> {
                            TrueEyeAnalysisScreen(
                                state = state,
                                contentPadding = innerPadding,
                                onRetry = { viewModel.retryCurrentMedia() },
                                onCheckAnother = { viewModel.resetToHome() }
                            )
                        }
                    }
                }
            }
        }
    }
}
