package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AnalysisConfig
import com.example.audio.AnalysisState
import com.example.audio.GeneratorMode
import com.example.audio.WindowType
import com.example.ui.components.AcousticOrbCanvas
import com.example.ui.components.CollapsibleInstrumentPanel
import com.example.ui.components.InstrumentPanel
import com.example.ui.components.LabTopHeader
import com.example.ui.components.MetricReadoutCell
import com.example.ui.components.PrecisionSliderRow
import com.example.ui.components.TactileSegmentedControl
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SonicPalette
import com.example.ui.theme.SonicTextStyles
import com.example.viewmodel.SonicUiState
import java.util.Locale

@Composable
fun LiveAnalysisScreen(
    uiState: SonicUiState,
    onRequestMicPermission: () -> Unit,
    onStartRecording: () -> Unit,
    onPauseRecording: () -> Unit,
    onResumeRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onClearSession: () -> Unit,
    onImportAudio: () -> Unit,
    onUpdateFftSize: (Int) -> Unit,
    onUpdateOverlap: (Float) -> Unit,
    onUpdateWindow: (WindowType) -> Unit,
    onCaptureNoiseFloor: () -> Unit,
    onClearNoiseFloor: () -> Unit,
    onSplOffsetChange: (Float) -> Unit,
    onGateThresholdChange: (Float) -> Unit,
    onAddMarker: () -> Unit,
    onClearMarkers: () -> Unit,
    onGeneratorModeChange: (GeneratorMode) -> Unit,
    onGeneratorFreqChange: (Float) -> Unit,
    onToggleGenerator: () -> Unit,
    onOpenSaveDialog: () -> Unit,
    onOpenExportDialog: () -> Unit,
    onClearAnomalyBaseline: () -> Unit,
    onRecomputeRt60: () -> Unit,
    contentBottomPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val frame = uiState.currentFrame
    val isRecording = uiState.analysisState == AnalysisState.RECORDING
    val isPaused = uiState.analysisState == AnalysisState.PAUSED
    val isImporting = uiState.analysisState == AnalysisState.IMPORTING
    val rmsNormalized = if (frame != null) ((frame.rmsDb + 72f) / 66f).coerceIn(0f, 1f) else 0f

    val statusText = when (uiState.analysisState) {
        AnalysisState.RECORDING -> "CAPTURING"
        AnalysisState.PAUSED -> "PAUSED"
        AnalysisState.IMPORTING -> "IMPORTING"
        AnalysisState.LOADED_FILE -> "READY"
        AnalysisState.IDLE -> "STANDBY"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            bottom = contentBottomPadding.calculateBottomPadding() + 18.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LabTopHeader(
                moduleTitle = "Live Analysis",
                statusLabel = statusText,
                analysisState = uiState.analysisState,
                sourceBadge = uiState.sourceMetadata.sourceType
            )
        }

        // Microphone permission rationale card when not yet granted
        if (!uiState.hasMicPermission) {
            item {
                InstrumentPanel(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    accentColor = SonicPalette.AmberLuminous
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(SonicPalette.AmberTint),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = null,
                                    tint = SonicPalette.AmberLuminous,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.permission_mic_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = stringResource(R.string.permission_mic_body),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(SonicPalette.AmberLuminous)
                                .clickable { onRequestMicPermission() }
                                .testTag("grant_mic_permission_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.action_grant_mic),
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = SonicPalette.ObsidianVoid
                            )
                        }
                    }
                }
            }
        }

        // Hero Acoustic Resonance Dial & Live Readout
        item {
            InstrumentPanel(
                modifier = Modifier.padding(horizontal = 14.dp),
                accentColor = if (isRecording) SonicPalette.OrganicGreen else null
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.size(216.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AcousticOrbCanvas(
                            bands = frame?.spectrumBands ?: FloatArray(0),
                            rmsNormalized = rmsNormalized,
                            centroidHz = frame?.spectralCentroidHz ?: 0f,
                            isActive = isRecording || uiState.analysisState == AnalysisState.LOADED_FILE,
                            modifier = Modifier.fillMaxSize()
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (frame != null) String.format(Locale.US, "%.1f", frame.rmsDb) else "—",
                                style = SonicTextStyles.NumericHero,
                                color = if (isRecording) SonicPalette.OrganicGreen else SonicPalette.WarmWhite
                            )
                            Text(
                                text = "dBFS RMS",
                                style = SonicTextStyles.MicroTag.copy(
                                    color = if (isRecording) SonicPalette.OrganicGreen else SonicPalette.SoftGrey
                                )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = formatElapsed(uiState.elapsedMs),
                                style = MaterialTheme.typography.labelMedium.copy(color = SonicPalette.AmberLuminous)
                            )
                        }
                    }

                    // Skeuomorphic Transport Control Cluster
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when {
                            isRecording -> {
                                TransportButton(
                                    label = "PAUSE",
                                    icon = Icons.Rounded.Pause,
                                    accent = SonicPalette.AmberLuminous,
                                    filled = false,
                                    onClick = onPauseRecording,
                                    testTag = "transport_pause_button",
                                    modifier = Modifier.weight(1f)
                                )
                                TransportButton(
                                    label = "STOP",
                                    icon = Icons.Rounded.Stop,
                                    accent = SonicPalette.SignalRed,
                                    filled = true,
                                    onClick = onStopRecording,
                                    testTag = "transport_stop_button",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            isPaused -> {
                                TransportButton(
                                    label = "RESUME",
                                    icon = Icons.Rounded.PlayArrow,
                                    accent = SonicPalette.OrganicGreen,
                                    filled = true,
                                    onClick = onResumeRecording,
                                    testTag = "transport_resume_button",
                                    modifier = Modifier.weight(1f)
                                )
                                TransportButton(
                                    label = "STOP",
                                    icon = Icons.Rounded.Stop,
                                    accent = SonicPalette.SignalRed,
                                    filled = false,
                                    onClick = onStopRecording,
                                    testTag = "transport_stop_button",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            else -> {
                                TransportButton(
                                    label = "START CAPTURE",
                                    icon = Icons.Rounded.Mic,
                                    accent = SonicPalette.OrganicGreen,
                                    filled = true,
                                    enabled = !isImporting,
                                    onClick = {
                                        if (uiState.hasMicPermission) onStartRecording() else onRequestMicPermission()
                                    },
                                    testTag = "transport_start_button",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Event marker annotation strip while recording or paused
                    if (isRecording || isPaused) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TransportButton(
                                label = "DROP MARKER (${uiState.markers.size})",
                                icon = Icons.Rounded.Flag,
                                accent = SonicPalette.AmberLuminous,
                                filled = false,
                                onClick = onAddMarker,
                                testTag = "live_drop_marker_button",
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.markers.isNotEmpty()) {
                                TransportButton(
                                    label = "CLR",
                                    icon = Icons.Rounded.DeleteOutline,
                                    accent = SonicPalette.SoftGrey,
                                    filled = false,
                                    onClick = onClearMarkers,
                                    testTag = "live_clear_markers_button",
                                    modifier = Modifier.weight(0.45f)
                                )
                            }
                        }
                    }

                    // Session actions row when frames are captured
                    if (uiState.framesCollected > 0 && !isRecording) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TransportButton(
                                label = "SAVE",
                                icon = Icons.Rounded.BookmarkAdd,
                                accent = SonicPalette.AmberLuminous,
                                filled = false,
                                onClick = onOpenSaveDialog,
                                testTag = "live_save_session_button",
                                modifier = Modifier.weight(1f)
                            )
                            TransportButton(
                                label = "EXPORT",
                                icon = Icons.Rounded.Download,
                                accent = SonicPalette.MutedCyan,
                                filled = false,
                                onClick = onOpenExportDialog,
                                testTag = "live_export_model_button",
                                modifier = Modifier.weight(1f)
                            )
                            TransportButton(
                                label = "CLEAR",
                                icon = Icons.Rounded.DeleteOutline,
                                accent = SonicPalette.SoftGrey,
                                filled = false,
                                onClick = onClearSession,
                                testTag = "live_clear_session_button",
                                modifier = Modifier.weight(0.85f)
                            )
                        }
                    }
                }
            }
        }

        // Real-time stream telemetry
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricReadoutCell(
                    label = "Nodes",
                    value = "${uiState.manifold.nodes.size}",
                    unit = "3D",
                    accent = SonicPalette.AmberLuminous,
                    modifier = Modifier.weight(1f)
                )
                MetricReadoutCell(
                    label = "Centroid",
                    value = if (frame != null) formatHz(frame.spectralCentroidHz) else "—",
                    unit = "Hz",
                    accent = SonicPalette.OrganicGreen,
                    modifier = Modifier.weight(1f)
                )
                MetricReadoutCell(
                    label = "PCA Var",
                    value = if (uiState.manifold.nodes.size > 1)
                        String.format(Locale.US, "%.0f%%", uiState.manifold.cumulativeExplainedPercent)
                    else "—",
                    unit = "3PC",
                    accent = SonicPalette.MutedCyan,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Real-time Statistical Anomaly Monitor (visible when baseline armed from archive)
        if (uiState.anomalyBaseline != null) {
            item {
                val baseline = uiState.anomalyBaseline
                val assessment = uiState.anomalyAssessment
                val isAnomaly = assessment?.isAnomaly == true
                val accent = if (isAnomaly) SonicPalette.SignalRed else SonicPalette.OrganicGreen
                InstrumentPanel(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    accentColor = accent
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (isAnomaly) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                                    contentDescription = if (isAnomaly) "Anomaly detected" else "Nominal signal",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isAnomaly) "ANOMALY DETECTED" else "BASELINE NOMINAL",
                                    style = SonicTextStyles.MicroTag.copy(color = accent, fontWeight = FontWeight.Bold)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SonicPalette.GraphiteRecessed)
                                    .border(1.dp, SonicPalette.HairlineBorder, RoundedCornerShape(8.dp))
                                    .clickable { onClearAnomalyBaseline() }
                                    .padding(horizontal = 12.dp)
                                    .testTag("live_clear_anomaly_baseline"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("CLEAR", style = SonicTextStyles.MicroTag.copy(color = SonicPalette.SoftGrey))
                            }
                        }
                        Text(
                            text = "Ref: \"${baseline.sourceTitle}\" (${baseline.sampleCount} frames · threshold z=${String.format(Locale.US, "%.2f", baseline.threshold)})",
                            style = MaterialTheme.typography.bodySmall.copy(color = SonicPalette.SoftGrey)
                        )
                        if (assessment != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricReadoutCell(
                                    label = "Score z-RMS",
                                    value = String.format(Locale.US, "%.2f", assessment.score),
                                    unit = "σ",
                                    accent = accent,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricReadoutCell(
                                    label = "Threshold",
                                    value = String.format(Locale.US, "%.2f", assessment.threshold),
                                    unit = "σ",
                                    accent = SonicPalette.AmberLuminous,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricReadoutCell(
                                    label = "Top Drift",
                                    value = assessment.topFeatureName,
                                    unit = String.format(Locale.US, "%.1fσ", assessment.topFeatureZ),
                                    accent = SonicPalette.MutedCyan,
                                    modifier = Modifier.weight(1.2f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Local WAV / MP3 Audio File Import Panel
        item {
            CollapsibleInstrumentPanel(
                title = "Audio File Analyzer",
                subtitle = "WAV · MP3 · M4A · FLAC",
                accent = SonicPalette.MutedCyan,
                borderAccent = if (isImporting) SonicPalette.MutedCyan else null,
                initiallyExpanded = true,
                testTag = "toggle_file_analyzer_panel",
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                Text(
                    text = "Decode local audio files directly on-device via MediaCodec & PCM parser into full spectrum, MFCC, and 3D PCA manifold data.",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (isImporting) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { uiState.importProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = SonicPalette.MutedCyan,
                            trackColor = SonicPalette.ObsidianVoid
                        )
                        Text(
                            text = "ANALYZING ${(uiState.importProgress * 100).toInt()}%",
                            style = SonicTextStyles.MicroTag.copy(color = SonicPalette.MutedCyan)
                        )
                    }
                } else {
                    TransportButton(
                        label = stringResource(R.string.action_import_audio),
                        icon = Icons.Rounded.FileOpen,
                        accent = SonicPalette.AmberLuminous,
                        filled = false,
                        onClick = onImportAudio,
                        testTag = "live_import_audio_button",
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Hardware Processing Window & Overlap Console
        item {
            CollapsibleInstrumentPanel(
                title = "Processing Engine",
                subtitle = "Hop ${String.format(Locale.US, "%.1f", uiState.config.hopDurationMs)} ms",
                accent = SonicPalette.AmberLuminous,
                initiallyExpanded = false,
                testTag = "toggle_processing_engine_panel",
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                Text(
                    text = "FFT WINDOW SIZE (SAMPLES)",
                    style = SonicTextStyles.MicroTag
                )
                TactileSegmentedControl(
                    options = AnalysisConfig.SUPPORTED_FFT_SIZES,
                    selected = uiState.config.fftSize,
                    labelProvider = { "$it" },
                    onSelect = onUpdateFftSize,
                    testTagPrefix = "live_fft"
                )

                Text(
                    text = "FRAME OVERLAP RATIO",
                    style = SonicTextStyles.MicroTag
                )
                TactileSegmentedControl(
                    options = AnalysisConfig.SUPPORTED_OVERLAPS,
                    selected = uiState.config.overlapRatio,
                    labelProvider = { "${(it * 100).toInt()}%" },
                    onSelect = onUpdateOverlap,
                    testTagPrefix = "live_overlap",
                    accentColor = SonicPalette.OrganicGreen
                )

                Text(
                    text = "WINDOWING FUNCTION",
                    style = SonicTextStyles.MicroTag
                )
                TactileSegmentedControl(
                    options = WindowType.entries,
                    selected = uiState.config.windowType,
                    labelProvider = { it.shortLabel },
                    onSelect = onUpdateWindow,
                    testTagPrefix = "live_win",
                    accentColor = SonicPalette.MutedCyan
                )
            }
        }

        // Calibration, Noise Floor Subtraction & Threshold Gate
        item {
            CollapsibleInstrumentPanel(
                title = "Calibration & Conditioning",
                subtitle = if (uiState.noiseFloorActive) "NR ACTIVE" else "SPL + GATE",
                accent = SonicPalette.OrganicGreen,
                borderAccent = if (uiState.noiseFloorActive) SonicPalette.OrganicGreen else null,
                initiallyExpanded = false,
                testTag = "toggle_calibration_panel",
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TransportButton(
                        label = if (uiState.noiseFloorActive) "RE-CAPTURE NR" else "CAPTURE NOISE",
                        icon = Icons.Rounded.GraphicEq,
                        accent = SonicPalette.OrganicGreen,
                        filled = uiState.noiseFloorActive,
                        enabled = isRecording,
                        onClick = onCaptureNoiseFloor,
                        testTag = "live_capture_noise_button",
                        modifier = Modifier.weight(1f)
                    )
                    if (uiState.noiseFloorActive) {
                        TransportButton(
                            label = "CLEAR",
                            icon = Icons.Rounded.DeleteOutline,
                            accent = SonicPalette.SoftGrey,
                            filled = false,
                            onClick = onClearNoiseFloor,
                            testTag = "live_clear_noise_button",
                            modifier = Modifier.weight(0.55f)
                        )
                    }
                }
                PrecisionSliderRow(
                    label = "SPL Calibration Offset",
                    valueText = "+${uiState.splOffsetDb.toInt()} dB",
                    value = uiState.splOffsetDb,
                    valueRange = 60f..120f,
                    onValueChange = onSplOffsetChange,
                    accent = SonicPalette.AmberLuminous,
                    testTag = "live_spl_offset_slider"
                )
                PrecisionSliderRow(
                    label = "Trigger Gate Threshold",
                    valueText = if (uiState.gateThresholdDb <= -95f) "OFF" else "${uiState.gateThresholdDb.toInt()} dBFS",
                    value = uiState.gateThresholdDb,
                    valueRange = -96f..-24f,
                    onValueChange = onGateThresholdChange,
                    accent = SonicPalette.MutedCyan,
                    testTag = "live_gate_threshold_slider"
                )
                if (uiState.framesCollected >= 8) {
                    val rt = uiState.rt60
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (rt?.isValid == true) {
                                "RT60: ${String.format(Locale.US, "%.2fs", rt.rt60Seconds)} (${rt.method}, R²=${String.format(Locale.US, "%.2f", rt.rSquared)})"
                            } else {
                                "RT60: Not measured"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(color = SonicPalette.SoftGrey),
                            modifier = Modifier.weight(1f)
                        )
                        TransportButton(
                            label = "RT60",
                            icon = Icons.Rounded.GraphicEq,
                            accent = SonicPalette.MutedCyan,
                            filled = false,
                            onClick = onRecomputeRt60,
                            testTag = "live_measure_rt60_button",
                            modifier = Modifier.width(108.dp)
                        )
                    }
                }
            }
        }

        // Built-in Calibration Signal Generator (Sine / Log Sweep / Pink / White)
        item {
            CollapsibleInstrumentPanel(
                title = "Calibration Signal Generator",
                subtitle = if (uiState.generatorRunning) "OUTPUT ON" else "44.1 kHz",
                accent = SonicPalette.WarmOrange,
                borderAccent = if (uiState.generatorRunning) SonicPalette.WarmOrange else null,
                initiallyExpanded = false,
                testTag = "toggle_generator_panel",
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                TactileSegmentedControl(
                    options = GeneratorMode.entries,
                    selected = uiState.generatorMode,
                    labelProvider = { it.label },
                    onSelect = onGeneratorModeChange,
                    testTagPrefix = "live_gen_mode",
                    accentColor = SonicPalette.WarmOrange
                )
                if (uiState.generatorMode == GeneratorMode.SINE) {
                    PrecisionSliderRow(
                        label = "Tone Frequency",
                        valueText = "${formatHz(uiState.generatorFreqHz)} Hz",
                        value = uiState.generatorFreqHz,
                        valueRange = 60f..8000f,
                        onValueChange = onGeneratorFreqChange,
                        accent = SonicPalette.AmberLuminous,
                        testTag = "live_gen_freq_slider"
                    )
                }
                TransportButton(
                    label = if (uiState.generatorRunning) "STOP GENERATOR" else "PLAY ${uiState.generatorMode.label}",
                    icon = if (uiState.generatorRunning) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                    accent = if (uiState.generatorRunning) SonicPalette.SignalRed else SonicPalette.WarmOrange,
                    filled = uiState.generatorRunning,
                    onClick = onToggleGenerator,
                    testTag = "live_gen_toggle_button",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun TransportButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    filled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val bgBrush = if (filled && enabled) {
        Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.80f)))
    } else {
        Brush.verticalGradient(listOf(SonicPalette.GraphiteBezel, SonicPalette.GraphiteElevated))
    }
    val contentColor = if (filled && enabled) SonicPalette.ObsidianVoid else if (enabled) accent else SonicPalette.DimGrey

    Row(
        modifier = modifier
            .heightIn(min = 50.dp)
            .shadow(if (filled) 8.dp else 4.dp, RoundedCornerShape(15.dp))
            .clip(RoundedCornerShape(15.dp))
            .background(bgBrush)
            .border(
                1.dp,
                if (enabled) accent.copy(alpha = if (filled) 0.85f else 0.45f) else SonicPalette.HairlineBorder,
                RoundedCornerShape(15.dp)
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = MaterialTheme.typography.labelMedium.fontSize,
            color = contentColor,
            maxLines = 1
        )
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val tenths = (ms % 1000L) / 100L
    return String.format(Locale.US, "%02d:%02d.%d", mins, secs, tenths)
}
