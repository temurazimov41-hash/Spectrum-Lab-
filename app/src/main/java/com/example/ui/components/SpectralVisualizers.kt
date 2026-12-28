package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SonicPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

/**
 * Dynamic FFT spectrum visualizer with organic Bezier fill, peak-hold trace,
 * log-frequency grid ticks, and live spectral centroid cursor line.
 */
@Composable
fun SpectrumCanvas(
    bands: FloatArray,
    peakHold: FloatArray,
    centroidHz: Float,
    sampleRate: Int,
    hasSignal: Boolean,
    referenceBands: FloatArray? = null,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = SonicPalette.DimGrey.toArgb()
            textSize = 24f
            typeface = Typeface.MONOSPACE
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val padLeft = 10.dp.toPx()
        val padRight = 10.dp.toPx()
        val padTop = 12.dp.toPx()
        val padBottom = 20.dp.toPx()
        val plotW = (w - padLeft - padRight).coerceAtLeast(1f)
        val plotH = (h - padTop - padBottom).coerceAtLeast(1f)

        // Horizontal dB grid lines
        val gridRows = 4
        for (i in 0..gridRows) {
            val y = padTop + plotH * (i.toFloat() / gridRows)
            drawLine(
                color = SonicPalette.HairlineBorder.copy(alpha = if (i == gridRows) 0.7f else 0.35f),
                start = Offset(padLeft, y),
                end = Offset(padLeft + plotW, y),
                strokeWidth = 1f
            )
        }

        // Log-frequency axis ticks
        val minF = 30.0
        val maxF = (sampleRate / 2.0).coerceAtLeast(1000.0)
        val ticks = listOf(60f to "60", 200f to "200", 500f to "500", 1000f to "1k", 2500f to "2.5k", 5000f to "5k", 12000f to "12k")
        for ((freq, label) in ticks) {
            if (freq >= maxF) continue
            val t = ((ln(freq.toDouble()) - ln(minF)) / (ln(maxF) - ln(minF))).toFloat()
            val x = padLeft + plotW * t
            drawLine(
                color = SonicPalette.HairlineBorder.copy(alpha = 0.25f),
                start = Offset(x, padTop),
                end = Offset(x, padTop + plotH),
                strokeWidth = 1f
            )
            drawContext.canvas.nativeCanvas.drawText(label, x - 14f, h - 5.dp.toPx(), labelPaint)
        }

        if (!hasSignal || bands.isEmpty()) return@Canvas

        // A/B Reference snapshot overlay curve
        if (referenceBands != null && referenceBands.isNotEmpty()) {
            val refPath = Path()
            for (i in referenceBands.indices) {
                val x = padLeft + plotW * (i.toFloat() / (referenceBands.size - 1).coerceAtLeast(1))
                val y = padTop + plotH * (1f - referenceBands[i].coerceIn(0f, 1f))
                if (i == 0) refPath.moveTo(x, y) else refPath.lineTo(x, y)
            }
            drawPath(
                path = refPath,
                color = SonicPalette.WarmWhite.copy(alpha = 0.68f),
                style = Stroke(
                    width = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                )
            )
        }

        // Peak-hold envelope line
        if (peakHold.size == bands.size) {
            val peakPath = Path()
            for (i in peakHold.indices) {
                val x = padLeft + plotW * (i.toFloat() / (peakHold.size - 1).coerceAtLeast(1))
                val y = padTop + plotH * (1f - peakHold[i].coerceIn(0f, 1f))
                if (i == 0) peakPath.moveTo(x, y) else peakPath.lineTo(x, y)
            }
            drawPath(
                path = peakPath,
                color = SonicPalette.MutedCyan.copy(alpha = 0.48f),
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Main smooth organic spectrum curve
        val linePath = Path()
        val fillPath = Path()
        val count = bands.size
        for (i in 0 until count) {
            val x = padLeft + plotW * (i.toFloat() / (count - 1).coerceAtLeast(1))
            val y = padTop + plotH * (1f - bands[i].coerceIn(0f, 1f))
            if (i == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, padTop + plotH)
                fillPath.lineTo(x, y)
            } else {
                val prevX = padLeft + plotW * ((i - 1).toFloat() / (count - 1).coerceAtLeast(1))
                val prevY = padTop + plotH * (1f - bands[i - 1].coerceIn(0f, 1f))
                val midX = (prevX + x) * 0.5f
                val midY = (prevY + y) * 0.5f
                linePath.quadraticTo(prevX, prevY, midX, midY)
                fillPath.quadraticTo(prevX, prevY, midX, midY)
            }
        }
        val lastX = padLeft + plotW
        val lastY = padTop + plotH * (1f - bands.last().coerceIn(0f, 1f))
        linePath.lineTo(lastX, lastY)
        fillPath.lineTo(lastX, lastY)
        fillPath.lineTo(lastX, padTop + plotH)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                0f to SonicPalette.AmberLuminous.copy(alpha = 0.46f),
                0.45f to SonicPalette.OrganicGreen.copy(alpha = 0.24f),
                1f to SonicPalette.ObsidianVoid.copy(alpha = 0.04f),
                startY = padTop,
                endY = padTop + plotH
            )
        )
        drawPath(
            path = linePath,
            brush = Brush.horizontalGradient(
                listOf(
                    SonicPalette.WarmOrange,
                    SonicPalette.AmberLuminous,
                    SonicPalette.OrganicGreen,
                    SonicPalette.MutedCyan
                )
            ),
            style = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Spectral centroid vertical marker
        if (centroidHz > 30f && centroidHz < maxF.toFloat()) {
            val ct = ((ln(centroidHz.toDouble()) - ln(minF)) / (ln(maxF) - ln(minF)))
                .toFloat()
                .coerceIn(0f, 1f)
            val cx = padLeft + plotW * ct
            drawLine(
                color = SonicPalette.WarmWhite.copy(alpha = 0.72f),
                start = Offset(cx, padTop),
                end = Offset(cx, padTop + plotH),
                strokeWidth = 1.4.dp.toPx()
            )
            drawCircle(
                color = SonicPalette.AmberLuminous,
                radius = 4.dp.toPx(),
                center = Offset(cx, padTop + 6.dp.toPx())
            )
        }
    }
}

