package com.example.gl

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.math.ManifoldSnapshot
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interactive OpenGL ES 2.0 renderer for the 3D PCA Acoustic Manifold.
 * Renders polar lab grid, axis vectors, k-NN similarity edges, temporal trajectory,
 * and depth-aware luminous nodes with ray/screen-space tap picking.
 */
class ManifoldRenderer : GLSurfaceView.Renderer {

    @Volatile
    private var pendingSnapshot: ManifoldSnapshot? = null
    private var activeSnapshot: ManifoldSnapshot = ManifoldSnapshot()

    @Volatile
    var nodeSizeScale: Float = 1.0f

    @Volatile
    var edgeIntensity: Float = 0.75f

    @Volatile
    var selectedNodeIndex: Int = -1

    @Volatile
    var autoOrbit: Boolean = true

    @Volatile
    var showTrajectory: Boolean = true

    @Volatile
    var playbackCursorIndex: Int = -1

    @Volatile
    var colorMode: com.example.math.ManifoldColorMode = com.example.math.ManifoldColorMode.FREQUENCY
    private var uploadedColorMode = com.example.math.ManifoldColorMode.FREQUENCY

    // Camera spherical orbit state
    @Volatile
    private var yawDeg = 38f

    @Volatile
    private var pitchDeg = 22f

    @Volatile
    private var distance = 4.6f

    @Volatile
    private var panX = 0f

    @Volatile
    private var panY = 0f

    private var viewportWidth = 1
    private var viewportHeight = 1

    private val modelMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val lock = Any()

    // Shader programs
    private var lineProgram = 0
    private var lineMvpHandle = 0
    private var lineAlphaHandle = 0
    private var linePosHandle = 0
    private var lineColorHandle = 0

    private var nodeProgram = 0
    private var nodeMvpHandle = 0
    private var nodePointScaleHandle = 0
    private var nodeSelectedHandle = 0
    private var nodePulseHandle = 0
    private var nodePosHandle = 0
    private var nodeColorHandle = 0
    private var nodeSizeHandle = 0
    private var nodeIndexHandle = 0

    // Geometry buffers
    private var gridVertexBuffer: FloatBuffer? = null
    private var gridVertexCount = 0

    private var edgeVertexBuffer: FloatBuffer? = null
    private var edgeVertexCount = 0

    private var trajVertexBuffer: FloatBuffer? = null
    private var trajVertexCount = 0

    private var nodeVertexBuffer: FloatBuffer? = null
    private var nodeCount = 0

    private var uploadedVersion = -1L
    private var startTimeMs = System.currentTimeMillis()
    private var lastFrameTimeMs = System.currentTimeMillis()

    fun updateSnapshot(snapshot: ManifoldSnapshot) {
        pendingSnapshot = snapshot
    }

    fun orbitBy(dxPx: Float, dyPx: Float) {
        yawDeg += dxPx * 0.28f
        pitchDeg = (pitchDeg + dyPx * 0.22f).coerceIn(-82f, 82f)
    }

    fun zoomBy(scaleFactor: Float) {
        distance = (distance / scaleFactor.coerceIn(0.6f, 1.8f)).coerceIn(1.9f, 10.5f)
    }

    fun panBy(dxPx: Float, dyPx: Float) {
        val factor = distance * 0.0014f
        panX = (panX - dxPx * factor).coerceIn(-2.0f, 2.0f)
        panY = (panY + dyPx * factor).coerceIn(-2.0f, 2.0f)
    }

    fun resetCamera() {
        yawDeg = 38f
        pitchDeg = 22f
        distance = 4.6f
        panX = 0f
        panY = 0f
    }

