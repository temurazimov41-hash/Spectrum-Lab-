package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SonicPalette

enum class LabTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    SPECTRUM("SPECTRUM", Icons.Rounded.GraphicEq, Icons.Outlined.GraphicEq, "nav_spectrum"),
    MANIFOLD("MANIFOLD", Icons.Rounded.Hub, Icons.Outlined.Hub, "nav_manifold"),
    LIVE("LIVE LAB", Icons.Rounded.Mic, Icons.Outlined.Mic, "nav_live"),
    ARCHIVE("ARCHIVE", Icons.Rounded.Inventory2, Icons.Outlined.Inventory2, "nav_archive")
}

/**
 * Custom collapsible floating organic-neumorphic instrument bottom dock.
 * Smoothly morphs between the full 4-tab console and a compact luminous drawer capsule.
 * Supports both tap toggle and vertical swipe gestures.
 */
@Composable
fun LabBottomBar(
    currentTab: LabTab,
    isRecording: Boolean,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSetExpanded: (Boolean) -> Unit,
    onSelect: (LabTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeAccent = if (isRecording && currentTab == LabTab.LIVE) {
        SonicPalette.OrganicGreen
    } else if (isRecording) {
        SonicPalette.OrganicGreen
    } else {
        SonicPalette.AmberLuminous
    }

    val pulseTransition = rememberInfiniteTransition(label = "dock_glow")
    val handleGlow by pulseTransition.animateFloat(
        initialValue = if (isRecording) 0.35f else 0.22f,
        targetValue = if (isRecording) 0.95f else 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dock_handle_glow"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedContent(
            targetState = isExpanded,
            transitionSpec = {
                if (targetState) {
                    (slideInVertically(
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) { it / 2 } + fadeIn(tween(220)) + scaleIn(
                        initialScale = 0.90f,
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
                    )) togetherWith (fadeOut(tween(130)) + scaleOut(targetScale = 0.92f))
                } else {
                    (slideInVertically(
                        animationSpec = spring(
                            dampingRatio = 0.76f,
                            stiffness = Spring.StiffnessMedium
                        )
                    ) { it / 3 } + fadeIn(tween(220)) + scaleIn(
                        initialScale = 0.88f,
                        animationSpec = spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMedium)
                    )) togetherWith (slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(150)))
                }
            },
            contentAlignment = Alignment.BottomCenter,
            label = "lab_dock_morph"
        ) { expanded ->
            if (expanded) {
                ExpandedLabDock(
                    currentTab = currentTab,
                    isRecording = isRecording,
                    activeAccent = activeAccent,
                    handleGlow = handleGlow,
                    onCollapse = { onSetExpanded(false) },
                    onToggle = onToggleExpanded,
                    onSelect = onSelect
                )
            } else {
                CollapsedDockHandle(
                    currentTab = currentTab,
                    isRecording = isRecording,
                    activeAccent = activeAccent,
                    handleGlow = handleGlow,
                    onExpand = { onSetExpanded(true) }
                )
            }
        }
    }
}

@Composable
private fun ExpandedLabDock(
    currentTab: LabTab,
    isRecording: Boolean,
    activeAccent: Color,
    handleGlow: Float,
    onCollapse: () -> Unit,
    onToggle: () -> Unit,
    onSelect: (LabTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(18.dp, RoundedCornerShape(26.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        SonicPalette.GraphiteBezel.copy(alpha = 0.95f),
                        SonicPalette.GraphiteCard.copy(alpha = 0.97f),
                        SonicPalette.ObsidianVoid.copy(alpha = 0.99f)
                    )
                )
            )
            .border(
                1.dp,
                Brush.verticalGradient(
                    listOf(
                        activeAccent.copy(alpha = 0.35f * handleGlow + 0.16f),
                        SonicPalette.GraphiteRimLight.copy(alpha = 0.28f),
                        SonicPalette.HairlineBorder.copy(alpha = 0.32f)
                    )
                ),
                RoundedCornerShape(26.dp)
            )
            .pointerInput(Unit) {
                var dragSum = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragSum = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        dragSum += dragAmount
                        if (dragSum > 28f) {
                            onCollapse()
                            dragSum = 0f
                        }
                    }
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Tactile recessed hide-tab grabber bar (accessible hit area)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clickable { onToggle() }
                .testTag("nav_collapse_button"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    activeAccent.copy(alpha = 0.45f + 0.35f * handleGlow),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Hide navigation tabs",
                    tint = SonicPalette.SoftGrey.copy(alpha = 0.78f),
                    modifier = Modifier.size(15.dp)
                )
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    activeAccent.copy(alpha = 0.45f + 0.35f * handleGlow),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }
        }

        // Tabs row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LabTab.entries.forEach { tab ->
                val selected = tab == currentTab
                val accent = if (tab == LabTab.LIVE && isRecording) {
                    SonicPalette.OrganicGreen
                } else {
                    SonicPalette.AmberLuminous
                }
                val bg by animateColorAsState(
                    if (selected) accent.copy(alpha = 0.16f) else Color.Transparent,
                    tween(220),
                    label = "tab_bg"
                )
                val fg by animateColorAsState(
                    if (selected) accent else SonicPalette.SoftGrey,
                    tween(220),
                    label = "tab_fg"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.12f else 0.96f,
                    animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                    label = "tab_scale"
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(bg)
                        .then(
                            if (selected) Modifier.border(
                                1.dp,
                                Brush.verticalGradient(
                                    listOf(accent.copy(alpha = 0.55f), accent.copy(alpha = 0.18f))
                                ),
                                RoundedCornerShape(18.dp)
                            ) else Modifier
                        )
                        .clickable { onSelect(tab) }
                        .testTag(tab.testTag),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = fg,
                            modifier = Modifier
                                .size(21.dp)
                                .scale(iconScale)
                        )
                        if (tab == LabTab.LIVE && isRecording) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(SonicPalette.OrganicGreen)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        letterSpacing = 0.6.sp,
                        color = fg,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    // Luminous micro-indicator dot below active tab
                    Box(
                        modifier = Modifier
                            .width(if (selected) 16.dp else 0.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (selected) accent else Color.Transparent)
                    )
                }
            }
        }
    }
}