/**
 * Scrolling spectrogram renderer drawing a real ring-buffered Bitmap directly from FFT frames.
 */
@Composable
fun SpectrogramCanvas(
    bitmap: Bitmap,
    version: Long,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = SonicPalette.WarmWhite.copy(alpha = 0.6f).toArgb()
            textSize = 22f
            typeface = Typeface.MONOSPACE
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // Reading version triggers redraw whenever a new FFT column is written
        @Suppress("UNUSED_EXPRESSION")
        version

        val img = bitmap.asImageBitmap()
        drawImage(
            image = img,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
        )

        // Frequency reference tags overlaid subtly along left edge
        val padX = 8.dp.toPx()
        drawContext.canvas.nativeCanvas.drawText("16k", padX, 16.dp.toPx(), labelPaint)
        drawContext.canvas.nativeCanvas.drawText("2k", padX, size.height * 0.50f, labelPaint)
        drawContext.canvas.nativeCanvas.drawText("60Hz", padX, size.height - 6.dp.toPx(), labelPaint)
    }
}

/**
 * Real-time signal amplitude oscilloscope waveform.
 */
@Composable
fun WaveformCanvas(
    samples: FloatArray,
    hasSignal: Boolean,
    accent: Color = SonicPalette.OrganicGreen,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val cy = h * 0.5f

        drawLine(
            color = SonicPalette.HairlineBorder.copy(alpha = 0.6f),
            start = Offset(0f, cy),
            end = Offset(w, cy),
            strokeWidth = 1f
        )
        drawLine(
            color = SonicPalette.HairlineBorder.copy(alpha = 0.25f),
            start = Offset(0f, h * 0.2f),
            end = Offset(w, h * 0.2f),
            strokeWidth = 1f
        )
        drawLine(
            color = SonicPalette.HairlineBorder.copy(alpha = 0.25f),
            start = Offset(0f, h * 0.8f),
            end = Offset(w, h * 0.8f),
            strokeWidth = 1f
        )

        if (!hasSignal || samples.isEmpty()) return@Canvas

        val path = Path()
        val count = samples.size
        val ampScale = h * 0.44f
        for (i in 0 until count) {
            val x = w * (i.toFloat() / (count - 1).coerceAtLeast(1))
            val y = cy - (samples[i].coerceIn(-1f, 1f) * ampScale)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        drawPath(
            path = path,
            color = accent.copy(alpha = 0.25f),
            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = path,
            color = accent,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/**
 * 13-band signed MFCC bar visualization centered around zero axis.
 */
@Composable
fun MfccBarsCanvas(
    mfcc: FloatArray,
    hasSignal: Boolean,
    compareMfcc: FloatArray? = null,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = SonicPalette.DimGrey.toArgb()
            textSize = 20f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val padBottom = 18.dp.toPx()
        val plotH = (h - padBottom - 8.dp.toPx()).coerceAtLeast(1f)
        val midY = 6.dp.toPx() + plotH * 0.5f

        drawLine(
            color = SonicPalette.HairlineBorder,
            start = Offset(6.dp.toPx(), midY),
            end = Offset(w - 6.dp.toPx(), midY),
            strokeWidth = 1f
        )

        val count = 13
        val slotW = (w - 12.dp.toPx()) / count
        val barW = if (compareMfcc != null) slotW * 0.34f else slotW * 0.62f

        for (i in 0 until count) {
            val cx = 6.dp.toPx() + slotW * i + slotW * 0.5f
            drawContext.canvas.nativeCanvas.drawText("${i + 1}", cx, h - 3.dp.toPx(), labelPaint)

            if (!hasSignal || i >= mfcc.size) continue

            // C0 has much larger dynamic range than C1..C12, normalize gracefully
            val normScale = if (i == 0) 40f else 18f
            val v1 = (mfcc[i] / normScale).coerceIn(-1f, 1f)
            val bh1 = kotlin.math.abs(v1) * (plotH * 0.48f)
            val top1 = if (v1 >= 0f) midY - bh1 else midY
            val col1 = if (v1 >= 0f) SonicPalette.AmberLuminous else SonicPalette.MutedCyan

            val left1 = if (compareMfcc != null) cx - barW - 1.5.dp.toPx() else cx - barW * 0.5f
            drawRoundRect(
                color = col1.copy(alpha = 0.88f),
                topLeft = Offset(left1, top1),
                size = Size(barW, bh1.coerceAtLeast(2.dp.toPx())),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )

            if (compareMfcc != null && i < compareMfcc.size) {
                val v2 = (compareMfcc[i] / normScale).coerceIn(-1f, 1f)
                val bh2 = kotlin.math.abs(v2) * (plotH * 0.48f)
                val top2 = if (v2 >= 0f) midY - bh2 else midY
                drawRoundRect(
                    color = SonicPalette.OrganicGreen.copy(alpha = 0.85f),
                    topLeft = Offset(cx + 1.5.dp.toPx(), top2),
                    size = Size(barW, bh2.coerceAtLeast(2.dp.toPx())),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
        }
    }
}

/**
 * Tactile organic circular acoustic instrument orb reacting to live FFT energy & centroid.
 */
@Composable
fun AcousticOrbCanvas(
    bands: FloatArray,
    rmsNormalized: Float,
    centroidHz: Float,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val center = Offset(cx, cy)
        val outerR = size.minDimension * 0.46f

        // Recessed outer skeuomorphic metallic ring
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    SonicPalette.ObsidianVoid,
                    SonicPalette.GraphiteElevated,
                    SonicPalette.GraphiteBezel
                ),
                center = center,
                radius = outerR
            ),
            radius = outerR,
            center = center
        )
        drawCircle(
            color = SonicPalette.GraphiteRimLight.copy(alpha = 0.35f),
            radius = outerR,
            center = center,
            style = Stroke(width = 1.5.dp.toPx())
        )

        // Precision degree ticks around instrument bezel
        val tickCount = 48
        for (i in 0 until tickCount) {
            val angle = (2.0 * PI * i / tickCount) - PI / 2.0
            val major = i % 6 == 0
            val r1 = outerR * (if (major) 0.86f else 0.90f)
            val r2 = outerR * 0.96f
            drawLine(
                color = if (major) SonicPalette.AmberLuminous.copy(alpha = 0.65f) else SonicPalette.DimGrey.copy(alpha = 0.45f),
                start = Offset((cx + cos(angle) * r1).toFloat(), (cy + sin(angle) * r1).toFloat()),
                end = Offset((cx + cos(angle) * r2).toFloat(), (cy + sin(angle) * r2).toFloat()),
                strokeWidth = if (major) 2.dp.toPx() else 1.dp.toPx()
            )
        }

        // Inner organic fluid spectral ring driven strictly by real FFT bins
        val baseR = outerR * (0.48f + rmsNormalized.coerceIn(0f, 1f) * 0.14f)
        val ringPath = Path()
        val pts = 72
        for (i in 0..pts) {
            val idx = i % pts
            val angle = (2.0 * PI * idx / pts) - PI / 2.0
            val bandVal = if (isActive && bands.isNotEmpty()) {
                val bIdx = ((idx.toFloat() / pts) * bands.lastIndex).toInt().coerceIn(0, bands.lastIndex)
                bands[bIdx]
            } else {
                0f
            }
            val r = baseR + bandVal * (outerR * 0.25f)
            val x = (cx + cos(angle) * r).toFloat()
            val y = (cy + sin(angle) * r).toFloat()
            if (i == 0) ringPath.moveTo(x, y) else ringPath.lineTo(x, y)
        }
        ringPath.close()

        val activeAccent = if (isActive) SonicPalette.AmberLuminous else SonicPalette.DimGrey
        drawPath(
            path = ringPath,
            brush = Brush.radialGradient(
                colors = listOf(
                    (if (isActive) SonicPalette.OrganicGreen else SonicPalette.GraphiteBezel).copy(alpha = 0.25f),
                    activeAccent.copy(alpha = 0.16f),
                    Color.Transparent
                ),
                center = center,
                radius = outerR * 0.85f
            )
        )
        drawPath(
            path = ringPath,
            brush = Brush.sweepGradient(
                colors = if (isActive) listOf(
                    SonicPalette.AmberLuminous,
                    SonicPalette.OrganicGreen,
                    SonicPalette.MutedCyan,
                    SonicPalette.WarmOrange,
                    SonicPalette.AmberLuminous
                ) else listOf(SonicPalette.DimGrey, SonicPalette.GraphiteRimLight, SonicPalette.DimGrey),
                center = center
            ),
            style = Stroke(width = 2.2.dp.toPx(), join = StrokeJoin.Round)
        )

        // Inner core resonance bloom
        val coreR = outerR * (0.28f + rmsNormalized.coerceIn(0f, 1f) * 0.12f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    (if (isActive) SonicPalette.AmberLuminous else SonicPalette.GraphiteRimLight)
                        .copy(alpha = if (isActive) 0.35f + rmsNormalized * 0.35f else 0.15f),
                    Color.Transparent
                ),
                center = center,
                radius = coreR * 1.4f
            ),
            radius = coreR * 1.4f,
            center = center
        )

        // Centroid azimuth needle
        if (isActive && centroidHz > 30f) {
            val ct = ((ln(centroidHz.coerceIn(40f, 12000f).toDouble()) - ln(40.0)) / (ln(12000.0) - ln(40.0)))
                .toFloat()
            val needleAngle = (-135f + ct * 270f) * (PI / 180.0) - PI / 2.0
            drawLine(
                color = SonicPalette.WarmWhite.copy(alpha = 0.82f),
                start = Offset((cx + cos(needleAngle) * (outerR * 0.56f)).toFloat(), (cy + sin(needleAngle) * (outerR * 0.56f)).toFloat()),
                end = Offset((cx + cos(needleAngle) * (outerR * 0.82f)).toFloat(), (cy + sin(needleAngle) * (outerR * 0.82f)).toFloat()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Standard IEC 61260 1/3-Octave Real-Time Analyzer (28 bands: 31.5 Hz .. 16 kHz).
 */
@Composable
fun RtaBarsCanvas(
    rtaBands: FloatArray,
    hasSignal: Boolean,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(175, 160, 170, 176)
            textSize = 20f
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.MONOSPACE
        }
    }
    val labels = com.example.dsp.RtaAnalyzer.LABELS

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val padBottom = 18.dp.toPx()
        val plotH = (h - padBottom - 8.dp.toPx()).coerceAtLeast(1f)
        val baseY = 6.dp.toPx() + plotH

        // Subtle horizontal dB grid lines
        for (i in 1..3) {
            val gy = 6.dp.toPx() + plotH * (i / 4f)
            drawLine(
                color = SonicPalette.HairlineBorder.copy(alpha = 0.45f),
                start = Offset(0f, gy),
                end = Offset(w, gy),
                strokeWidth = 1f
            )
        }

        val count = com.example.dsp.RtaAnalyzer.BAND_COUNT
        val slotW = (w - 8.dp.toPx()) / count
        val barW = (slotW * 0.72f).coerceAtLeast(2.dp.toPx())

        for (i in 0 until count) {
            val cx = 4.dp.toPx() + slotW * i + slotW * 0.5f
            if (i % 4 == 0 || i == count - 1) {
                drawContext.canvas.nativeCanvas.drawText(labels[i], cx, h - 3.dp.toPx(), labelPaint)
            }
            if (!hasSignal || i >= rtaBands.size) continue
            val v = rtaBands[i].coerceIn(0f, 1f)
            val bh = v * plotH
            val barColor = when {
                v > 0.85f -> SonicPalette.WarmOrange
                v > 0.55f -> SonicPalette.AmberLuminous
                else -> SonicPalette.OrganicGreen
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(barColor.copy(alpha = 0.94f), SonicPalette.MutedCyan.copy(alpha = 0.55f)),
                    startY = baseY - bh,
                    endY = baseY
                ),
                topLeft = Offset(cx - barW * 0.5f, baseY - bh),
                size = Size(barW, bh.coerceAtLeast(2.dp.toPx())),
                cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
            )
        }
    }
}

