package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.audio.AnalysisState
import com.example.math.ModelExportFormat
import com.example.ui.components.ExportModelDialog
import com.example.ui.components.LabBottomBar
import com.example.ui.components.LabNavigationRail
import com.example.ui.components.LabTab
import com.example.ui.screens.ExperimentsScreen
import com.example.ui.screens.LiveAnalysisScreen
import com.example.ui.screens.Manifold3DScreen
import com.example.ui.screens.SpectrumLabScreen
import com.example.ui.theme.SonicManifoldTheme
import com.example.ui.theme.SonicPalette
import com.example.ui.theme.SonicTextStyles
import com.example.viewmodel.SonicViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: SonicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.setMicPermissionGranted(granted)

        setContent {
            SonicManifoldTheme {
                SonicManifoldApp(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.setMicPermissionGranted(granted)
    }
}

@Composable
private fun SonicManifoldApp(viewModel: SonicViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val experiments by viewModel.experiments.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(LabTab.SPECTRUM) }
    var isNavExpanded by rememberSaveable { mutableStateOf(true) }
    var showSaveDialog by remember { mutableStateOf(false) }
    // null = hidden; Pair(isOpen=true, experimentId=null means active session, non-null means archived experiment)
    var exportTargetExpId by remember { mutableStateOf<Long?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setMicPermissionGranted(granted)
        if (granted) {
            viewModel.startLiveRecording()
        }
    }

    // Zero-permission SAF picker for WAV / MP3 / M4A / FLAC
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importAudioUri(uri)
        }
    }

    // Zero-permission SAF savers per mathematical model export format
    val txtSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ModelExportFormat.TXT.mimeType)
    ) { uri ->
        if (uri != null) viewModel.writePendingExportToUri(uri)
    }
    val jsonSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ModelExportFormat.JSON.mimeType)
    ) { uri ->
        if (uri != null) viewModel.writePendingExportToUri(uri)
    }
    val csvSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ModelExportFormat.CSV.mimeType)
    ) { uri ->
        if (uri != null) viewModel.writePendingExportToUri(uri)
    }
    val pySaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ModelExportFormat.PYTHON.mimeType)
    ) { uri ->
        if (uri != null) viewModel.writePendingExportToUri(uri)
    }
    val pngReportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri != null) viewModel.writePendingBinaryReportToUri(uri)
    }
    val pdfReportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) viewModel.writePendingBinaryReportToUri(uri)
    }
    // Zero-permission SAF picker to re-import previously exported JSON acoustic models
    val jsonImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importJsonModelUri(uri)
            currentTab = LabTab.MANIFOLD
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Handle back button cleanly from secondary tabs back to SPECTRUM
    BackHandler(enabled = currentTab != LabTab.SPECTRUM) {
        currentTab = LabTab.SPECTRUM
    }

    val isRecording = uiState.analysisState == AnalysisState.RECORDING

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        SonicPalette.GraphiteBase,
                        SonicPalette.ObsidianVoid
                    )
                )
            )
    ) {
        val useSideRail = maxWidth >= 600.dp
        val animatedBottomPad by animateDpAsState(
            targetValue = when {
                useSideRail -> 8.dp
                isNavExpanded -> 108.dp
                else -> 64.dp
            },
            animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
            label = "bottom_content_pad"
        )
        val snackbarBottomPad by animateDpAsState(
            targetValue = when {
                useSideRail -> 16.dp
                isNavExpanded -> 114.dp
                else -> 72.dp
            },
            animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
            label = "snackbar_bottom_pad"
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = snackbarBottomPad)
                ) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = SonicPalette.GraphiteBezel,
                        contentColor = SonicPalette.WarmWhite,
                        actionColor = SonicPalette.AmberLuminous,
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }
        ) { _ ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                if (useSideRail) {
                    LabNavigationRail(
                        currentTab = currentTab,
                        isRecording = isRecording,
                        isExpanded = isNavExpanded,
                        onToggleExpanded = { isNavExpanded = !isNavExpanded },
                        onSelect = { currentTab = it }
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    val bottomPad = PaddingValues(bottom = animatedBottomPad)

                    when (currentTab) {
                        LabTab.SPECTRUM -> SpectrumLabScreen(
                            uiState = uiState,
                            spectrogramBitmap = viewModel.spectrogramBitmap,
                            onUpdateFftSize = viewModel::updateFftSize,
                            onUpdateOverlap = viewModel::updateOverlap,
                            onUpdateWindow = viewModel::updateWindowType,
                            onToggleFreeze = viewModel::toggleSpectrumFreeze,
                            onLockReference = viewModel::lockReferenceSpectrum,
                            onClearReference = viewModel::clearReferenceSpectrum,
                            onCaptureNoiseFloor = viewModel::captureNoiseFloor,
                            onClearNoiseFloor = viewModel::clearNoiseFloor,
                            onRequestImportAudio = {
                                audioPickerLauncher.launch(arrayOf("audio/*"))
                            },
                            onOpenSaveDialog = { showSaveDialog = true },
                            onOpenExportDialog = {
                                exportTargetExpId = null
                                showExportDialog = true
                            },
                            onRecomputeRt60 = viewModel::recomputeRt60,
                            onNavigateToLive = { currentTab = LabTab.LIVE },
                            contentBottomPadding = bottomPad
                        )

                        LabTab.MANIFOLD -> Manifold3DScreen(
                            uiState = uiState,
                            onNodeSizeChange = viewModel::updateNodeSize,
                            onEdgeIntensityChange = viewModel::updateEdgeIntensity,
                            onToggleAutoOrbit = viewModel::toggleAutoOrbit,
                            onToggleTrajectory = viewModel::toggleTrajectory,
                            onToggleTrajectoryPlayback = viewModel::toggleTrajectoryPlayback,
                            onScrubTrajectory = viewModel::scrubTrajectoryTo,
                            onResetCamera = viewModel::triggerCameraReset,
                            onSelectNode = viewModel::selectManifoldNode,
                            onColorModeChange = viewModel::setManifoldColorMode,
                            onClusterCountChange = viewModel::setClusterCount,
                            onOpenSaveDialog = { showSaveDialog = true },
                            onOpenExportDialog = {
                                exportTargetExpId = null
                                showExportDialog = true
                            },
                            contentBottomPadding = bottomPad
                        )

                        LabTab.LIVE -> LiveAnalysisScreen(
                            uiState = uiState,
                            onRequestMicPermission = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onStartRecording = viewModel::startLiveRecording,
                            onPauseRecording = viewModel::pauseRecording,
                            onResumeRecording = viewModel::resumeRecording,
                            onStopRecording = viewModel::stopRecording,
                            onClearSession = viewModel::clearSession,
                            onImportAudio = {
                                audioPickerLauncher.launch(arrayOf("audio/*"))
                            },
                            onUpdateFftSize = viewModel::updateFftSize,
                            onUpdateOverlap = viewModel::updateOverlap,
                            onUpdateWindow = viewModel::updateWindowType,
                            onCaptureNoiseFloor = viewModel::captureNoiseFloor,
                            onClearNoiseFloor = viewModel::clearNoiseFloor,
                            onSplOffsetChange = viewModel::setSplOffsetDb,
                            onGateThresholdChange = viewModel::setGateThresholdDb,
                            onAddMarker = { viewModel.addEventMarker() },
                            onClearMarkers = viewModel::clearMarkers,
                            onGeneratorModeChange = viewModel::setGeneratorMode,
                            onGeneratorFreqChange = viewModel::setGeneratorFrequency,
                            onToggleGenerator = viewModel::toggleGenerator,
                            onOpenSaveDialog = { showSaveDialog = true },
                            onOpenExportDialog = {
                                exportTargetExpId = null
                                showExportDialog = true
                            },
                            onClearAnomalyBaseline = viewModel::clearAnomalyBaseline,
                            onRecomputeRt60 = viewModel::recomputeRt60,
                            contentBottomPadding = bottomPad
                        )

                        LabTab.ARCHIVE -> ExperimentsScreen(
                            uiState = uiState,
                            experiments = experiments,
                            onLoadExperiment = { id ->
                                viewModel.loadExperiment(id) {
                                    currentTab = LabTab.MANIFOLD
                                }
                            },
                            onExportCsv = { id ->
                                exportTargetExpId = id
                                showExportDialog = true
                            },
                            onImportJsonModel = {
                                jsonImportLauncher.launch(arrayOf("application/json", "*/*"))
                            },
                            onDeleteExperiment = viewModel::deleteExperiment,
                            onToggleCompare = viewModel::toggleCompareExperiment,
                            onClearComparison = viewModel::clearComparison,
                            onSetAnomalyBaseline = viewModel::setAnomalyBaselineFromExperiment,
                            onOpenSaveDialog = { showSaveDialog = true },
                            contentBottomPadding = bottomPad
                        )
                    }

                    // Transient error toast banner if hardware/permission error occurs
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.errorBanner != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 64.dp, start = 16.dp, end = 16.dp)
                    ) {
                        uiState.errorBanner?.let { err ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SonicPalette.SignalRed.copy(alpha = 0.2f))
                                    .border(1.dp, SonicPalette.SignalRed.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall.copy(color = SonicPalette.WarmWhite),
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = viewModel::dismissError) {
                                    Text("DISMISS", style = SonicTextStyles.MicroTag.copy(color = SonicPalette.WarmWhite))
                                }
                            }
                        }
                    }

                    if (!useSideRail) {
                        LabBottomBar(
                            currentTab = currentTab,
                            isRecording = isRecording,
                            isExpanded = isNavExpanded,
                            onToggleExpanded = { isNavExpanded = !isNavExpanded },
                            onSetExpanded = { isNavExpanded = it },
                            onSelect = { currentTab = it },
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        SaveExperimentDialog(
            defaultTitle = remember(uiState.sourceMetadata.sourceName) {
                val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                val prefix = if (uiState.sourceMetadata.sourceType == "MICROPHONE") "Field Capture" else uiState.sourceMetadata.sourceName.substringBeforeLast('.')
                "$prefix $stamp"
            },
            frameCount = uiState.framesCollected,
            onDismiss = { showSaveDialog = false },
            onSave = { title, notes ->
                showSaveDialog = false
                viewModel.saveCurrentSession(title, notes)
            }
        )
    }

    if (showExportDialog) {
        val targetExp = exportTargetExpId?.let { id -> experiments.find { it.id == id } }
        val defaultExportTitle = remember(exportTargetExpId, uiState.sourceMetadata.sourceName) {
            targetExp?.title ?: if (uiState.sourceMetadata.sourceType == "MICROPHONE") {
                "Acoustic Capture ${SimpleDateFormat("HHmmss", Locale.US).format(Date())}"
            } else {
                uiState.sourceMetadata.sourceName.substringBeforeLast('.')
            }
        }
        ExportModelDialog(
            defaultTitle = defaultExportTitle,
            isActiveSession = exportTargetExpId == null,
            frameCount = targetExp?.frameCount ?: uiState.framesCollected,
            onDismiss = { showExportDialog = false },
            onSaveToFile = { format, includeFrames, title ->
                showExportDialog = false
                viewModel.prepareModelExport(
                    experimentId = exportTargetExpId,
                    format = format,
                    includeFrameVectors = includeFrames,
                    customTitle = title
                ) { suggestedName, _ ->
                    when (format) {
                        ModelExportFormat.TXT -> txtSaverLauncher.launch(suggestedName)
                        ModelExportFormat.JSON -> jsonSaverLauncher.launch(suggestedName)
                        ModelExportFormat.PYTHON -> pySaverLauncher.launch(suggestedName)
                        ModelExportFormat.CSV -> csvSaverLauncher.launch(suggestedName)
                    }
                }
            },
            onShareText = { format, includeFrames, title ->
                showExportDialog = false
                viewModel.buildModelShareText(
                    experimentId = exportTargetExpId,
                    format = format,
                    includeFrameVectors = includeFrames,
                    customTitle = title
                ) { subject, body, mime ->
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mime
                        putExtra(Intent.EXTRA_SUBJECT, "Sonic Manifold AI Model: $subject")
                        putExtra(Intent.EXTRA_TEXT, body)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Share Sound Model"))
                }
            },
            onExportReport = { type, title ->
                showExportDialog = false
                viewModel.prepareVisualReportExport(
                    type = type,
                    customTitle = title
                ) { suggestedName, _ ->
                    if (type == "pdf") pdfReportLauncher.launch(suggestedName)
                    else pngReportLauncher.launch(suggestedName)
                }
            }
        )
    }
}

@Composable
private fun SaveExperimentDialog(
    defaultTitle: String,
    frameCount: Int,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var title by remember { mutableStateOf(defaultTitle) }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SonicPalette.GraphiteCard,
        titleContentColor = SonicPalette.WarmWhite,
        textContentColor = SonicPalette.SoftGrey,
        title = {
            Column {
                Text("Save Experiment", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = "$frameCount acoustic frames with FFT, MFCC & PCA coordinates",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Experiment Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_exp_title_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SonicPalette.AmberLuminous,
                        unfocusedBorderColor = SonicPalette.HairlineBorder,
                        focusedTextColor = SonicPalette.WarmWhite,
                        unfocusedTextColor = SonicPalette.WarmWhite
                    )
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Observation Notes (optional)") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_exp_notes_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SonicPalette.OrganicGreen,
                        unfocusedBorderColor = SonicPalette.HairlineBorder,
                        focusedTextColor = SonicPalette.WarmWhite,
                        unfocusedTextColor = SonicPalette.WarmWhite
                    )
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title, notes) },
                modifier = Modifier.testTag("confirm_save_exp_button")
            ) {
                Text("SAVE", color = SonicPalette.AmberLuminous)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = SonicPalette.SoftGrey)
            }
        }
    )
}