    /**
     * Projects all current 3D nodes through the latest MVP matrix and returns the index
     * of the closest node to touch coordinates (x, y) within [maxRadiusPx].
     */
    fun pickNode(touchX: Float, touchY: Float, maxRadiusPx: Float = 84f): Int {
        val snapshot: ManifoldSnapshot
        val matrix = FloatArray(16)
        val w: Int
        val h: Int
        synchronized(lock) {
            snapshot = activeSnapshot
            System.arraycopy(mvpMatrix, 0, matrix, 0, 16)
            w = viewportWidth
            h = viewportHeight
        }
        if (snapshot.nodes.isEmpty() || w <= 0 || h <= 0) return -1

        var bestIdx = -1
        var bestDistSq = maxRadiusPx * maxRadiusPx
        val inVec = FloatArray(4)
        val outVec = FloatArray(4)

        for (node in snapshot.nodes) {
            inVec[0] = node.x
            inVec[1] = node.y
            inVec[2] = node.z
            inVec[3] = 1f
            Matrix.multiplyMV(outVec, 0, matrix, 0, inVec, 0)
            if (outVec[3] <= 0.1f) continue
            val ndcX = outVec[0] / outVec[3]
            val ndcY = outVec[1] / outVec[3]
            val sx = (ndcX * 0.5f + 0.5f) * w
            val sy = (1f - (ndcY * 0.5f + 0.5f)) * h
            val dx = sx - touchX
            val dy = sy - touchY
            val d2 = dx * dx + dy * dy
            if (d2 < bestDistSq) {
                bestDistSq = d2
                bestIdx = node.index
            }
        }
        return bestIdx
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Deep graphite obsidian laboratory background
        GLES20.glClearColor(0.051f, 0.059f, 0.067f, 1.0f)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)

        lineProgram = createProgram(ManifoldShaders.LINE_VERTEX_SHADER, ManifoldShaders.LINE_FRAGMENT_SHADER)
        lineMvpHandle = GLES20.glGetUniformLocation(lineProgram, "uMvpMatrix")
        lineAlphaHandle = GLES20.glGetUniformLocation(lineProgram, "uGlobalAlpha")
        linePosHandle = GLES20.glGetAttribLocation(lineProgram, "aPosition")
        lineColorHandle = GLES20.glGetAttribLocation(lineProgram, "aColor")

        nodeProgram = createProgram(ManifoldShaders.NODE_VERTEX_SHADER, ManifoldShaders.NODE_FRAGMENT_SHADER)
        nodeMvpHandle = GLES20.glGetUniformLocation(nodeProgram, "uMvpMatrix")
        nodePointScaleHandle = GLES20.glGetUniformLocation(nodeProgram, "uPointScale")
        nodeSelectedHandle = GLES20.glGetUniformLocation(nodeProgram, "uSelectedIndex")
        nodePulseHandle = GLES20.glGetUniformLocation(nodeProgram, "uPulse")
        nodePosHandle = GLES20.glGetAttribLocation(nodeProgram, "aPosition")
        nodeColorHandle = GLES20.glGetAttribLocation(nodeProgram, "aColor")
        nodeSizeHandle = GLES20.glGetAttribLocation(nodeProgram, "aSize")
        nodeIndexHandle = GLES20.glGetAttribLocation(nodeProgram, "aIndex")

