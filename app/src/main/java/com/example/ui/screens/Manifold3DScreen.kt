package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.AnalysisState
import com.example.gl.ManifoldGlView
import com.example.math.ManifoldClusterer
import com.example.math.ManifoldColorMode
import com.example.ui.components.EmptyInstrumentOverlay
import com.example.ui.components.InstrumentPanel
import com.example.ui.components.LabTopHeader
import com.example.ui.components.MetricReadoutCell
import com.example.ui.components.PrecisionSliderRow
import com.example.ui.components.TactileSegmentedControl
import com.example.ui.theme.SonicPalette
import com.example.ui.theme.SonicTextStyles
import com.example.viewmodel.SonicUiState
import java.util.Locale

@Composable
fun Manifold3DScreen(
    uiState: SonicUiState,
    onNodeSizeChange: (Float) -> Unit,
    onEdgeIntensityChange: (Float) -> Unit,
    onToggleAutoOrbit: () -> Unit,
    onToggleTrajectory: () -> Unit,
    onToggleTrajectoryPlayback: () -> Unit,
    onScrubTrajectory: (Int) -> Unit,
    onResetCamera: () -> Unit,
    onSelectNode: (Int) -> Unit,
    onColorModeChange: (ManifoldColorMode) -> Unit,
    onClusterCountChange: (Int) -> Unit,
    onOpenSaveDialog: () -> Unit,
    onOpenExportDialog: () -> Unit,
    contentBottomPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    var showControls by remember { mutableStateOf(false) }
    val manifold = uiState.manifold
    val selectedNode = manifold.nodes.getOrNull(uiState.selectedNodeIndex)

    Box(modifier = modifier.fillMaxSize()) {
        // Full-bleed OpenGL ES 2.0 interactive 3D manifold viewport
        ManifoldGlView(
            snapshot = manifold,
            nodeSizeScale = uiState.nodeSizeScale,
            edgeIntensity = uiState.edgeIntensity,
            selectedNodeIndex = uiState.selectedNodeIndex,
            autoOrbit = uiState.autoOrbit,
            showTrajectory = uiState.showTrajectory,
            playbackCursorIndex = uiState.playbackCursorIndex,
            colorMode = uiState.manifoldColorMode,
            resetTrigger = uiState.cameraResetCounter,
            onNodeSelected = onSelectNode,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle vignette edge frame blending OpenGL canvas seamlessly into graphite chrome
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            SonicPalette.GraphiteBase.copy(alpha = 0.92f),
                            SonicPalette.GraphiteBase.copy(alpha = 0.48f),
                            Color.Transparent
                        )
                    )
                )
        )

        if (manifold.nodes.isEmpty()) {
            EmptyInstrumentOverlay(
                title = "MANIFOLD AWAITING VECTORS",
                subtitle = "Record live microphone audio or import WAV/MP3 to project real 16D MFCC features via PCA into 3D space."
            )
        }

        // Top HUD Overlay
        Column(modifier = Modifier.fillMaxWidth()) {
            LabTopHeader(
                moduleTitle = "Manifold 3D",
                statusLabel = "${manifold.nodes.size} NODES",
                analysisState = uiState.analysisState,
                sourceBadge = "PCA-3D",
                trailingAction = {
                    Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                        IconButton(
                            onClick = onToggleTrajectory,
                            modifier = Modifier.testTag("manifold_trajectory_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timeline,
                                contentDescription = "Toggle time trajectory path",
                                tint = if (uiState.showTrajectory) SonicPalette.AmberLuminous else SonicPalette.SoftGrey,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        IconButton(
                            onClick = onToggleAutoOrbit,
                            modifier = Modifier.testTag("manifold_orbit_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = "Toggle auto orbit",
                                tint = if (uiState.autoOrbit) SonicPalette.OrganicGreen else SonicPalette.SoftGrey,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        IconButton(
                            onClick = onResetCamera,
                            modifier = Modifier.testTag("manifold_reset_cam_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reset camera",
                                tint = SonicPalette.SoftGrey,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        IconButton(
                            onClick = { showControls = !showControls },
                            modifier = Modifier.testTag("manifold_controls_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Toggle manifold settings",
                                tint = if (showControls) SonicPalette.AmberLuminous else SonicPalette.SoftGrey,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                }
            )

            // PCA Explained Variance & Frequency Color Ramp HUD
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(SonicPalette.ObsidianVoid.copy(alpha = 0.78f))
                        .border(1.dp, SonicPalette.HairlineBorder.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VarianceChip("PC1", manifold.explainedVar1, SonicPalette.AmberLuminous)
                    VarianceChip("PC2", manifold.explainedVar2, SonicPalette.OrganicGreen)
                    VarianceChip("PC3", manifold.explainedVar3, SonicPalette.MutedCyan)
                }

                // Frequency ramp OR k-Means++ cluster legend
                if (uiState.manifoldColorMode == ManifoldColorMode.CLUSTER && manifold.clustering != null) {
                    val cl = manifold.clustering
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(SonicPalette.ObsidianVoid.copy(alpha = 0.80f))
                            .border(1.dp, SonicPalette.HairlineBorder.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        cl.summaries.take(5).forEach { s ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color(s.r, s.g, s.b))
                                )
                                Text(
                                    text = "${s.count}",
                                    style = SonicTextStyles.MicroTag.copy(color = SonicPalette.WarmWhite)
                                )
                            }
                        }
                        Text(
                            text = "S=${String.format(Locale.US, "%.2f", cl.silhouetteScore)}",
                            style = SonicTextStyles.MicroTag.copy(color = SonicPalette.OrganicGreen)
                        )
                    }
                } else {
                    Column(horizontalAlignment = Alignment.End) {
                        Box(
                            modifier = Modifier
                                .width(96.dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            SonicPalette.WarmOrange,
                                            SonicPalette.AmberLuminous,
                                            SonicPalette.OrganicGreen,
                                            SonicPalette.MutedCyan,
                                            SonicPalette.WarmWhite
                                        )
                                    )
                                )
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "60Hz  →  10kHz",
                            style = SonicTextStyles.MicroTag.copy(color = SonicPalette.SoftGrey)
                        )
                    }
                }
            }
        }

        // Bottom Interactive HUD (Selected Node Inspector + Collapsible Controls)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = 14.dp,
                    end = 14.dp,
                    bottom = contentBottomPadding.calculateBottomPadding() + 12.dp
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Selected Node Scientific Inspector
            AnimatedVisibility(
                visible = selectedNode != null,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                selectedNode?.let { node ->
                    val nodeColor = if (uiState.manifoldColorMode == ManifoldColorMode.CLUSTER) {
                        val (cr, cg, cb) = ManifoldClusterer.CLUSTER_PALETTE[
                            node.clusterId.coerceIn(0, ManifoldClusterer.CLUSTER_PALETTE.lastIndex)
                        ]
                        Color(cr, cg, cb)
                    } else {
                        Color(node.r, node.g, node.b)
                    }
                    InstrumentPanel(
                        cornerRadius = 20.dp,
                        accentColor = nodeColor,
                        padding = 12.dp
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(nodeColor)
                                    )
                                    Text(
                                        text = "EVENT #${node.frameIndex}",
                                        style = MaterialTheme.typography.titleSmall.copy(color = SonicPalette.WarmWhite)
                                    )
                                    Text(
                                        text = "C${node.clusterId + 1} · ${String.format(Locale.US, "%.2fs", node.timestampMs / 1000f)}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                IconButton(
                                    onClick = { onSelectNode(-1) },
                                    modifier = Modifier.testTag("close_node_inspector")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear selected node",
                                        tint = SonicPalette.SoftGrey,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MetricReadoutCell(
                                    label = "Centroid",
                                    value = formatHz(node.centroidHz),
                                    unit = "Hz",
                                    accent = SonicPalette.AmberLuminous,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricReadoutCell(
                                    label = "Spread",
                                    value = formatHz(node.spreadHz),
                                    unit = "Hz",
                                    accent = SonicPalette.OrganicGreen,
                                    modifier = Modifier.weight(1f)
                                )
                                MetricReadoutCell(
                                    label = "RMS",
                                    value = String.format(Locale.US, "%.1f", node.rmsDb),
                                    unit = "dB",
                                    accent = SonicPalette.MutedCyan,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Text(
                                text = "PCA (${fmtCoord(node.x)}, ${fmtCoord(node.y)}, ${fmtCoord(node.z)})  ·  " +
                                    "Flux ${String.format(Locale.US, "%.3f", node.flux)}  ·  Peak ${formatHz(node.dominantFreqHz)}Hz",
                                style = MaterialTheme.typography.labelSmall.copy(color = SonicPalette.SoftGrey),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "MFCC[1..6]: " + node.mfcc.take(6).joinToString("  ") {
                                    String.format(Locale.US, "%.1f", it)
                                },
                                style = MaterialTheme.typography.labelSmall.copy(color = SonicPalette.AmberBright),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Collapsible Display Controls Drawer
            AnimatedVisibility(
                visible = showControls,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                InstrumentPanel(
                    cornerRadius = 20.dp,
                    accentColor = SonicPalette.AmberLuminous,
                    padding = 12.dp
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PrecisionSliderRow(
                            label = "Node Size",
                            valueText = String.format(Locale.US, "%.2fx", uiState.nodeSizeScale),
                            value = uiState.nodeSizeScale,
                            valueRange = 0.45f..2.1f,
                            onValueChange = onNodeSizeChange,
                            accent = SonicPalette.AmberLuminous,
                            testTag = "manifold_node_size_slider"
                        )
                        PrecisionSliderRow(
                            label = "Connection Intensity",
                            valueText = "${(uiState.edgeIntensity * 100).toInt()}%",
                            value = uiState.edgeIntensity,
                            valueRange = 0f..1f,
                            onValueChange = onEdgeIntensityChange,
                            accent = SonicPalette.OrganicGreen,
                            testTag = "manifold_edge_intensity_slider"
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                TactileSegmentedControl(
                                    options = ManifoldColorMode.entries,
                                    selected = uiState.manifoldColorMode,
                                    labelProvider = { it.label },
                                    onSelect = onColorModeChange,
                                    testTagPrefix = "manifold_colormode",
                                    accentColor = SonicPalette.MutedCyan
                                )
                            }
                            if (uiState.manifoldColorMode == ManifoldColorMode.CLUSTER) {
                                Box(modifier = Modifier.weight(1.1f)) {
                                    TactileSegmentedControl(
                                        options = listOf(2, 3, 4, 5),
                                        selected = uiState.clusterCount,
                                        labelProvider = { "K$it" },
                                        onSelect = onClusterCountChange,
                                        testTagPrefix = "manifold_k",
                                        accentColor = SonicPalette.AmberLuminous
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Drag: Orbit · Pinch: Zoom · 2-Finger: Pan · Tap Node",
                                style = SonicTextStyles.MicroTag.copy(color = SonicPalette.DimGrey),
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (uiState.framesCollected > 0) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(SonicPalette.MutedCyanTint)
                                            .border(1.dp, SonicPalette.MutedCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                            .clickable { onOpenExportDialog() }
                                            .padding(horizontal = 10.dp, vertical = 12.dp)
                                            .testTag("manifold_export_model_button"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = "Export mathematical sound model",
                                            tint = SonicPalette.MutedCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "EXPORT",
                                            style = SonicTextStyles.MicroTag.copy(color = SonicPalette.MutedCyan)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(SonicPalette.OrganicGreenTint)
                                            .border(1.dp, SonicPalette.OrganicGreen.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                            .clickable { onOpenSaveDialog() }
                                            .padding(horizontal = 10.dp, vertical = 12.dp)
                                            .testTag("manifold_save_session_button"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.BookmarkAdd,
                                            contentDescription = "Save session",
                                            tint = SonicPalette.OrganicGreen,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "SAVE",
                                            style = SonicTextStyles.MicroTag.copy(color = SonicPalette.OrganicGreen)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Compact Trajectory Timeline Scrubber & Playback Bar
            if (manifold.nodes.size >= 2 && uiState.showTrajectory) {
                val maxIdx = manifold.nodes.lastIndex
                val activeIdx = if (uiState.playbackCursorIndex in 0..maxIdx) uiState.playbackCursorIndex else maxIdx
                val activeNode = manifold.nodes.getOrNull(activeIdx)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SonicPalette.ObsidianVoid.copy(alpha = 0.86f))
                        .border(1.dp, SonicPalette.HairlineBorder.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onToggleTrajectoryPlayback,
                        modifier = Modifier.testTag("manifold_playback_toggle")
                    ) {
                        Icon(
                            imageVector = if (uiState.isPlayingTrajectory) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (uiState.isPlayingTrajectory) "Pause trajectory playback" else "Play trajectory playback",
                            tint = SonicPalette.AmberLuminous,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Slider(
                        value = activeIdx.toFloat(),
                        onValueChange = { onScrubTrajectory(it.toInt()) },
                        valueRange = 0f..maxIdx.toFloat(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("manifold_trajectory_slider"),
                        colors = SliderDefaults.colors(
                            thumbColor = SonicPalette.AmberLuminous,
                            activeTrackColor = SonicPalette.OrganicGreen,
                            inactiveTrackColor = SonicPalette.GraphiteBezel
                        )
                    )
                    Text(
                        text = activeNode?.let { String.format(Locale.US, "%.1fs", it.timestampMs / 1000f) } ?: "0.0s",
                        style = SonicTextStyles.MicroTag.copy(color = SonicPalette.WarmWhite),
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
            }

            if (selectedNode == null && !showControls && manifold.nodes.isNotEmpty() && !(manifold.nodes.size >= 2 && uiState.showTrajectory)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SonicPalette.ObsidianVoid.copy(alpha = 0.68f))
                        .border(1.dp, SonicPalette.HairlineBorder.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "DRAG ORBIT · PINCH ZOOM · TAP NODE TO INSPECT",
                        style = SonicTextStyles.MicroTag.copy(color = SonicPalette.SoftGrey)
                    )
                }
            }
        }
    }
}

@Composable
private fun VarianceChip(label: String, ratio: Float, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            style = SonicTextStyles.MicroTag.copy(color = color)
        )
        Text(
            text = String.format(Locale.US, "%.0f%%", (ratio * 100f).coerceIn(0f, 100f)),
            style = SonicTextStyles.MicroTag.copy(color = SonicPalette.WarmWhite)
        )
    }
}

private fun fmtCoord(v: Float): String = String.format(Locale.US, "%+.2f", v)
