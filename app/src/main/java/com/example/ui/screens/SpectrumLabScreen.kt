package com.example.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AnalysisConfig
import com.example.audio.AnalysisState
import com.example.audio.WindowType
import com.example.ui.components.CollapsibleInstrumentPanel
import com.example.ui.components.EmptyInstrumentOverlay
import com.example.ui.components.InstrumentPanel
import com.example.ui.components.LabTopHeader
import com.example.ui.components.MetricReadoutCell
import com.example.ui.components.MfccBarsCanvas
import com.example.ui.components.RecessedDisplay
import com.example.ui.components.SectionHeaderTag
import com.example.ui.components.SpectrogramCanvas
import com.example.ui.components.SpectrumCanvas
import com.example.ui.components.TactileSegmentedControl
import com.example.ui.components.WaveformCanvas
import com.example.ui.theme.SonicPalette
import com.example.ui.theme.SonicTextStyles
import com.example.viewmodel.SonicUiState
import java.util.Locale

@Composable
fun SpectrumLabScreen(
    uiState: SonicUiState,
    spectrogramBitmap: Bitmap,
    onUpdateFftSize: (Int) -> Unit,
    onUpdateOverlap: (Float) -> Unit,
    onUpdateWindow: (WindowType) -> Unit,
    onToggleFreeze: () -> Unit,
    onLockReference: () -> Unit,
    onClearReference: () -> Unit,
    onCaptureNoiseFloor: () -> Unit,
    onClearNoiseFloor: () -> Unit,
    onRequestImportAudio: () -> Unit,
    onOpenSaveDialog: () -> Unit,
    onOpenExportDialog: () -> Unit,
    onNavigateToLive: () -> Unit,
    contentBottomPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    var showParams by remember { mutableStateOf(false) }
    val frame = uiState.currentFrame

    val statusText = when (uiState.analysisState) {
        AnalysisState.RECORDING -> "LIVE"
        AnalysisState.PAUSED -> "PAUSED"
        AnalysisState.IMPORTING -> "DECODING"
        AnalysisState.LOADED_FILE -> "LOADED"
        AnalysisState.IDLE -> "IDLE"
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
                moduleTitle = "Spectrum Lab",
                statusLabel = statusText,
                analysisState = uiState.analysisState,
                sourceBadge = uiState.sourceMetadata.sourceType,
                trailingAction = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { showParams = !showParams },
                            modifier = Modifier.testTag("toggle_dsp_params_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Toggle DSP parameters",
                                tint = if (showParams) SonicPalette.AmberLuminous else SonicPalette.SoftGrey,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenExportDialog,
                            enabled = uiState.framesCollected > 0,
                            modifier = Modifier.testTag("spectrum_export_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Export mathematical sound model",
                                tint = if (uiState.framesCollected > 0) SonicPalette.MutedCyan else SonicPalette.DimGrey,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenSaveDialog,
                            enabled = uiState.framesCollected > 0,
                            modifier = Modifier.testTag("spectrum_save_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = stringResource(R.string.action_save_experiment),
                                tint = if (uiState.framesCollected > 0) SonicPalette.OrganicGreen else SonicPalette.DimGrey,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            )
        }

        if (showParams) {
            item {
                InstrumentPanel(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    accentColor = SonicPalette.AmberLuminous
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeaderTag(
                            title = "DSP Parameters",
                            subtitle = "${String.format(Locale.US, "%.1f", uiState.config.windowDurationMs)} ms window"
                        )
                        TactileSegmentedControl(
                            options = AnalysisConfig.SUPPORTED_FFT_SIZES,
                            selected = uiState.config.fftSize,
                            labelProvider = { "$it" },
                            onSelect = onUpdateFftSize,
                            testTagPrefix = "spec_fft"
                        )
                        TactileSegmentedControl(
                            options = AnalysisConfig.SUPPORTED_OVERLAPS,
                            selected = uiState.config.overlapRatio,
                            labelProvider = { "${(it * 100).toInt()}%" },
                            onSelect = onUpdateOverlap,
                            testTagPrefix = "spec_overlap",
                            accentColor = SonicPalette.OrganicGreen
                        )
                        TactileSegmentedControl(
                            options = WindowType.entries,
                            selected = uiState.config.windowType,
                            labelProvider = { it.shortLabel },
                            onSelect = onUpdateWindow,
                            testTagPrefix = "spec_win",
                            accentColor = SonicPalette.MutedCyan
                        )
                    }
                }
            }
        }

        // Dynamic FFT Frequency Spectrum
        item {
            InstrumentPanel(
                modifier = Modifier.padding(horizontal = 14.dp),
                accentColor = if (uiState.hasSignal) SonicPalette.AmberLuminous else null
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeaderTag(
                        title = "FFT Magnitude Spectrum",
                        subtitle = "${uiState.config.fftSize}-pt ${uiState.config.windowType.label} · ${uiState.config.sampleRate / 1000}kHz"
                    )
                    RecessedDisplay(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                    ) {
                        SpectrumCanvas(
                            bands = frame?.spectrumBands ?: FloatArray(0),
                            peakHold = uiState.peakHoldBands,
                            centroidHz = frame?.spectralCentroidHz ?: 0f,
                            sampleRate = uiState.config.sampleRate,
                            hasSignal = uiState.hasSignal,
                            referenceBands = uiState.referenceBands
                        )
                        if (!uiState.hasSignal) {
                            EmptyInstrumentOverlay(
                                title = stringResource(R.string.idle_awaiting_signal),
                                subtitle = stringResource(R.string.idle_awaiting_hint)
                            )
                        }
                    }

                    // Freeze / A-B Reference / Noise Floor quick strip
                    if (uiState.hasSignal) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QuickActionPill(
                                label = if (uiState.isSpectrumFrozen) "FROZEN" else "FREEZE",
                                accent = if (uiState.isSpectrumFrozen) SonicPalette.MutedCyan else SonicPalette.SoftGrey,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.AcUnit,
                                        contentDescription = "Freeze spectrum",
                                        tint = if (uiState.isSpectrumFrozen) SonicPalette.MutedCyan else SonicPalette.SoftGrey,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                onClick = onToggleFreeze,
                                testTag = "spectrum_freeze_button",
                                modifier = Modifier.weight(1f)
                            )
                            val hasRef = uiState.referenceBands != null
                            QuickActionPill(
                                label = if (hasRef) "CLR REF" else "REF A",
                                accent = if (hasRef) SonicPalette.WarmOrange else SonicPalette.AmberLuminous,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Compare,
                                        contentDescription = if (hasRef) "Clear reference curve" else "Lock reference curve A",
                                        tint = if (hasRef) SonicPalette.WarmOrange else SonicPalette.AmberLuminous,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                onClick = { if (hasRef) onClearReference() else onLockReference() },
                                testTag = "spectrum_ref_button",
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.analysisState == AnalysisState.RECORDING || uiState.noiseFloorActive) {
                                QuickActionPill(
                                    label = if (uiState.noiseFloorActive) "NOISE ON" else "NR SUB",
                                    accent = if (uiState.noiseFloorActive) SonicPalette.OrganicGreen else SonicPalette.SoftGrey,
                                    icon = {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = "Toggle noise floor subtraction",
                                            tint = if (uiState.noiseFloorActive) SonicPalette.OrganicGreen else SonicPalette.SoftGrey,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    onClick = { if (uiState.noiseFloorActive) onClearNoiseFloor() else onCaptureNoiseFloor() },
                                    testTag = "spectrum_noise_floor_button",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (!uiState.hasSignal) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuickActionPill(
                                label = "OPEN LIVE LAB",
                                accent = SonicPalette.OrganicGreen,
                                onClick = onNavigateToLive,
                                testTag = "empty_open_live_button",
                                modifier = Modifier.weight(1f)
                            )
                            QuickActionPill(
                                label = "IMPORT AUDIO",
                                accent = SonicPalette.AmberLuminous,
                                icon = {
                                    Icon(
                                        imageVector = Icons.Rounded.FileOpen,
                                        contentDescription = null,
                                        tint = SonicPalette.AmberLuminous,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                onClick = onRequestImportAudio,
                                testTag = "empty_import_audio_button",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Real-time Spectral Descriptor Readouts
        item {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricReadoutCell(
                        label = "Centroid",
                        value = if (frame != null) formatHz(frame.spectralCentroidHz) else "—",
                        unit = if (frame != null) "Hz" else "",
                        accent = SonicPalette.AmberLuminous,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutCell(
                        label = "Spread",
                        value = if (frame != null) formatHz(frame.spectralSpreadHz) else "—",
                        unit = if (frame != null) "Hz" else "",
                        accent = SonicPalette.OrganicGreen,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutCell(
                        label = "Flux",
                        value = if (frame != null) String.format(Locale.US, "%.3f", frame.spectralFlux) else "—",
                        unit = "L2",
                        accent = SonicPalette.MutedCyan,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricReadoutCell(
                        label = "Peak Freq",
                        value = if (frame != null) formatHz(frame.dominantFreqHz) else "—",
                        unit = if (frame != null) "Hz" else "",
                        accent = SonicPalette.WarmOrange,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutCell(
                        label = "RMS Level",
                        value = if (frame != null) String.format(Locale.US, "%.1f", frame.rmsDb) else "—",
                        unit = "dBFS",
                        accent = SonicPalette.OrganicGreen,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutCell(
                        label = "Frames",
                        value = "${uiState.framesCollected}",
                        unit = "n",
                        accent = SonicPalette.AmberLuminous,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricReadoutCell(
                        label = "dBA SPL",
                        value = if (frame != null) String.format(Locale.US, "%.1f", (frame.dbA + uiState.splOffsetDb).coerceAtLeast(0f)) else "—",
                        unit = "dBA",
                        accent = SonicPalette.AmberLuminous,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutCell(
                        label = "dBC SPL",
                        value = if (frame != null) String.format(Locale.US, "%.1f", (frame.dbC + uiState.splOffsetDb).coerceAtLeast(0f)) else "—",
                        unit = "dBC",
                        accent = SonicPalette.MutedCyan,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutCell(
                        label = "Pitch F0",
                        value = if (frame != null && frame.pitchConfidence >= 0.45f && frame.pitchHz > 0f) {
                            formatHz(frame.pitchHz)
                        } else "—",
                        unit = if (frame != null && frame.pitchConfidence >= 0.45f && frame.pitchHz > 0f) "Hz" else "",
                        accent = SonicPalette.OrganicGreen,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricReadoutCell(
                        label = "Flatness",
                        value = if (frame != null) String.format(Locale.US, "%.2f", frame.spectralFlatness) else "—",
                        unit = "SFM",
                        accent = SonicPalette.SoftGrey,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutCell(
                        label = "Rolloff 85",
                        value = if (frame != null) formatHz(frame.spectralRolloff85Hz) else "—",
                        unit = if (frame != null) "Hz" else "",
                        accent = SonicPalette.WarmOrange,
                        modifier = Modifier.weight(1f)
                    )
                    MetricReadoutCell(
                        label = "Crest",
                        value = if (frame != null) String.format(Locale.US, "%.1f", frame.crestFactorDb) else "—",
                        unit = "dB",
                        accent = SonicPalette.MutedCyan,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Scrolling Spectrogram
        item {
            CollapsibleInstrumentPanel(
                title = "Scrolling Spectrogram",
                subtitle = "Log-Freq · Waterfall",
                accent = SonicPalette.OrganicGreen,
                initiallyExpanded = true,
                testTag = "toggle_spectrogram_panel",
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                RecessedDisplay(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                ) {
                    SpectrogramCanvas(
                        bitmap = spectrogramBitmap,
                        version = uiState.spectrogramVersion
                    )
                    if (!uiState.hasSignal) {
                        EmptyInstrumentOverlay(
                            title = "SPECTROGRAM STANDBY",
                            subtitle = "Frequency-time energy history renders live."
                        )
                    }
                }
            }
        }

        // Signal Amplitude Waveform
        item {
            CollapsibleInstrumentPanel(
                title = "Amplitude Oscilloscope",
                subtitle = if (frame != null) "ZCR ${String.format(Locale.US, "%.3f", frame.zeroCrossingRate)}" else "Time Domain",
                accent = SonicPalette.MutedCyan,
                initiallyExpanded = true,
                testTag = "toggle_oscilloscope_panel",
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                RecessedDisplay(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                ) {
                    WaveformCanvas(
                        samples = frame?.waveformPreview ?: FloatArray(0),
                        hasSignal = uiState.hasSignal,
                        accent = SonicPalette.OrganicGreen
                    )
                }
            }
        }

        // 13-Band MFCC Vector Profile
        item {
            CollapsibleInstrumentPanel(
                title = "MFCC Feature Vector",
                subtitle = "13 Coeffs · 26 Mel",
                accent = SonicPalette.AmberLuminous,
                initiallyExpanded = true,
                testTag = "toggle_mfcc_panel",
                modifier = Modifier.padding(horizontal = 14.dp)
            ) {
                RecessedDisplay(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(128.dp)
                ) {
                    MfccBarsCanvas(
                        mfcc = frame?.mfcc ?: FloatArray(0),
                        hasSignal = uiState.hasSignal
                    )
                    if (!uiState.hasSignal) {
                        EmptyInstrumentOverlay(
                            title = "NO MFCC VECTOR",
                            subtitle = "Cepstral bars populate from active FFT frames."
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    label: String,
    accent: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            icon()
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = SonicTextStyles.MicroTag.copy(color = accent),
            maxLines = 1
        )
    }
}

fun formatHz(value: Float): String {
    if (!value.isFinite() || value <= 0f) return "0"
    return if (value >= 1000f) {
        String.format(Locale.US, "%.2fk", value / 1000f)
    } else {
        String.format(Locale.US, "%.0f", value)
    }
}