/**
 * Displays real FFT harmonic overtone levels (H1..H6 in dB relative to H1) with tuning cents meter.
 */
@Composable
fun HarmonicsBarsCanvas(
    harmonicsDb: FloatArray,
    hasSignal: Boolean,
    modifier: Modifier = Modifier
) {
    val labelPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(190, 175, 184, 189)
            textSize = 22f
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.MONOSPACE
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val padBottom = 18.dp.toPx()
        val plotH = (h - padBottom - 8.dp.toPx()).coerceAtLeast(1f)
        val baseY = 6.dp.toPx() + plotH
        val count = com.example.dsp.NoteAndHarmonicDetector.HARMONIC_COUNT
        val slotW = (w - 16.dp.toPx()) / count
        val barW = slotW * 0.54f

        for (i in 0 until count) {
            val cx = 8.dp.toPx() + slotW * i + slotW * 0.5f
            drawContext.canvas.nativeCanvas.drawText("H${i + 1}", cx, h - 3.dp.toPx(), labelPaint)
            if (!hasSignal || i >= harmonicsDb.size) continue
            val db = harmonicsDb[i].coerceIn(-60f, 6f)
            val norm = ((db + 60f) / 60f).coerceIn(0f, 1f)
            val bh = norm * plotH
            val col = if (i == 0) SonicPalette.OrganicGreen else SonicPalette.AmberLuminous
            drawRoundRect(
                color = col.copy(alpha = 0.85f),
                topLeft = Offset(cx - barW * 0.5f, baseY - bh),
                size = Size(barW, bh.coerceAtLeast(2.dp.toPx())),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
        }
    }
}

