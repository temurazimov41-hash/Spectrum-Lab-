package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.audio.AnalysisState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SonicPalette
import com.example.ui.theme.SonicTextStyles

/**
 * Hybrid Organic / Skeuomorphic / Neumorphic / Sci-Fi instrument panel.
 * Features directional graphite lighting, subtle upper specular rim, soft elevation,
 * and optional luminous accent rim.
 */
@Composable
fun InstrumentPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    accentColor: Color? = null,
    padding: Dp = 14.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = if (accentColor != null) {
        Brush.verticalGradient(
            listOf(accentColor.copy(alpha = 0.55f), SonicPalette.GraphiteRimLight.copy(alpha = 0.25f))
        )
    } else {
        Brush.verticalGradient(
            listOf(SonicPalette.GraphiteRimLight.copy(alpha = 0.42f), SonicPalette.GraphiteRimDark.copy(alpha = 0.65f))
        )
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = 10.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.65f),
                spotColor = (accentColor ?: Color.Black).copy(alpha = 0.22f)
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        SonicPalette.GraphiteBezel.copy(alpha = 0.72f),
                        SonicPalette.GraphiteCard,
                        SonicPalette.GraphiteElevated
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(600f, 900f)
                )
            )
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .padding(padding),
        content = content
    )
}

/**
 * Recessed neumorphic glass display viewport for scientific plots, spectra, and waveforms.
 */
@Composable
fun RecessedDisplay(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        SonicPalette.ObsidianVoid,
                        SonicPalette.GraphiteRecessed,
                        Color(0xFF111519)
                    )
                )
            )
            .drawBehind {
                // Inner top/left sunken shadow & bottom subtle rim light
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.75f),
                        0.12f to Color.Transparent,
                        0.92f to Color.Transparent,
                        1f to SonicPalette.GraphiteRimLight.copy(alpha = 0.16f)
                    ),
                    cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
                )
                drawRoundRect(
                    color = SonicPalette.GraphiteRimDark.copy(alpha = 0.8f),
                    cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
                    style = Stroke(width = 1.2.dp.toPx())
                )
            },
        content = content
    )
}

@Composable
fun StatusLedBeacon(
    state: AnalysisState,
    modifier: Modifier = Modifier
) {
    val color = when (state) {
        AnalysisState.RECORDING -> SonicPalette.OrganicGreen
        AnalysisState.PAUSED -> SonicPalette.AmberLuminous
        AnalysisState.IMPORTING -> SonicPalette.MutedCyan
        AnalysisState.LOADED_FILE -> SonicPalette.AmberLuminous
        AnalysisState.IDLE -> SonicPalette.DimGrey
    }

    val isActive = state == AnalysisState.RECORDING || state == AnalysisState.IMPORTING
    val transition = rememberInfiniteTransition(label = "led_pulse")
    val pulse by transition.animateFloat(
        initialValue = if (isActive) 0.45f else 0.9f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "led_alpha"
    )

    Canvas(modifier = modifier.size(12.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        if (state != AnalysisState.IDLE) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = 0.65f * pulse), Color.Transparent),
                    center = c,
                    radius = size.minDimension * 0.95f
                ),
                center = c,
                radius = size.minDimension * 0.95f
            )
        }
        drawCircle(
            color = color.copy(alpha = if (isActive) pulse else 0.95f),
            center = c,
            radius = size.minDimension * 0.34f
        )
        drawCircle(
            color = SonicPalette.WarmWhite.copy(alpha = if (state == AnalysisState.IDLE) 0.15f else 0.65f),
            center = Offset(c.x - 1f, c.y - 1f),
            radius = size.minDimension * 0.12f
        )
    }
}

@Composable
fun MetricReadoutCell(
    label: String,
    value: String,
    unit: String,
    accent: Color = SonicPalette.AmberLuminous,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(SonicPalette.GraphiteRecessed.copy(alpha = 0.85f))
            .border(1.dp, SonicPalette.HairlineBorder.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = label.uppercase(),
                style = SonicTextStyles.MicroTag,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = SonicTextStyles.NumericMetric,
                color = SonicPalette.WarmWhite,
                maxLines = 1
            )
            if (unit.isNotEmpty()) {
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall.copy(color = accent),
                    modifier = Modifier.padding(bottom = 2.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun SectionHeaderTag(
    title: String,
    subtitle: String? = null,
    accent: Color = SonicPalette.AmberLuminous,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent)
            )
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.titleSmall.copy(color = SonicPalette.WarmWhite)
            )
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = SonicPalette.SoftGrey
            )
        }
    }
}

