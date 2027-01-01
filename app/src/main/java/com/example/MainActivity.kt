package com.example

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.*
import com.example.ui.theme.GeoSleuthTheme
import com.example.viewmodel.AppScreen
import com.example.viewmodel.GeoSleuthViewModel

class MainActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      GeoSleuthTheme {
        GeoSleuthApp()
      }
    }
  }
}

@Composable
fun GeoSleuthApp(
  viewModel: GeoSleuthViewModel = viewModel()
) {
  val currentScreen by viewModel.currentScreen.collectAsState()
  val selectedBitmap by viewModel.selectedBitmap.collectAsState()
  val userHint by viewModel.userHint.collectAsState()
  val hasConsent by viewModel.hasPermissionConsent.collectAsState()
  val errorMessage by viewModel.errorMessage.collectAsState()
  val serverHealth by viewModel.serverHealth.collectAsState()
  val isServerSettingsOpen by viewModel.isServerSettingsOpen.collectAsState()
  val backendUrl by viewModel.serverConfig.backendUrl.collectAsState()

  val timelineSteps by viewModel.timelineSteps.collectAsState()
  val topCandidate by viewModel.liveTopCandidate.collectAsState()
  val pastJobs by viewModel.pastJobs.collectAsState()
  val photoMetadata by viewModel.photoMetadata.collectAsState()

  // Android Photo Picker (0-permission, Google Play policy compliant)
  val galleryLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    if (uri != null) {
      viewModel.setSelectedImageUri(uri)
    }
  }

  val cameraLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicturePreview()
  ) { bitmap: Bitmap? ->
    if (bitmap != null) {
      viewModel.setSelectedBitmap(bitmap)
    }
  }

  // Handle hardware / gesture back navigation
  BackHandler(enabled = isServerSettingsOpen || currentScreen !is AppScreen.Home) {
    if (isServerSettingsOpen) {
      viewModel.setServerSettingsOpen(false)
    } else {
      viewModel.navigateTo(AppScreen.Home)
    }
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      TopBar(
        serverHealth = serverHealth,
        onOpenServerSettings = { viewModel.setServerSettingsOpen(true) },
        onOpenHistory = { viewModel.navigateTo(AppScreen.History) }
      )
    }
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
    ) {
      when (val screen = currentScreen) {
        is AppScreen.Home -> {
          HomeDashboard(
            selectedBitmap = selectedBitmap,
            userHint = userHint,
            hasConsent = hasConsent,
            errorMessage = errorMessage,
            serverHealth = serverHealth,
            photoMetadata = photoMetadata,
            onPickPhoto = {
              galleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
              )
            },
            onTakePhoto = {
              cameraLauncher.launch(null)
            },
            onClearPhoto = { viewModel.clearSelectedImage() },
            onLoadSample = { bmp, hint ->
              viewModel.setSelectedBitmap(bmp, isSample = true)
              viewModel.setUserHint(hint)
              viewModel.setPermissionConsent(true)
            },
            onHintChanged = { viewModel.setUserHint(it) },
            onConsentChanged = { viewModel.setPermissionConsent(it) },
            onStartInvestigation = { viewModel.startInvestigation() },
            onOpenHistory = { viewModel.navigateTo(AppScreen.History) },
            onOpenServerSettings = { viewModel.setServerSettingsOpen(true) },
            onToggleBuiltinMode = { viewModel.toggleBuiltinMode(it) }
          )
        }

        is AppScreen.Progress -> {
          ProgressView(
            jobId = screen.jobId,
            steps = timelineSteps,
            topCandidate = topCandidate,
            onCancelJob = { viewModel.cancelInvestigation() }
          )
        }

        is AppScreen.Result -> {
          InvestigationResultView(
            result = screen.result,
            jobId = screen.jobId,
            backendBaseUrl = backendUrl,
            photoMetadata = photoMetadata,
            onReset = { viewModel.navigateTo(AppScreen.Home) }
          )
        }

        is AppScreen.History -> {
          HistoryView(
            jobs = pastJobs,
            onSelectJob = { job -> viewModel.openHistoricalJob(job) },
            onDeleteJob = { jobId -> viewModel.deleteHistoryJob(jobId) },
            onBackToHome = { viewModel.navigateTo(AppScreen.Home) }
          )
        }
      }

      // Backend Server Settings Dialog
      if (isServerSettingsOpen) {
        val useBuiltinEngine by viewModel.serverConfig.useBuiltinEngine.collectAsState()
        ServerSettingsDialog(
          currentUrl = backendUrl,
          useBuiltinEngine = useBuiltinEngine,
          serverHealth = serverHealth,
          authAndKeyManager = viewModel.authAndKeyManager,
          onDismiss = { viewModel.setServerSettingsOpen(false) },
          onToggleBuiltinMode = { viewModel.toggleBuiltinMode(it) },
          onSaveUrl = { viewModel.updateBackendUrl(it) },
          onTestHealth = { viewModel.testHealth() }
        )
      }
    }
  }
}
