package com.example.math

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.audio.AnalysisConfig
import com.example.audio.AudioSourceMetadata
import com.example.dsp.AcousticFrame
import com.example.dsp.NoteAndHarmonicDetector
import com.example.dsp.Rt60Estimator
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generates publication-ready A4 scientific acoustic laboratory reports as real PNG and PDF files
 * rendered exclusively from real captured DSP frames, spectrogram bitmap, 3D PCA coordinates,
 * MFCC vectors, RT60 estimate, and event markers.
 */
object VisualReportExporter {

    const val PAGE_WIDTH = 1240
    const val PAGE_HEIGHT = 1754

    fun renderReportBitmap(
        title: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot,
        spectrogramBitmap: Bitmap?,
        splOffsetDb: Float,
        markers: List<AcousticEventMarker>
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(PAGE_WIDTH, PAGE_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawReport(canvas, title, metadata, config, frames, manifold, spectrogramBitmap, splOffsetDb, markers)
        return bitmap
    }

    fun writePng(
        outputStream: OutputStream,
        title: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot,
        spectrogramBitmap: Bitmap?,
        splOffsetDb: Float,
        markers: List<AcousticEventMarker>
    ) {
        val bmp = renderReportBitmap(title, metadata, config, frames, manifold, spectrogramBitmap, splOffsetDb, markers)
        try {
            bmp.compress(Bitmap.CompressFormat.PNG, 95, outputStream)
            outputStream.flush()
        } finally {
            bmp.recycle()
        }
    }

    fun writePdf(
        outputStream: OutputStream,
        title: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot,
        spectrogramBitmap: Bitmap?,
        splOffsetDb: Float,
        markers: List<AcousticEventMarker>
    ) {
        val nativeSucceeded = try {
            val doc = PdfDocument()
            try {
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
                val page = doc.startPage(pageInfo)
                drawReport(page.canvas, title, metadata, config, frames, manifold, spectrogramBitmap, splOffsetDb, markers)
                doc.finishPage(page)
                doc.writeTo(outputStream)
                outputStream.flush()
                true
            } finally {
                doc.close()
            }
        } catch (_: IllegalStateException) {
            false
        }

        if (!nativeSucceeded) {
            val bmp = renderReportBitmap(title, metadata, config, frames, manifold, spectrogramBitmap, splOffsetDb, markers)
            try {
                writeBitmapAsPdf14(bmp, outputStream)
            } finally {
                bmp.recycle()
            }
        }
    }

    /**
     * Minimal standards-compliant PDF 1.4 single-page A4 writer embedding the rendered
     * bitmap as a JPEG (/DCTDecode) image stream with an accurate xref table.
     */
    internal fun writeBitmapAsPdf14(bitmap: Bitmap, outputStream: OutputStream) {
        val jpegStream = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, jpegStream)
        val jpegBytes = jpegStream.toByteArray()
        val imgW = bitmap.width
        val imgH = bitmap.height
        val pageW = 595 // A4 points (72 dpi)
        val pageH = 842

        val buffer = java.io.ByteArrayOutputStream()
        val offsets = IntArray(6) // 1-indexed objects 1..5

        fun writeAscii(s: String) {
            buffer.write(s.toByteArray(Charsets.US_ASCII))
        }

        writeAscii("%PDF-1.4\n")
        buffer.write(byteArrayOf(0x25, 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), 0x0A))

        offsets[1] = buffer.size()
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        offsets[2] = buffer.size()
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")

        offsets[3] = buffer.size()
        writeAscii("3 0 obj\n<< /Type /Page /Parent 2 0 R /Resources << /XObject << /Im0 4 0 R >> >> /MediaBox [0 0 $pageW $pageH] /Contents 5 0 R >>\nendobj\n")

        offsets[4] = buffer.size()
        writeAscii("4 0 obj\n<< /Type /XObject /Subtype /Image /Width $imgW /Height $imgH /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpegBytes.size} >>\nstream\n")
        buffer.write(jpegBytes)
        writeAscii("\nendstream\nendobj\n")