@Composable
private fun CollapsedDockHandle(
    currentTab: LabTab,
    isRecording: Boolean,
    activeAccent: Color,
    handleGlow: Float,
    onExpand: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(48.dp)
            .shadow(14.dp, RoundedCornerShape(24.dp), ambientColor = Color.Black, spotColor = activeAccent)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        SonicPalette.ObsidianVoid.copy(alpha = 0.94f),
                        SonicPalette.GraphiteBezel.copy(alpha = 0.96f),
                        SonicPalette.ObsidianVoid.copy(alpha = 0.94f)
                    )
                )
            )
            .border(
                1.dp,
                Brush.horizontalGradient(
                    listOf(
                        SonicPalette.HairlineBorder.copy(alpha = 0.3f),
                        activeAccent.copy(alpha = 0.45f + 0.4f * handleGlow),
                        SonicPalette.HairlineBorder.copy(alpha = 0.3f)
                    )
                ),
                RoundedCornerShape(24.dp)
            )
            .pointerInput(Unit) {
                var dragSum = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragSum = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        dragSum += dragAmount
                        if (dragSum < -18f) {
                            onExpand()
                            dragSum = 0f
                        }
                    }
                )
            }
            .clickable { onExpand() }
            .padding(horizontal = 18.dp)
            .testTag("nav_expand_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(activeAccent.copy(alpha = if (isRecording) handleGlow else 0.92f))
        )
        Icon(
            imageVector = currentTab.selectedIcon,
            contentDescription = currentTab.label,
            tint = activeAccent,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = currentTab.label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.0.sp,
            color = SonicPalette.WarmWhite,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(14.dp)
                .background(SonicPalette.HairlineBorder.copy(alpha = 0.7f))
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowUp,
            contentDescription = "Expand navigation tabs",
            tint = activeAccent,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Animated collapsible side navigation rail for Landscape / Expanded screens.
 * Smoothly shrinks between 86dp full rail and a compact 48dp scientific pill strip.
 */
@Composable
fun LabNavigationRail(
    currentTab: LabTab,
    isRecording: Boolean,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSelect: (LabTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val railWidth by animateDpAsState(
        targetValue = if (isExpanded) 86.dp else 56.dp,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
        label = "rail_width"
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (isExpanded) 1f else 0f,
        animationSpec = tween(180),
        label = "rail_label_alpha"
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(railWidth)
            .background(
                Brush.horizontalGradient(
                    listOf(SonicPalette.ObsidianVoid, SonicPalette.GraphiteElevated)
                )
            )
            .border(1.dp, SonicPalette.HairlineBorder.copy(alpha = 0.5f))
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Collapse / Expand Handle (48dp touch target)
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(SonicPalette.GraphiteBezel.copy(alpha = 0.7f))
                .border(1.dp, SonicPalette.AmberLuminous.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .clickable { onToggleExpanded() }
                .testTag("rail_toggle_expand"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isExpanded) {
                    Icons.AutoMirrored.Rounded.KeyboardArrowLeft
                } else {
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight
                },
                contentDescription = if (isExpanded) "Collapse navigation rail" else "Expand navigation rail",
                tint = SonicPalette.AmberLuminous,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            LabTab.entries.forEach { tab ->
                val selected = tab == currentTab
                val accent = if (tab == LabTab.LIVE && isRecording) {
                    SonicPalette.OrganicGreen
                } else {
                    SonicPalette.AmberLuminous
                }
                val bg by animateColorAsState(
                    if (selected) accent.copy(alpha = 0.16f) else Color.Transparent,
                    tween(200),
                    label = "rail_bg"
                )
                val fg by animateColorAsState(
                    if (selected) accent else SonicPalette.SoftGrey,
                    tween(200),
                    label = "rail_fg"
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isExpanded) 60.dp else 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .then(
                            if (selected) Modifier.border(
                                1.dp,
                                accent.copy(alpha = 0.42f),
                                RoundedCornerShape(14.dp)
                            ) else Modifier
                        )
                        .clickable { onSelect(tab) }
                        .testTag("${tab.testTag}_rail"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = fg,
                        modifier = Modifier.size(21.dp)
                    )
                    AnimatedVisibility(visible = isExpanded) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = tab.label,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 8.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                letterSpacing = 0.5.sp,
                                color = fg,
                                maxLines = 1,
                                modifier = Modifier.alpha(contentAlpha)
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}
