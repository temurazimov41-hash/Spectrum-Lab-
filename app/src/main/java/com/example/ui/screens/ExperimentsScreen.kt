package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ExperimentEntity
import com.example.math.SimilarityMetrics
import com.example.ui.components.InstrumentPanel
import com.example.ui.components.LabTopHeader
import com.example.ui.components.MetricReadoutCell
import com.example.ui.components.MfccBarsCanvas
import com.example.ui.components.RecessedDisplay
import com.example.ui.components.SectionHeaderTag
import com.example.ui.theme.SonicPalette
import com.example.ui.theme.SonicTextStyles
import com.example.viewmodel.SonicUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun ExperimentsScreen(
    uiState: SonicUiState,
    experiments: List<ExperimentEntity>,
    onLoadExperiment: (Long) -> Unit,
    onExportCsv: (Long) -> Unit,
    onImportJsonModel: () -> Unit,
    onDeleteExperiment: (Long) -> Unit,
    onToggleCompare: (Long) -> Unit,
    onClearComparison: () -> Unit,
    onSetAnomalyBaseline: (Long) -> Unit,
    onOpenSaveDialog: () -> Unit,
    contentBottomPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    var pendingDelete by remember { mutableStateOf<ExperimentEntity?>(null) }
    val dateFormat = remember { SimpleDateFormat("MMM d · HH:mm", Locale.US) }

    val comparedItems = remember(experiments, uiState.compareIds) {
        uiState.compareIds.mapNotNull { id -> experiments.find { it.id == id } }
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
                moduleTitle = "Experiments",
                statusLabel = "${experiments.size} SAVED",
                analysisState = uiState.analysisState,
                sourceBadge = "ROOM DB",
                trailingAction = {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = onImportJsonModel,
                            modifier = Modifier.testTag("archive_import_json_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileOpen,
                                contentDescription = "Import JSON acoustic model",
                                tint = SonicPalette.MutedCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenSaveDialog,
                            enabled = uiState.framesCollected > 0,
                            modifier = Modifier.testTag("archive_save_current_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = "Save current session",
                                tint = if (uiState.framesCollected > 0) SonicPalette.AmberLuminous else SonicPalette.DimGrey,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            )
        }

        // Atmospheric acoustic laboratory banner using generated artwork via Coil
        item {
            val previewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_lab_banner_1798445939707)
            } else null

            Box(
                modifier = Modifier
                    .padding(horizontal = 14.dp)
                    .fillMaxWidth()
                    .aspectRatio(2.3f)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, SonicPalette.HairlineBorder.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
            ) {
                AsyncImage(
                    model = R.drawable.img_lab_banner_1798445939707,
                    contentDescription = stringResource(R.string.cd_lab_banner),
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    SonicPalette.ObsidianVoid.copy(alpha = 0.88f),
                                    SonicPalette.ObsidianVoid.copy(alpha = 0.32f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(16.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Column {
                        Text(
                            text = "ACOUSTIC ARCHIVE",
                            style = SonicTextStyles.MicroTag.copy(color = SonicPalette.AmberLuminous)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Local Experiment Repository",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Reload 3D manifolds, compare MFCC vectors, or export raw CSV.",
                            style = MaterialTheme.typography.bodySmall.copy(color = SonicPalette.SoftGrey)
                        )
                    }
                }
            }
        }

        // Side-by-side Feature Comparison Panel when 2 experiments are selected
        item {
            AnimatedVisibility(visible = comparedItems.size == 2) {
                if (comparedItems.size == 2) {
                    val a = comparedItems[0]
                    val b = comparedItems[1]
                    val dCentroid = b.meanCentroidHz - a.meanCentroidHz
                    val dSpread = b.meanSpreadHz - a.meanSpreadHz
                    val dFlux = b.meanFlux - a.meanFlux
                    val sim = remember(a.id, b.id) {
                        SimilarityMetrics.compare(
                            mfccA = a.parsedMeanMfcc(),
                            centroidA = a.meanCentroidHz,
                            mfccB = b.parsedMeanMfcc(),
                            centroidB = b.meanCentroidHz
                        )
                    }

                    InstrumentPanel(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        accentColor = SonicPalette.OrganicGreen
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SectionHeaderTag(
                                    title = "Feature Comparison",
                                    accent = SonicPalette.OrganicGreen,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onClearComparison) {
                                    Text("CLEAR", color = SonicPalette.SoftGrey, style = SonicTextStyles.MicroTag)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                LegendDotLabel(a.title, SonicPalette.AmberLuminous, Modifier.weight(1f))
                                LegendDotLabel(b.title, SonicPalette.OrganicGreen, Modifier.weight(1f))
                            }
                            RecessedDisplay(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(116.dp)
                            ) {
                                MfccBarsCanvas(
                                    mfcc = a.parsedMeanMfcc(),
                                    compareMfcc = b.parsedMeanMfcc(),
                                    hasSignal = true
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricReadoutCell(
                                    label = "Cosine Sim",
                                    value = String.format(Locale.US, "%.1f", sim.cosineSimilarityPercent),
                                    unit = "%",
                                    accent = SonicPalette.OrganicGreen,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricReadoutCell(
                                    label = "MFCC Dist",
                                    value = String.format(Locale.US, "%.2f", sim.euclideanMfccDistance),
                                    unit = "L2",
                                    accent = SonicPalette.AmberLuminous,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricReadoutCell(
                                    label = "Freq Ratio",
                                    value = String.format(Locale.US, "%.2fx", sim.spectralRatio),
                                    unit = "B/A",
                                    accent = SonicPalette.MutedCyan,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetricReadoutCell(
                                    label = "Δ Centroid",
                                    value = signedHz(dCentroid),
                                    unit = "Hz",
                                    accent = SonicPalette.AmberLuminous,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricReadoutCell(
                                    label = "Δ Spread",
                                    value = signedHz(dSpread),
                                    unit = "Hz",
                                    accent = SonicPalette.OrganicGreen,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricReadoutCell(
                                    label = "Δ Flux",
                                    value = String.format(Locale.US, "%+.3f", dFlux),
                                    unit = "L2",
                                    accent = SonicPalette.MutedCyan,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (experiments.isEmpty()) {
            item {
                InstrumentPanel(modifier = Modifier.padding(horizontal = 14.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "NO SAVED EXPERIMENTS",
                            style = MaterialTheme.typography.titleSmall.copy(color = SonicPalette.AmberLuminous)
                        )
                        Text(
                            text = "Capture live microphone audio or import a WAV/MP3 recording, then tap Save Session to archive its spectra, MFCCs, and 3D PCA manifold.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                }
            }
        } else {
            items(experiments, key = { it.id }) { exp ->
                val isSelectedForCompare = uiState.compareIds.contains(exp.id)
                val isBaseline = uiState.anomalyBaseline?.sourceExperimentId == exp.id
                ExperimentCard(
                    experiment = exp,
                    formattedDate = dateFormat.format(Date(exp.createdAt)),
                    isCompareSelected = isSelectedForCompare,
                    isBaselineActive = isBaseline,
                    onLoad = { onLoadExperiment(exp.id) },
                    onCompare = { onToggleCompare(exp.id) },
                    onSetBaseline = { onSetAnomalyBaseline(exp.id) },
                    onExportCsv = { onExportCsv(exp.id) },
                    onDelete = { pendingDelete = exp },
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
            }
        }
    }

    pendingDelete?.let { exp ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = SonicPalette.GraphiteCard,
            titleContentColor = SonicPalette.WarmWhite,
            textContentColor = SonicPalette.SoftGrey,
            title = { Text("Delete Experiment?") },
            text = { Text("Remove \"${exp.title}\" and all ${exp.frameCount} stored spectral frames permanently from the device?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteExperiment(exp.id)
                        pendingDelete = null
                    }
                ) {
                    Text("DELETE", color = SonicPalette.SignalRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("CANCEL", color = SonicPalette.SoftGrey)
                }
            }
        )
    }
}

@Composable
private fun ExperimentCard(
    experiment: ExperimentEntity,
    formattedDate: String,
    isCompareSelected: Boolean,
    isBaselineActive: Boolean,
    onLoad: () -> Unit,
    onCompare: () -> Unit,
    onSetBaseline: () -> Unit,
    onExportCsv: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    InstrumentPanel(
        modifier = modifier.fillMaxWidth(),
        accentColor = when {
            isBaselineActive -> SonicPalette.WarmOrange
            isCompareSelected -> SonicPalette.OrganicGreen
            else -> null
        },
        padding = 13.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(SonicPalette.AmberTint)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = experiment.sourceType,
                                style = SonicTextStyles.MicroTag.copy(color = SonicPalette.AmberLuminous)
                            )
                        }
                        Text(
                            text = formattedDate,
                            style = SonicTextStyles.MicroTag.copy(color = SonicPalette.DimGrey)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = experiment.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (experiment.notes.isNotBlank()) {
                        Text(
                            text = experiment.notes,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_exp_${experiment.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete experiment",
                        tint = SonicPalette.DimGrey,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetricReadoutCell(
                    label = "Centroid",
                    value = formatHz(experiment.meanCentroidHz),
                    unit = "Hz",
                    accent = SonicPalette.AmberLuminous,
                    modifier = Modifier.weight(1f)
                )
                MetricReadoutCell(
                    label = "Spread",
                    value = formatHz(experiment.meanSpreadHz),
                    unit = "Hz",
                    accent = SonicPalette.OrganicGreen,
                    modifier = Modifier.weight(1f)
                )
                MetricReadoutCell(
                    label = "Frames",
                    value = "${experiment.frameCount}",
                    unit = "${experiment.fftSize}pt",
                    accent = SonicPalette.MutedCyan,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CardActionChip(
                    label = "LOAD",
                    icon = Icons.Rounded.OpenInNew,
                    accent = SonicPalette.AmberLuminous,
                    active = false,
                    onClick = onLoad,
                    testTag = "load_exp_${experiment.id}",
                    modifier = Modifier.weight(1f)
                )
                CardActionChip(
                    label = if (isCompareSelected) "CMP ✓" else "CMP",
                    icon = Icons.Rounded.CompareArrows,
                    accent = SonicPalette.OrganicGreen,
                    active = isCompareSelected,
                    onClick = onCompare,
                    testTag = "compare_exp_${experiment.id}",
                    modifier = Modifier.weight(0.95f)
                )
                CardActionChip(
                    label = if (isBaselineActive) "ARMED" else "BASE",
                    icon = Icons.Rounded.Radar,
                    accent = SonicPalette.WarmOrange,
                    active = isBaselineActive,
                    onClick = onSetBaseline,
                    testTag = "baseline_exp_${experiment.id}",
                    modifier = Modifier.weight(1f)
                )
                CardActionChip(
                    label = "EXP",
                    icon = Icons.Rounded.Download,
                    accent = SonicPalette.MutedCyan,
                    active = false,
                    onClick = onExportCsv,
                    testTag = "export_exp_${experiment.id}",
                    modifier = Modifier.weight(0.9f)
                )
            }
        }
    }
}

@Composable
private fun CardActionChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) accent.copy(alpha = 0.24f) else SonicPalette.GraphiteRecessed)
            .border(
                1.dp,
                if (active) accent else accent.copy(alpha = 0.35f),
                RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 8.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = accent, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = label, style = SonicTextStyles.MicroTag.copy(color = accent), maxLines = 1)
    }
}

@Composable
private fun LegendDotLabel(label: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = SonicPalette.WarmWhite),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun signedHz(delta: Float): String {
    val sign = if (delta >= 0f) "+" else "-"
    val a = abs(delta)
    return if (a >= 1000f) {
        String.format(Locale.US, "%s%.2fk", sign, a / 1000f)
    } else {
        String.format(Locale.US, "%s%.0f", sign, a)
    }
}
