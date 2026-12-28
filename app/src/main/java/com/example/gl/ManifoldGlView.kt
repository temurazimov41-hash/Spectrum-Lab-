package com.example.gl

import android.annotation.SuppressLint
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.math.ManifoldSnapshot
import kotlin.math.abs

private class GlViewRefHolder(var view: GLSurfaceView? = null)

@SuppressLint("ClickableViewAccessibility")
@Composable
fun ManifoldGlView(
    snapshot: ManifoldSnapshot,
    nodeSizeScale: Float,
    edgeIntensity: Float,
    selectedNodeIndex: Int,
    autoOrbit: Boolean,
    showTrajectory: Boolean = true,
    playbackCursorIndex: Int = -1,
    colorMode: com.example.math.ManifoldColorMode = com.example.math.ManifoldColorMode.FREQUENCY,
    resetTrigger: Int,
    onNodeSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val renderer = remember { ManifoldRenderer() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val glHolder = remember { GlViewRefHolder() }

    LaunchedEffect(snapshot) {
        renderer.updateSnapshot(snapshot)
    }
    LaunchedEffect(nodeSizeScale) {
        renderer.nodeSizeScale = nodeSizeScale
    }
    LaunchedEffect(edgeIntensity) {
        renderer.edgeIntensity = edgeIntensity
    }
    LaunchedEffect(selectedNodeIndex) {
        renderer.selectedNodeIndex = selectedNodeIndex
    }
    LaunchedEffect(autoOrbit) {
        renderer.autoOrbit = autoOrbit
    }
    LaunchedEffect(showTrajectory) {
        renderer.showTrajectory = showTrajectory
    }
    LaunchedEffect(playbackCursorIndex) {
        renderer.playbackCursorIndex = playbackCursorIndex
    }
    LaunchedEffect(colorMode) {
        renderer.colorMode = colorMode
    }
    LaunchedEffect(resetTrigger) {
        if (resetTrigger > 0) renderer.resetCamera()
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            GLSurfaceView(context).apply {
                setEGLContextClientVersion(2)
                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                preserveEGLContextOnPause = true

                var lastX = 0f
                var lastY = 0f
                var downX = 0f
                var downY = 0f
                var downTime = 0L
                var lastTapTime = 0L
                var prevSpan = 0f
                var prevMidX = 0f
                var prevMidY = 0f
                var moved = false

                setOnTouchListener { view, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            lastX = event.x
                            lastY = event.y
                            downX = event.x
                            downY = event.y
                            downTime = event.eventTime
                            moved = false
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            if (event.pointerCount >= 2) {
                                prevSpan = ManifoldRenderer.distanceBetween(
                                    event.getX(0), event.getY(0),
                                    event.getX(1), event.getY(1)
                                )
                                prevMidX = (event.getX(0) + event.getX(1)) * 0.5f
                                prevMidY = (event.getY(0) + event.getY(1)) * 0.5f
                                moved = true
                            }
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (event.pointerCount >= 2) {
                                val span = ManifoldRenderer.distanceBetween(
                                    event.getX(0), event.getY(0),
                                    event.getX(1), event.getY(1)
                                )
                                val midX = (event.getX(0) + event.getX(1)) * 0.5f
                                val midY = (event.getY(0) + event.getY(1)) * 0.5f
                                if (prevSpan > 12f) {
                                    renderer.zoomBy(span / prevSpan)
                                }
                                renderer.panBy(midX - prevMidX, midY - prevMidY)
                                prevSpan = span
                                prevMidX = midX
                                prevMidY = midY
                                moved = true
                            } else {
                                val dx = event.x - lastX
                                val dy = event.y - lastY
                                if (abs(event.x - downX) > 12f || abs(event.y - downY) > 12f) {
                                    moved = true
                                }
                                renderer.orbitBy(dx, dy)
                                lastX = event.x
                                lastY = event.y
                            }
                        }
                        MotionEvent.ACTION_UP -> {
                            view.parent?.requestDisallowInterceptTouchEvent(false)
                            val dt = event.eventTime - downTime
                            if (!moved && dt < 280L) {
                                if (event.eventTime - lastTapTime < 300L) {
                                    renderer.resetCamera()
                                    lastTapTime = 0L
                                } else {
                                    lastTapTime = event.eventTime
                                    val density = context.resources.displayMetrics.density
                                    val hitIdx = renderer.pickNode(event.x, event.y, 44f * density)
                                    onNodeSelected(hitIdx)
                                }
                            }
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            view.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    true
                }
                glHolder.view = this
            }
        }
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glHolder.view?.onResume()
                Lifecycle.Event.ON_PAUSE -> glHolder.view?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glHolder.view?.onPause()
        }
    }
}