        val content = "q $pageW 0 0 $pageH 0 0 cm /Im0 Do Q\n".toByteArray(Charsets.US_ASCII)
        offsets[5] = buffer.size()
        writeAscii("5 0 obj\n<< /Length ${content.size} >>\nstream\n")
        buffer.write(content)
        writeAscii("endstream\nendobj\n")

        val xrefOffset = buffer.size()
        writeAscii("xref\n0 6\n0000000000 65535 f \n")
        for (i in 1..5) {
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", offsets[i]))
        }
        writeAscii("trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")

        outputStream.write(buffer.toByteArray())
        outputStream.flush()
    }

    private fun drawReport(
        canvas: Canvas,
        title: String,
        metadata: AudioSourceMetadata,
        config: AnalysisConfig,
        frames: List<AcousticFrame>,
        manifold: ManifoldSnapshot,
        spectrogramBitmap: Bitmap?,
        splOffsetDb: Float,
        markers: List<AcousticEventMarker>
    ) {
        val bg = Color.rgb(11, 14, 17)
        val card = Color.rgb(21, 26, 31)
        val recessed = Color.rgb(9, 11, 14)
        val border = Color.rgb(52, 62, 70)
        val amber = Color.rgb(245, 166, 35)
        val green = Color.rgb(76, 217, 139)
        val cyan = Color.rgb(91, 191, 191)
        val orange = Color.rgb(232, 122, 61)
        val white = Color.rgb(242, 239, 233)
        val grey = Color.rgb(156, 166, 172)

        canvas.drawColor(bg)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val mono = Typeface.MONOSPACE
        val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val pad = 54f

        // Header bar
        paint.color = amber
        canvas.drawRect(pad, 52f, pad + 6f, 144f, paint)

        paint.typeface = mono
        paint.textSize = 20f
        paint.color = amber
        canvas.drawText("SONIC MANIFOLD AI  ·  ACOUSTIC LABORATORY REPORT", pad + 22f, 78f, paint)

        paint.typeface = sansBold
        paint.textSize = 40f
        paint.color = white
        val safeTitle = title.ifBlank { "Acoustic Analysis" }.take(34)
        canvas.drawText(safeTitle, pad + 22f, 126f, paint)

        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        paint.typeface = mono
        paint.textSize = 18f
        paint.color = grey
        val metaLine = "${metadata.sourceType}  ·  ${config.sampleRate} Hz  ·  ${config.fftSize}pt ${config.windowType.name}  ·  ${(config.overlapRatio * 100).toInt()}% overlap  ·  $dateStr"
        canvas.drawText(metaLine, pad + 22f, 156f, paint)

        // Divider
        paint.color = border
        paint.strokeWidth = 2f
        canvas.drawLine(pad, 182f, PAGE_WIDTH - pad, 182f, paint)

        // Compute real summary statistics
        val n = frames.size.coerceAtLeast(1)
        val meanCentroid = frames.sumOf { it.spectralCentroidHz.toDouble() }.toFloat() / n
        val meanSpread = frames.sumOf { it.spectralSpreadHz.toDouble() }.toFloat() / n
        val meanFlux = frames.sumOf { it.spectralFlux.toDouble() }.toFloat() / n
        val meanDbA = frames.sumOf { it.dbA.toDouble() }.toFloat() / n + splOffsetDb
        val meanDbC = frames.sumOf { it.dbC.toDouble() }.toFloat() / n + splOffsetDb
        val meanFlatness = frames.sumOf { it.spectralFlatness.toDouble() }.toFloat() / n
        val peakPitchFrame = frames.filter { it.pitchConfidence >= 0.45f && it.pitchHz > 0f }.maxByOrNull { it.pitchConfidence }
        val note = peakPitchFrame?.let { NoteAndHarmonicDetector.freqToNote(it.pitchHz) }
        val rt60 = Rt60Estimator.estimate(frames)

        // Row 1: Metric cards (6 key readouts)
        val metricRectY = 208f
        val metricH = 104f
        val gap = 14f
        val cellW = (PAGE_WIDTH - pad * 2 - gap * 5) / 6f
        val cards = listOf(
            Triple("CENTROID", "${meanCentroid.toInt()} Hz", amber),
            Triple("SPREAD", "${meanSpread.toInt()} Hz", green),
            Triple("FLUX L2", String.format(Locale.US, "%.3f", meanFlux), cyan),
            Triple("MEAN dBA", String.format(Locale.US, "%.1f dBA", meanDbA.coerceAtLeast(0f)), amber),
            Triple("PITCH F0", if (note != null) "${note.fullLabel}" else "—", green),
            Triple("RT60", if (rt60.isValid) "${String.format(Locale.US, "%.2f", rt60.rt60Seconds)}s" else "N/A", orange)
        )
        cards.forEachIndexed { idx, (label, value, color) ->
            val x = pad + idx * (cellW + gap)
            drawRoundedCard(canvas, RectF(x, metricRectY, x + cellW, metricRectY + metricH), card, border, color, paint)
            paint.typeface = mono
            paint.textSize = 14f
            paint.color = grey
            canvas.drawText(label, x + 14f, metricRectY + 34f, paint)
            paint.typeface = sansBold
            paint.textSize = 26f
            paint.color = white
            canvas.drawText(value, x + 14f, metricRectY + 78f, paint)
        }

        // Row 2: Mean FFT Spectrum Panel
        val specTop = 340f
        val specRect = RectF(pad, specTop, PAGE_WIDTH - pad, specTop + 290f)
        drawRoundedCard(canvas, specRect, card, border, amber, paint)
        paint.typeface = mono
        paint.textSize = 18f
        paint.color = amber
        canvas.drawText("MEAN FFT MAGNITUDE SPECTRUM (96 LOG BANDS · 30 Hz .. Nyquist)", pad + 20f, specTop + 34f, paint)

        val plotRect = RectF(pad + 20f, specTop + 54f, PAGE_WIDTH - pad - 20f, specTop + 266f)
        drawRoundedCard(canvas, plotRect, recessed, border, null, paint)

        if (frames.isNotEmpty() && frames[0].spectrumBands.isNotEmpty()) {
            val bandCount = frames[0].spectrumBands.size
            val meanBands = FloatArray(bandCount)
            for (fr in frames) {
                for (i in 0 until minOf(bandCount, fr.spectrumBands.size)) {
                    meanBands[i] += fr.spectrumBands[i]
                }
            }
            for (i in 0 until bandCount) meanBands[i] /= frames.size

            val barPath = Path()
            barPath.moveTo(plotRect.left, plotRect.bottom)
            for (i in 0 until bandCount) {
                val x = plotRect.left + (i.toFloat() / (bandCount - 1).coerceAtLeast(1)) * plotRect.width()
                val y = plotRect.bottom - meanBands[i].coerceIn(0f, 1f) * (plotRect.height() - 16f)
                barPath.lineTo(x, y)
            }
            barPath.lineTo(plotRect.right, plotRect.bottom)
            barPath.close()

            paint.style = Paint.Style.FILL
            paint.color = Color.argb(65, 245, 166, 35)
            canvas.drawPath(barPath, paint)

            val linePath = Path()
            for (i in 0 until bandCount) {
                val x = plotRect.left + (i.toFloat() / (bandCount - 1).coerceAtLeast(1)) * plotRect.width()
                val y = plotRect.bottom - meanBands[i].coerceIn(0f, 1f) * (plotRect.height() - 16f)
                if (i == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = amber
            canvas.drawPath(linePath, paint)
            paint.style = Paint.Style.FILL
        }

        // Row 3: Two-column Spectrogram + 2D Isometric Projection of PCA Manifold 3D
        val midTop = 656f
        val midH = 420f
        val halfW = (PAGE_WIDTH - pad * 2 - 20f) / 2f

        val gramCard = RectF(pad, midTop, pad + halfW, midTop + midH)
        drawRoundedCard(canvas, gramCard, card, border, green, paint)
        paint.typeface = mono
        paint.textSize = 18f
        paint.color = green
        canvas.drawText("SPECTROGRAM WATERFALL", gramCard.left + 20f, midTop + 34f, paint)
        val gramPlot = RectF(gramCard.left + 18f, midTop + 52f, gramCard.right - 18f, gramCard.bottom - 20f)
        drawRoundedCard(canvas, gramPlot, recessed, border, null, paint)
        if (spectrogramBitmap != null && !spectrogramBitmap.isRecycled) {
            canvas.drawBitmap(spectrogramBitmap, null, gramPlot, paint)
        } else {
            paint.textSize = 16f
            paint.color = grey
            canvas.drawText("No spectrogram bitmap supplied", gramPlot.left + 24f, gramPlot.centerY(), paint)
        }

        val manCard = RectF(pad + halfW + 20f, midTop, PAGE_WIDTH - pad, midTop + midH)
        drawRoundedCard(canvas, manCard, card, border, cyan, paint)
        paint.typeface = mono
        paint.textSize = 18f
        paint.color = cyan
        canvas.drawText("PCA MANIFOLD 3D PROJECTION", manCard.left + 20f, midTop + 34f, paint)
        val manPlot = RectF(manCard.left + 18f, midTop + 52f, manCard.right - 18f, manCard.bottom - 20f)
        drawRoundedCard(canvas, manPlot, recessed, border, null, paint)

        val cx = manPlot.centerX()
        val cy = manPlot.centerY()
        val scale = minOf(manPlot.width(), manPlot.height()) * 0.34f
        val yaw = 0.65
        val pitch = 0.36
        fun proj(x: Float, y: Float, z: Float): Pair<Float, Float> {
            val rx = x * cos(yaw) - z * sin(yaw)
            val rz = x * sin(yaw) + z * cos(yaw)
            val ry = y * cos(pitch) - rz * sin(pitch)
            return (cx + rx.toFloat() * scale) to (cy - ry.toFloat() * scale)
        }

        // Draw chronological trajectory edges
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        val nodes = manifold.nodes
        for (i in 0 until nodes.size - 1) {
            val a = proj(nodes[i].x, nodes[i].y, nodes[i].z)
            val b = proj(nodes[i + 1].x, nodes[i + 1].y, nodes[i + 1].z)
            paint.color = Color.argb(120, 76, 217, 139)
            canvas.drawLine(a.first, a.second, b.first, b.second, paint)
        }
        // Draw manifold nodes colored by cluster palette or frequency
        paint.style = Paint.Style.FILL
        val palette = ManifoldClusterer.CLUSTER_PALETTE
        for (node in nodes) {
            val p = proj(node.x, node.y, node.z)
            val rgb = if (manifold.clustering != null) {
                val (cr, cg, cb) = palette[node.clusterId.coerceIn(0, palette.lastIndex)]
                Color.rgb((cr * 255).toInt(), (cg * 255).toInt(), (cb * 255).toInt())
            } else {
                Color.rgb((node.r * 255).toInt(), (node.g * 255).toInt(), (node.b * 255).toInt())
            }
            paint.color = rgb
            canvas.drawCircle(p.first, p.second, 4f + node.normalizedEnergy * 4f, paint)
        }

        // Row 4: Mean MFCC 13-band Bar Chart
        val mfccTop = 1102f
        val mfccCard = RectF(pad, mfccTop, PAGE_WIDTH - pad, mfccTop + 260f)
        drawRoundedCard(canvas, mfccCard, card, border, amber, paint)
        paint.typeface = mono
        paint.textSize = 18f
        paint.color = amber
        canvas.drawText("MEAN 13-BAND MFCC FEATURE VECTOR", pad + 20f, mfccTop + 34f, paint)

        val mfccPlot = RectF(pad + 20f, mfccTop + 52f, PAGE_WIDTH - pad - 20f, mfccTop + 236f)
        drawRoundedCard(canvas, mfccPlot, recessed, border, null, paint)
        if (frames.isNotEmpty()) {
            val meanMfcc = FloatArray(13)
            for (fr in frames) {
                for (c in 0 until minOf(13, fr.mfcc.size)) meanMfcc[c] += fr.mfcc[c]
            }
            for (c in 0 until 13) meanMfcc[c] /= frames.size
            val maxAbs = meanMfcc.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1f)
            val slotW = mfccPlot.width() / 13f
            val baseY = mfccPlot.centerY()
            paint.color = border
            canvas.drawLine(mfccPlot.left, baseY, mfccPlot.right, baseY, paint)
            for (c in 0 until 13) {
                val norm = (meanMfcc[c] / maxAbs).coerceIn(-1f, 1f)
                val barH = norm * (mfccPlot.height() * 0.42f)
                val bx0 = mfccPlot.left + c * slotW + 10f
                val bx1 = mfccPlot.left + (c + 1) * slotW - 10f
                paint.color = if (norm >= 0f) amber else cyan
                val top = minOf(baseY, baseY - barH)
                val bot = maxOf(baseY, baseY - barH)
                canvas.drawRoundRect(RectF(bx0, top, bx1, bot), 6f, 6f, paint)
                paint.typeface = mono
                paint.textSize = 13f
                paint.color = grey
                canvas.drawText("C${c + 1}", bx0 + 10f, mfccPlot.bottom - 8f, paint)
            }
        }

        // Row 5: Detailed Summary Table & Markers
        val infoTop = 1388f
        val infoCard = RectF(pad, infoTop, PAGE_WIDTH - pad, infoTop + 266f)
        drawRoundedCard(canvas, infoCard, card, border, green, paint)
        paint.typeface = mono
        paint.textSize = 18f
        paint.color = green
        canvas.drawText("MATHEMATICAL SUMMARY & DIAGNOSTICS", pad + 24f, infoTop + 36f, paint)

        paint.textSize = 17f
        paint.color = white
        val lines = listOf(
            "Frames analyzed: ${frames.size}   |   Duration: ${String.format(Locale.US, "%.2f s", metadata.durationMs / 1000f)}   |   SPL offset: +${splOffsetDb.toInt()} dB",
            "dBC SPL: ${String.format(Locale.US, "%.1f", meanDbC.coerceAtLeast(0f))} dBC   |   Spectral Flatness: ${String.format(Locale.US, "%.3f", meanFlatness)}   |   Peak Pitch: ${if (peakPitchFrame != null) "${peakPitchFrame.pitchHz.toInt()} Hz (${note?.fullLabel ?: ""})" else "N/A"}",
            "PCA Explained Variance: PC1=${String.format(Locale.US, "%.1f%%", manifold.explainedVar1 * 100)}  PC2=${String.format(Locale.US, "%.1f%%", manifold.explainedVar2 * 100)}  PC3=${String.format(Locale.US, "%.1f%%", manifold.explainedVar3 * 100)}  (Total ${String.format(Locale.US, "%.1f%%", manifold.cumulativeExplainedPercent)})",
            "k-Means++ Clusters: ${manifold.clustering?.summaries?.size ?: 0}   |   Silhouette Score: ${String.format(Locale.US, "%.3f", manifold.clustering?.silhouetteScore ?: 0f)}",
            "RT60 Estimate: ${if (rt60.isValid) "${String.format(Locale.US, "%.2f s", rt60.rt60Seconds)} (${rt60.method}, R²=${String.format(Locale.US, "%.2f", rt60.rSquared)})" else rt60.message.take(78)}",
            "Event Markers (${markers.size}): ${if (markers.isEmpty()) "None" else markers.take(5).joinToString(", ") { "${it.label}@${String.format(Locale.US, "%.1fs", it.timestampMs / 1000f)}" }}"
        )
        lines.forEachIndexed { idx, txt ->
            canvas.drawText(txt, pad + 24f, infoTop + 76f + idx * 30f, paint)
        }

        // Footer
        paint.typeface = mono
        paint.textSize = 15f
        paint.color = grey
        canvas.drawText("Generated on-device by SONIC MANIFOLD AI  ·  All values computed from real DSP/PCA pipelines", pad, PAGE_HEIGHT - 44f, paint)
    }

    private fun drawRoundedCard(
        canvas: Canvas,
        rect: RectF,
        fillColor: Int,
        borderColor: Int,
        accentColor: Int?,
        paint: Paint
    ) {
        paint.style = Paint.Style.FILL
        paint.color = fillColor
        canvas.drawRoundRect(rect, 18f, 18f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (accentColor != null) 2f else 1.5f
        paint.color = accentColor?.let { Color.argb(110, Color.red(it), Color.green(it), Color.blue(it)) } ?: borderColor
        canvas.drawRoundRect(rect, 18f, 18f, paint)
        paint.style = Paint.Style.FILL
    }
}