        buildReferenceGrid()
        uploadedVersion = -1L
        startTimeMs = System.currentTimeMillis()
        lastFrameTimeMs = startTimeMs
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportWidth, viewportHeight)
        val aspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        Matrix.perspectiveM(projMatrix, 0, 44f, aspect, 0.2f, 40f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.currentTimeMillis()
        val dt = ((now - lastFrameTimeMs).coerceIn(1L, 80L)) / 1000f
        lastFrameTimeMs = now

        if (autoOrbit) {
            yawDeg += dt * 7.5f
        }

        val incoming = pendingSnapshot
        val modeChanged = colorMode != uploadedColorMode
        if ((incoming != null && incoming.version != uploadedVersion) || modeChanged) {
            val snap = incoming ?: activeSnapshot
            uploadSnapshot(snap)
            uploadedVersion = snap.version
            uploadedColorMode = colorMode
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val yawRad = Math.toRadians(yawDeg.toDouble())
        val pitchRad = Math.toRadians(pitchDeg.toDouble())
        val camX = (distance * cos(pitchRad) * sin(yawRad)).toFloat() + panX
        val camY = (distance * sin(pitchRad)).toFloat() + panY
        val camZ = (distance * cos(pitchRad) * cos(yawRad)).toFloat()

        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY, camZ,
            panX, panY, 0f,
            0f, 1f, 0f
        )
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        synchronized(lock) {
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        }

        // 1. Reference polar grid & PCA axes
        drawLines(gridVertexBuffer, gridVertexCount, globalAlpha = 0.85f, lineWidth = 1.6f)

        // 2. Acoustic similarity edges (k-NN in 16D feature space)
        if (edgeIntensity > 0.02f && edgeVertexCount > 0) {
            drawLines(edgeVertexBuffer, edgeVertexCount, globalAlpha = edgeIntensity, lineWidth = 1.8f)
        }

        // 3. Temporal trajectory curve connecting sequential frames (highlights active playback segment)
        if (showTrajectory && trajVertexCount > 0) {
            val totalEdges = trajVertexCount / 2
            val cursor = playbackCursorIndex
            if (cursor in 0 until totalEdges) {
                val activeVerts = ((cursor + 1) * 2).coerceIn(0, trajVertexCount)
                drawLinesRange(
                    trajVertexBuffer,
                    startVertex = 0,
                    count = activeVerts,
                    globalAlpha = 0.96f,
                    lineWidth = 3.4f
                )
                if (activeVerts < trajVertexCount) {
                    drawLinesRange(
                        trajVertexBuffer,
                        startVertex = activeVerts,
                        count = trajVertexCount - activeVerts,
                        globalAlpha = 0.22f,
                        lineWidth = 1.6f
                    )
                }
            } else {
                drawLines(
                    trajVertexBuffer,
                    trajVertexCount,
                    globalAlpha = (0.38f + edgeIntensity * 0.52f).coerceAtMost(0.95f),
                    lineWidth = 2.8f
                )
            }
        }

        // 4. Glowing PCA manifold nodes
        if (nodeCount > 0 && nodeVertexBuffer != null) {
            val pulse = 0.5f + 0.5f * sin(((now - startTimeMs) / 260.0)).toFloat()
            val pointScale = (viewportHeight.coerceAtMost(viewportWidth) * 0.14f) * nodeSizeScale

            GLES20.glUseProgram(nodeProgram)
            GLES20.glUniformMatrix4fv(nodeMvpHandle, 1, false, mvpMatrix, 0)
            GLES20.glUniform1f(nodePointScaleHandle, pointScale)
            GLES20.glUniform1f(nodeSelectedHandle, selectedNodeIndex.toFloat())
            GLES20.glUniform1f(nodePulseHandle, pulse)

            val buf = nodeVertexBuffer!!
            val stride = 8 * 4 // x,y,z, r,g,b, size, index

            buf.position(0)
            GLES20.glEnableVertexAttribArray(nodePosHandle)
            GLES20.glVertexAttribPointer(nodePosHandle, 3, GLES20.GL_FLOAT, false, stride, buf)

            buf.position(3)
            GLES20.glEnableVertexAttribArray(nodeColorHandle)
            GLES20.glVertexAttribPointer(nodeColorHandle, 3, GLES20.GL_FLOAT, false, stride, buf)

            buf.position(6)
            GLES20.glEnableVertexAttribArray(nodeSizeHandle)
            GLES20.glVertexAttribPointer(nodeSizeHandle, 1, GLES20.GL_FLOAT, false, stride, buf)

            buf.position(7)
            GLES20.glEnableVertexAttribArray(nodeIndexHandle)
            GLES20.glVertexAttribPointer(nodeIndexHandle, 1, GLES20.GL_FLOAT, false, stride, buf)

            GLES20.glDrawArrays(GLES20.GL_POINTS, 0, nodeCount)

            GLES20.glDisableVertexAttribArray(nodePosHandle)
            GLES20.glDisableVertexAttribArray(nodeColorHandle)
            GLES20.glDisableVertexAttribArray(nodeSizeHandle)
            GLES20.glDisableVertexAttribArray(nodeIndexHandle)
        }
    }

    private fun drawLines(buffer: FloatBuffer?, count: Int, globalAlpha: Float, lineWidth: Float) {
        drawLinesRange(buffer, 0, count, globalAlpha, lineWidth)
    }

    private fun drawLinesRange(
        buffer: FloatBuffer?,
        startVertex: Int,
        count: Int,
        globalAlpha: Float,
        lineWidth: Float
    ) {
        if (buffer == null || count <= 0) return
        GLES20.glUseProgram(lineProgram)
        GLES20.glUniformMatrix4fv(lineMvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniform1f(lineAlphaHandle, globalAlpha)
        GLES20.glLineWidth(lineWidth)

        val stride = 7 * 4 // x,y,z, r,g,b,a
        buffer.position(0)
        GLES20.glEnableVertexAttribArray(linePosHandle)
        GLES20.glVertexAttribPointer(linePosHandle, 3, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(3)
        GLES20.glEnableVertexAttribArray(lineColorHandle)
        GLES20.glVertexAttribPointer(lineColorHandle, 4, GLES20.GL_FLOAT, false, stride, buffer)

        GLES20.glDrawArrays(GLES20.GL_LINES, startVertex, count)

        GLES20.glDisableVertexAttribArray(linePosHandle)
        GLES20.glDisableVertexAttribArray(lineColorHandle)
    }

    private fun uploadSnapshot(snapshot: ManifoldSnapshot) {
        synchronized(lock) {
            activeSnapshot = snapshot
        }

        val useClusterColors = colorMode == com.example.math.ManifoldColorMode.CLUSTER &&
            snapshot.clustering != null
        val labels = snapshot.clustering?.labels
        val palette = com.example.math.ManifoldClusterer.CLUSTER_PALETTE

        fun nodeColor(n: com.example.math.ManifoldNode): Triple<Float, Float, Float> {
            return if (useClusterColors && labels != null && n.index in labels.indices) {
                palette[labels[n.index] % palette.size]
            } else {
                Triple(n.r, n.g, n.b)
            }
        }

        val nodes = snapshot.nodes
        nodeCount = nodes.size
        if (nodes.isNotEmpty()) {
            val data = FloatArray(nodes.size * 8)
            var o = 0
            for (n in nodes) {
                val (cr, cg, cb) = nodeColor(n)
                data[o++] = n.x
                data[o++] = n.y
                data[o++] = n.z
                data[o++] = cr
                data[o++] = cg
                data[o++] = cb
                data[o++] = 0.65f + n.normalizedEnergy * 1.15f
                data[o++] = n.index.toFloat()
            }
            nodeVertexBuffer = toFloatBuffer(data)
        } else {
            nodeVertexBuffer = null
        }

        val simEdges = snapshot.edges.filter { !it.isTrajectory }
        val trajEdges = snapshot.edges.filter { it.isTrajectory }

        if (simEdges.isNotEmpty()) {
            val data = FloatArray(simEdges.size * 14)
            var o = 0
            for (e in simEdges) {
                val a = nodes.getOrNull(e.fromIndex) ?: continue
                val b = nodes.getOrNull(e.toIndex) ?: continue
                val (ar, ag, ab) = nodeColor(a)
                val (br, bg, bb) = nodeColor(b)
                val alpha = (0.14f + e.weight * 0.42f).coerceIn(0.08f, 0.62f)
                data[o++] = a.x; data[o++] = a.y; data[o++] = a.z
                data[o++] = ar; data[o++] = ag; data[o++] = ab; data[o++] = alpha
                data[o++] = b.x; data[o++] = b.y; data[o++] = b.z
                data[o++] = br; data[o++] = bg; data[o++] = bb; data[o++] = alpha
            }
            edgeVertexCount = o / 7
            edgeVertexBuffer = toFloatBuffer(data)
        } else {
            edgeVertexCount = 0
            edgeVertexBuffer = null
        }

        if (trajEdges.isNotEmpty()) {
            val data = FloatArray(trajEdges.size * 14)
            var o = 0
            for (e in trajEdges) {
                val a = nodes.getOrNull(e.fromIndex) ?: continue
                val b = nodes.getOrNull(e.toIndex) ?: continue
                val recency = (e.toIndex.toFloat() / nodes.size.coerceAtLeast(1)).coerceIn(0.2f, 1f)
                val alpha = 0.16f + recency * 0.40f
                data[o++] = a.x; data[o++] = a.y; data[o++] = a.z
                data[o++] = 0.96f; data[o++] = 0.65f; data[o++] = 0.14f; data[o++] = alpha
                data[o++] = b.x; data[o++] = b.y; data[o++] = b.z
                data[o++] = 0.30f; data[o++] = 0.85f; data[o++] = 0.55f; data[o++] = alpha
            }
            trajVertexCount = o / 7
            trajVertexBuffer = toFloatBuffer(data)
        } else {
            trajVertexCount = 0
            trajVertexBuffer = null
        }
    }

    private fun buildReferenceGrid() {
        val verts = ArrayList<Float>()
        fun addLine(
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            r: Float, g: Float, b: Float, a: Float
        ) {
            verts.add(x1); verts.add(y1); verts.add(z1); verts.add(r); verts.add(g); verts.add(b); verts.add(a)
            verts.add(x2); verts.add(y2); verts.add(z2); verts.add(r); verts.add(g); verts.add(b); verts.add(a)
        }

        // Subtle concentric organic rings on floor plane y = -1.05
        val rings = listOf(0.55f, 1.08f, 1.62f)
        val segs = 64
        for ((idx, radius) in rings.withIndex()) {
            val alpha = if (idx == 2) 0.22f else 0.12f
            for (s in 0 until segs) {
                val a0 = 2.0 * PI * s / segs
                val a1 = 2.0 * PI * (s + 1) / segs
                addLine(
                    (radius * cos(a0)).toFloat(), -1.05f, (radius * sin(a0)).toFloat(),
                    (radius * cos(a1)).toFloat(), -1.05f, (radius * sin(a1)).toFloat(),
                    0.56f, 0.62f, 0.65f, alpha
                )
            }
        }

        // Principal Component Axes (PC1 amber, PC2 organic green, PC3 muted cyan)
        val axisLen = 1.65f
        addLine(-axisLen, 0f, 0f, axisLen, 0f, 0f, 0.96f, 0.65f, 0.14f, 0.42f) // PC1
        addLine(0f, -1.25f, 0f, 0f, axisLen * 0.92f, 0f, 0.30f, 0.85f, 0.55f, 0.40f) // PC2
        addLine(0f, 0f, -axisLen, 0f, 0f, axisLen, 0.36f, 0.75f, 0.75f, 0.38f) // PC3

        // Radial tick marks on outer floor ring
        for (i in 0 until 12) {
            val ang = 2.0 * PI * i / 12.0
            val rIn = 1.54f
            val rOut = 1.68f
            addLine(
                (rIn * cos(ang)).toFloat(), -1.05f, (rIn * sin(ang)).toFloat(),
                (rOut * cos(ang)).toFloat(), -1.05f, (rOut * sin(ang)).toFloat(),
                0.96f, 0.65f, 0.14f, 0.28f
            )
        }

        gridVertexCount = verts.size / 7
        gridVertexBuffer = toFloatBuffer(verts.toFloatArray())
    }

    private fun toFloatBuffer(array: FloatArray): FloatBuffer {
        return ByteBuffer.allocateDirect(array.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(array)
                position(0)
            }
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        return shader
    }

    companion object {
        fun distanceBetween(x1: Float, y1: Float, x2: Float, y2: Float): Float {
            val dx = x2 - x1
            val dy = y2 - y1
            return sqrt(dx * dx + dy * dy)
        }
    }
}