@Composable
fun <T> TactileSegmentedControl(
    options: List<T>,
    selected: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier,
    accentColor: Color = SonicPalette.AmberLuminous
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SonicPalette.ObsidianVoid)
            .border(1.dp, SonicPalette.HairlineBorder, RoundedCornerShape(14.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val bg by animateColorAsState(
                targetValue = if (isSelected) SonicPalette.GraphiteBezel else Color.Transparent,
                animationSpec = tween(180),
                label = "seg_bg"
            )
            val txtColor by animateColorAsState(
                targetValue = if (isSelected) accentColor else SonicPalette.SoftGrey,
                animationSpec = tween(180),
                label = "seg_txt"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(bg)
                    .then(
                        if (isSelected) Modifier.border(
                            1.dp,
                            accentColor.copy(alpha = 0.45f),
                            RoundedCornerShape(11.dp)
                        ) else Modifier
                    )
                    .clickable { onSelect(option) }
                    .testTag("${testTagPrefix}_${labelProvider(option).lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelProvider(option),
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = MaterialTheme.typography.labelMedium.fontSize,
                    color = txtColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun PrecisionSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    accent: Color = SonicPalette.AmberLuminous,
    testTag: String = "",
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label.uppercase(),
                style = SonicTextStyles.MicroTag,
                color = SonicPalette.SoftGrey
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(color = accent)
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
            colors = SliderDefaults.colors(
                thumbColor = SonicPalette.WarmWhite,
                activeTrackColor = accent,
                inactiveTrackColor = SonicPalette.GraphiteBezel
            )
        )
    }
}

@Composable
fun LabTopHeader(
    moduleTitle: String,
    statusLabel: String,
    analysisState: AnalysisState,
    sourceBadge: String,
    trailingAction: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusLedBeacon(state = analysisState)
                Text(
                    text = "SONIC MANIFOLD",
                    style = SonicTextStyles.MicroTag.copy(color = SonicPalette.AmberLuminous)
                )
                Text(
                    text = "· $sourceBadge",
                    style = SonicTextStyles.MicroTag.copy(color = SonicPalette.SoftGrey),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = moduleTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            when (analysisState) {
                                AnalysisState.RECORDING -> SonicPalette.OrganicGreenTint
                                AnalysisState.PAUSED -> SonicPalette.AmberTint
                                AnalysisState.IMPORTING -> SonicPalette.MutedCyanTint
                                AnalysisState.LOADED_FILE -> SonicPalette.AmberTint
                                AnalysisState.IDLE -> SonicPalette.GraphiteBezel
                            }
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = statusLabel,
                        style = SonicTextStyles.MicroTag.copy(
                            color = when (analysisState) {
                                AnalysisState.RECORDING -> SonicPalette.OrganicGreen
                                AnalysisState.PAUSED -> SonicPalette.AmberLuminous
                                AnalysisState.IMPORTING -> SonicPalette.MutedCyan
                                AnalysisState.LOADED_FILE -> SonicPalette.AmberBright
                                AnalysisState.IDLE -> SonicPalette.SoftGrey
                            }
                        )
                    )
                }
            }
        }
        if (trailingAction != null) {
            Box(modifier = Modifier.padding(start = 8.dp)) {
                trailingAction()
            }
        }
    }
}

@Composable
fun EmptyInstrumentOverlay(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(color = SonicPalette.AmberLuminous)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(color = SonicPalette.SoftGrey),
                maxLines = 2
            )
        }
    }
}

/**
 * Spring-animated collapsible scientific rack module matching the hybrid Organic/Skeuomorphic/Sci-Fi language.
 * Header keeps a full 48dp accessible hit area with rotating chevron and active accent glow.
 */
@Composable
fun CollapsibleInstrumentPanel(
    title: String,
    subtitle: String? = null,
    accent: Color = SonicPalette.AmberLuminous,
    initiallyExpanded: Boolean = true,
    borderAccent: Color? = null,
    testTag: String = "panel_toggle",
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "panel_chevron_rot"
    )
    val dotAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0.45f,
        animationSpec = tween(220),
        label = "panel_dot_alpha"
    )

    InstrumentPanel(
        modifier = modifier,
        accentColor = if (expanded) borderAccent else null,
        padding = 0.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag(testTag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent.copy(alpha = dotAlpha))
                    )
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = if (expanded) SonicPalette.WarmWhite else SonicPalette.SoftGrey
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = SonicPalette.SoftGrey,
                            maxLines = 1
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(SonicPalette.ObsidianVoid.copy(alpha = 0.72f))
                            .border(1.dp, accent.copy(alpha = if (expanded) 0.45f else 0.22f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                            tint = if (expanded) accent else SonicPalette.SoftGrey,
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(chevronRotation)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(
                    animationSpec = spring(
                        dampingRatio = 0.80f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(tween(220)),
                exit = shrinkVertically(
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMedium
                    )
                ) + fadeOut(tween(150))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    content()
                }
            }
        }
    }
}

