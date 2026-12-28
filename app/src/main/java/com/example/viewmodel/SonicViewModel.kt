package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AnalysisConfig
import com.example.audio.AnalysisState
import com.example.audio.AudioFileImporter
import com.example.audio.AudioSourceMetadata
import com.example.audio.GeneratorMode
import com.example.audio.LiveAudioEngine
import com.example.audio.SignalGenerator
import com.example.audio.WindowType
import com.example.data.ExperimentEntity
import com.example.data.ExperimentRepository
import com.example.data.SonicDatabase
import com.example.dsp.AcousticFrame
import com.example.dsp.DspPipeline
import com.example.dsp.Rt60Estimator
import com.example.dsp.Rt60Result
import com.example.math.AcousticEventMarker
import com.example.math.AcousticModelExporter
import com.example.math.AcousticModelImporter
import com.example.math.AnomalyAssessment
import com.example.math.AnomalyBaseline
import com.example.math.AnomalyDetector
import com.example.math.ManifoldColorMode
import com.example.math.ManifoldSnapshot
import com.example.math.ModelExportFormat
import com.example.math.PcaEngine
import com.example.math.VisualReportExporter
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicLong

data class SonicUiState(
    val analysisState: AnalysisState = AnalysisState.IDLE,
    val config: AnalysisConfig = AnalysisConfig(),
    val sourceMetadata: AudioSourceMetadata = AudioSourceMetadata(
        sourceType = "MICROPHONE",
        sourceName = "Live Input",
        sampleRate = AnalysisConfig.DEFAULT_SAMPLE_RATE,
        channels = 1,
        durationMs = 0L
    ),
    val currentFrame: AcousticFrame? = null,
    val peakHoldBands: FloatArray = FloatArray(DspPipeline.VISUAL_BANDS),
    val spectrogramVersion: Long = 0L,
    val framesCollected: Int = 0,
    val elapsedMs: Long = 0L,
    val importProgress: Float = 0f,
    val manifold: ManifoldSnapshot = ManifoldSnapshot(),
    val selectedNodeIndex: Int = -1,
    val nodeSizeScale: Float = 1.0f,
    val edgeIntensity: Float = 0.72f,
    val autoOrbit: Boolean = true,
    val cameraResetCounter: Int = 0,
    val compareIds: List<Long> = emptyList(),
    val hasMicPermission: Boolean = false,
    val errorBanner: String? = null,
    val isSpectrumFrozen: Boolean = false,
    val referenceBands: FloatArray? = null,
    val splOffsetDb: Float = 94f,
    val noiseFloorActive: Boolean = false,
    val gateThresholdDb: Float = -96f,
    val manifoldColorMode: ManifoldColorMode = ManifoldColorMode.FREQUENCY,
    val clusterCount: Int = 3,
    val markers: List<AcousticEventMarker> = emptyList(),
    val generatorRunning: Boolean = false,
    val generatorMode: GeneratorMode = GeneratorMode.SINE,
    val generatorFreqHz: Float = 440f,
    val showTrajectory: Boolean = true,
    val isPlayingTrajectory: Boolean = false,
    val playbackCursorIndex: Int = -1,
    val rt60: Rt60Result? = null,
    val anomalyBaseline: AnomalyBaseline? = null,
    val anomalyAssessment: AnomalyAssessment? = null
) {
    val hasSignal: Boolean get() = currentFrame != null
}

class SonicViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ExperimentRepository(
        SonicDatabase.getInstance(application).experimentDao()
    )

    val experiments: StateFlow<List<ExperimentEntity>> = repository.experiments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(SonicUiState())
    val uiState: StateFlow<SonicUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    // Dedicated spectrogram bitmap ring buffer updated strictly from real FFT rows
    val spectrogramBitmap: Bitmap = Bitmap.createBitmap(
        SPECTROGRAM_WIDTH,
        DspPipeline.VISUAL_BANDS,
        Bitmap.Config.ARGB_8888
    )
    private val spectrogramPixels = IntArray(SPECTROGRAM_WIDTH * DspPipeline.VISUAL_BANDS)
    private val spectrogramLock = Any()

    private val frameHistory = ArrayDeque<AcousticFrame>(MAX_MANIFOLD_FRAMES + 4)
    private val historyLock = Any()
    private val manifoldVersion = AtomicLong(0L)
    private var lastPcaComputeMs = 0L
    private var pcaJob: Job? = null
    private var peakHold = FloatArray(DspPipeline.VISUAL_BANDS)

    private var pendingExportContent: String? = null
    private var pendingExportFormat: ModelExportFormat = ModelExportFormat.TXT
    private var pendingBinaryReportType: String? = null // "png" or "pdf"
    private var pendingBinaryTitle: String = "Sonic Manifold Report"
    private var playbackJob: Job? = null

    private val audioEngine = LiveAudioEngine(
        scope = viewModelScope,
        onFrame = { frame -> handleIncomingFrame(frame) },
        onError = { message ->
            _uiState.update {
                it.copy(
                    analysisState = AnalysisState.IDLE,
                    errorBanner = message
                )
            }
            _events.tryEmit(message)
        }
    )

    private var markerSeqId = 1L

    private val signalGenerator = SignalGenerator(
        scope = viewModelScope,
        onStateChanged = { running ->
            _uiState.update { it.copy(generatorRunning = running) }
        }
    )

    init {
        audioEngine.setNoiseFloorCallback { active ->
            _uiState.update { it.copy(noiseFloorActive = active) }
            _events.tryEmit(
                if (active) "Noise floor profile captured."
                else "Noise floor subtraction cleared."
            )
        }
        clearSpectrogram()
    }

    fun setMicPermissionGranted(granted: Boolean) {
        _uiState.update { it.copy(hasMicPermission = granted) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun startLiveRecording() {
        val current = _uiState.value
        if (!current.hasMicPermission) {
            _uiState.update { it.copy(errorBanner = "Microphone permission is required for live capture.") }
            return
        }
        resetBuffers()
        val liveConfig = current.config.copy(sampleRate = AnalysisConfig.DEFAULT_SAMPLE_RATE)
        _uiState.update {
            it.copy(
                analysisState = AnalysisState.RECORDING,
                config = liveConfig,
                sourceMetadata = AudioSourceMetadata(
                    sourceType = "MICROPHONE",
                    sourceName = "Device Microphone",
                    sampleRate = liveConfig.sampleRate,
                    channels = 1,
                    durationMs = 0L
                ),
                errorBanner = null,
                selectedNodeIndex = -1,
                framesCollected = 0,
                elapsedMs = 0L
            )
        }
        audioEngine.start(liveConfig)
    }

    fun pauseRecording() {
        if (_uiState.value.analysisState != AnalysisState.RECORDING) return
        audioEngine.pause()
        _uiState.update { it.copy(analysisState = AnalysisState.PAUSED) }
    }

    fun resumeRecording() {
        if (_uiState.value.analysisState != AnalysisState.PAUSED) return
        audioEngine.resume()
        _uiState.update { it.copy(analysisState = AnalysisState.RECORDING) }
    }

    fun stopRecording() {
        audioEngine.stop()
        val framesSnapshot = synchronized(historyLock) { frameHistory.toList() }
        val hasFrames = framesSnapshot.isNotEmpty()
        val rt60Res = if (hasFrames) Rt60Estimator.estimate(framesSnapshot) else null
        _uiState.update {
            it.copy(
                analysisState = if (hasFrames) AnalysisState.LOADED_FILE else AnalysisState.IDLE,
                rt60 = rt60Res
            )
        }
        if (hasFrames) {
            triggerPcaUpdate(force = true)
        }
    }

    fun clearSession() {
        stopTrajectoryPlayback()
        audioEngine.stop()
        resetBuffers()
        _uiState.update {
            it.copy(
                analysisState = AnalysisState.IDLE,
                currentFrame = null,
                peakHoldBands = FloatArray(DspPipeline.VISUAL_BANDS),
                framesCollected = 0,
                elapsedMs = 0L,
                manifold = ManifoldSnapshot(),
                selectedNodeIndex = -1,
                playbackCursorIndex = -1,
                rt60 = null,
                anomalyAssessment = null
            )
        }
    }

    fun updateFftSize(fftSize: Int) {
        val next = _uiState.value.config.copy(fftSize = fftSize)
        applyConfig(next)
    }

    fun updateOverlap(overlap: Float) {
        val next = _uiState.value.config.copy(overlapRatio = overlap)
        applyConfig(next)
    }

    fun updateWindowType(windowType: WindowType) {
        val next = _uiState.value.config.copy(windowType = windowType)
        applyConfig(next)
    }

    private fun applyConfig(config: AnalysisConfig) {
        _uiState.update { it.copy(config = config) }
        audioEngine.updateConfig(config)
    }

    fun updateNodeSize(scale: Float) {
        _uiState.update { it.copy(nodeSizeScale = scale.coerceIn(0.4f, 2.2f)) }
    }

    fun updateEdgeIntensity(intensity: Float) {
        _uiState.update { it.copy(edgeIntensity = intensity.coerceIn(0f, 1f)) }
    }

    fun toggleAutoOrbit() {
        _uiState.update { it.copy(autoOrbit = !it.autoOrbit) }
    }

    fun triggerCameraReset() {
        _uiState.update { it.copy(cameraResetCounter = it.cameraResetCounter + 1) }
    }

    fun selectManifoldNode(index: Int) {
        stopTrajectoryPlayback()
        _uiState.update { it.copy(selectedNodeIndex = index, playbackCursorIndex = index) }
    }

    fun toggleTrajectory() {
        _uiState.update { it.copy(showTrajectory = !it.showTrajectory) }
    }

    fun scrubTrajectoryTo(index: Int) {
        val total = _uiState.value.manifold.nodes.size
        if (total == 0) return
        val clamped = index.coerceIn(0, total - 1)
        val frame = synchronized(historyLock) { frameHistory.elementAtOrNull(clamped) }
        _uiState.update {
            it.copy(
                playbackCursorIndex = clamped,
                selectedNodeIndex = clamped,
                currentFrame = frame ?: it.currentFrame
            )
        }
    }

    fun toggleTrajectoryPlayback() {
        if (_uiState.value.isPlayingTrajectory) {
            stopTrajectoryPlayback()
            return
        }
        val nodes = _uiState.value.manifold.nodes
        if (nodes.size < 2) {
            _events.tryEmit("Need at least 2 manifold nodes to play trajectory.")
            return
        }
        _uiState.update { it.copy(isPlayingTrajectory = true, showTrajectory = true) }
        val startIdx = if (_uiState.value.playbackCursorIndex in 0 until nodes.lastIndex) {
            _uiState.value.playbackCursorIndex
        } else 0
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            for (idx in startIdx..nodes.lastIndex) {
                val frame = synchronized(historyLock) { frameHistory.elementAtOrNull(idx) }
                _uiState.update {
                    it.copy(
                        playbackCursorIndex = idx,
                        selectedNodeIndex = idx,
                        currentFrame = frame ?: it.currentFrame
                    )
                }
                delay(75L)
            }
            _uiState.update { it.copy(isPlayingTrajectory = false) }
        }
    }

    private fun stopTrajectoryPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        if (_uiState.value.isPlayingTrajectory) {
            _uiState.update { it.copy(isPlayingTrajectory = false) }
        }
    }

    fun recomputeRt60() {
        val framesSnapshot = synchronized(historyLock) { frameHistory.toList() }
        val res = Rt60Estimator.estimate(framesSnapshot)
        _uiState.update { it.copy(rt60 = res) }
        _events.tryEmit(
            if (res.isValid) "RT60 estimated: ${String.format(java.util.Locale.US, "%.2fs", res.rt60Seconds)} (${res.method})"
            else res.message
        )
    }

    fun setAnomalyBaselineFromExperiment(experimentId: Long) {
        viewModelScope.launch {
            val loaded = repository.loadExperimentFrames(experimentId)
            if (loaded == null || loaded.second.size < 4) {
                _events.tryEmit("Baseline requires an experiment with at least 4 frames.")
                return@launch
            }
            val (exp, frames) = loaded
            val baseline = withContext(Dispatchers.Default) {
                AnomalyDetector.fitBaseline(exp.id, exp.title, frames)
            }
            if (baseline == null) {
                _events.tryEmit("Failed to fit anomaly baseline.")
                return@launch
            }
            val latestAssessment = _uiState.value.currentFrame?.let { AnomalyDetector.evaluate(it, baseline) }
            _uiState.update {
                it.copy(
                    anomalyBaseline = baseline,
                    anomalyAssessment = latestAssessment
                )
            }
            _events.tryEmit("Anomaly baseline set: \"${exp.title}\" (threshold z=${String.format(java.util.Locale.US, "%.2f", baseline.threshold)})")
        }
    }

    fun clearAnomalyBaseline() {
        _uiState.update { it.copy(anomalyBaseline = null, anomalyAssessment = null) }
        _events.tryEmit("Anomaly detection baseline cleared.")
    }

    fun prepareVisualReportExport(
        type: String, // "png" or "pdf"
        customTitle: String,
        onReady: (suggestedFilename: String, mimeType: String) -> Unit
    ) {
        val snapshotFrames = synchronized(historyLock) { frameHistory.toList() }
        if (snapshotFrames.isEmpty()) {
            _events.tryEmit("No analyzed audio data to export report.")
            return
        }
        val state = _uiState.value
        val title = customTitle.trim().ifBlank {
            if (state.sourceMetadata.sourceType == "MICROPHONE") "Live Acoustic Report"
            else state.sourceMetadata.sourceName.substringBeforeLast('.')
        }
        val safeName = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "sonic_report" }
        pendingBinaryReportType = type
        pendingBinaryTitle = title
        val mime = if (type == "pdf") "application/pdf" else "image/png"
        onReady("${safeName}_report.$type", mime)
    }

    fun writePendingBinaryReportToUri(uri: Uri) {
        val type = pendingBinaryReportType ?: return
        val title = pendingBinaryTitle
        val state = _uiState.value
        val framesSnapshot = synchronized(historyLock) { frameHistory.toList() }
        if (framesSnapshot.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val gramCopy = synchronized(spectrogramLock) {
                    spectrogramBitmap.copy(Bitmap.Config.ARGB_8888, false)
                }
                try {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
                        if (type == "pdf") {
                            VisualReportExporter.writePdf(
                                outputStream = stream,
                                title = title,
                                metadata = state.sourceMetadata,
                                config = state.config,
                                frames = framesSnapshot,
                                manifold = state.manifold,
                                spectrogramBitmap = gramCopy,
                                splOffsetDb = state.splOffsetDb,
                                markers = state.markers
                            )
                        } else {
                            VisualReportExporter.writePng(
                                outputStream = stream,
                                title = title,
                                metadata = state.sourceMetadata,
                                config = state.config,
                                frames = framesSnapshot,
                                manifold = state.manifold,
                                spectrogramBitmap = gramCopy,
                                splOffsetDb = state.splOffsetDb,
                                markers = state.markers
                            )
                        }
                    } ?: error("Unable to open output stream.")
                } finally {
                    gramCopy.recycle()
                }
            }.onSuccess {
                pendingBinaryReportType = null
                _events.tryEmit("Saved visual lab report (.${type.uppercase()}).")
            }.onFailure { err ->
                _events.tryEmit("Report export failed: ${err.message ?: "I/O error"}")
            }
        }
    }

    fun toggleSpectrumFreeze() {
        _uiState.update { it.copy(isSpectrumFrozen = !it.isSpectrumFrozen) }
    }

    fun lockReferenceSpectrum() {
        val bands = _uiState.value.currentFrame?.spectrumBands ?: return
        _uiState.update { it.copy(referenceBands = bands.copyOf()) }
        _events.tryEmit("Reference Spectrum A locked.")
    }

    fun clearReferenceSpectrum() {
        _uiState.update { it.copy(referenceBands = null) }
    }

    fun setSplOffsetDb(offsetDb: Float) {
        _uiState.update { it.copy(splOffsetDb = offsetDb.coerceIn(60f, 120f)) }
    }

    fun captureNoiseFloor() {
        if (_uiState.value.analysisState != AnalysisState.RECORDING) {
            _events.tryEmit("Start live capture first to sample the ambient noise floor.")
            return
        }
        audioEngine.requestCaptureNoiseFloor()
    }

    fun clearNoiseFloor() {
        audioEngine.clearNoiseFloor()
        _uiState.update { it.copy(noiseFloorActive = false) }
    }

    fun setGateThresholdDb(thresholdDb: Float) {
        val clamped = thresholdDb.coerceIn(-96f, -12f)
        _uiState.update { it.copy(gateThresholdDb = clamped) }
        audioEngine.setGateThresholdDb(clamped)
    }

    fun setManifoldColorMode(mode: ManifoldColorMode) {
        _uiState.update { it.copy(manifoldColorMode = mode) }
    }

    fun setClusterCount(count: Int) {
        val k = count.coerceIn(2, 5)
        _uiState.update { it.copy(clusterCount = k) }
        triggerPcaUpdate(force = true)
    }

    fun addEventMarker(label: String = "") {
        val state = _uiState.value
        val ts = state.elapsedMs
        val cleanLabel = label.trim().ifBlank { "Event #${state.markers.size + 1}" }
        val marker = AcousticEventMarker(
            id = markerSeqId++,
            timestampMs = ts,
            label = cleanLabel
        )
        _uiState.update { it.copy(markers = it.markers + marker) }
        _events.tryEmit("Marked \"$cleanLabel\" @ ${String.format(java.util.Locale.US, "%.1fs", ts / 1000f)}")
    }

    fun clearMarkers() {
        _uiState.update { it.copy(markers = emptyList()) }
    }

    fun setGeneratorMode(mode: GeneratorMode) {
        _uiState.update { it.copy(generatorMode = mode) }
        signalGenerator.setMode(mode)
    }

    fun setGeneratorFrequency(freqHz: Float) {
        val clamped = freqHz.coerceIn(40f, 14000f)
        _uiState.update { it.copy(generatorFreqHz = clamped) }
        signalGenerator.setFrequency(clamped)
    }

    fun toggleGenerator() {
        val st = _uiState.value
        if (st.generatorRunning) {
            signalGenerator.stop()
        } else {
            signalGenerator.start(st.generatorMode, st.generatorFreqHz)
        }
    }

    fun importJsonModelUri(uri: Uri) {
        audioEngine.stop()
        viewModelScope.launch {
            val rawResult = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("Unable to open JSON file.")
                }
            }
            rawResult.onFailure { err ->
                _events.tryEmit("JSON import failed: ${err.message ?: "I/O error"}")
                return@launch
            }
            val parsed = withContext(Dispatchers.Default) {
                AcousticModelImporter.parseJson(rawResult.getOrThrow())
            }
            parsed.onSuccess { imported ->
                resetBuffers()
                synchronized(historyLock) {
                    imported.frames.forEach { frameHistory.addLast(it) }
                }
                rebuildSpectrogramFromHistory(imported.frames)
                updatePeakHoldFromFrames(imported.frames)
                val snapshot = withContext(Dispatchers.Default) {
                    PcaEngine.computeManifold(
                        frames = imported.frames,
                        version = manifoldVersion.incrementAndGet(),
                        useStoredPcaIfPresent = true,
                        clusterCount = _uiState.value.clusterCount
                    )
                }
                _uiState.update {
                    it.copy(
                        analysisState = AnalysisState.LOADED_FILE,
                        config = imported.config,
                        sourceMetadata = imported.metadata,
                        currentFrame = imported.frames.lastOrNull(),
                        peakHoldBands = peakHold.copyOf(),
                        framesCollected = imported.frames.size,
                        elapsedMs = imported.metadata.durationMs,
                        manifold = snapshot,
                        markers = imported.markers,
                        selectedNodeIndex = -1,
                        spectrogramVersion = it.spectrogramVersion + 1L
                    )
                }
                _events.tryEmit("Imported JSON model \"${imported.title}\" (${imported.frames.size} frames)")
            }.onFailure { err ->
                _events.tryEmit("Invalid JSON model: ${err.message ?: "parse error"}")
            }
        }
    }

    fun importAudioUri(uri: Uri) {
        audioEngine.stop()
        val config = _uiState.value.config
        _uiState.update {
            it.copy(
                analysisState = AnalysisState.IMPORTING,
                importProgress = 0.02f,
                errorBanner = null,
                selectedNodeIndex = -1
            )
        }

        viewModelScope.launch {
            val result = AudioFileImporter.analyzeUri(
                context = getApplication(),
                uri = uri,
                config = config,
                onProgress = { progress ->
                    _uiState.update { it.copy(importProgress = progress) }
                }
            )

            result.onSuccess { analyzed ->
                resetBuffers()
                synchronized(historyLock) {
                    analyzed.frames.forEach { frameHistory.addLast(it) }
                }
                rebuildSpectrogramFromHistory(analyzed.frames)
                updatePeakHoldFromFrames(analyzed.frames)
                val lastFrame = analyzed.frames.lastOrNull()
                val snapshot = withContext(Dispatchers.Default) {
                    PcaEngine.computeManifold(
                        frames = analyzed.frames,
                        version = manifoldVersion.incrementAndGet(),
                        useStoredPcaIfPresent = false,
                        clusterCount = _uiState.value.clusterCount
                    )
                }
                val rt60Res = withContext(Dispatchers.Default) {
                    Rt60Estimator.estimate(analyzed.frames)
                }
                _uiState.update {
                    it.copy(
                        analysisState = AnalysisState.LOADED_FILE,
                        config = it.config.copy(sampleRate = analyzed.metadata.sampleRate),
                        sourceMetadata = analyzed.metadata,
                        currentFrame = lastFrame,
                        peakHoldBands = peakHold.copyOf(),
                        framesCollected = analyzed.frames.size,
                        elapsedMs = analyzed.metadata.durationMs,
                        importProgress = 1f,
                        manifold = snapshot,
                        rt60 = rt60Res,
                        playbackCursorIndex = -1,
                        selectedNodeIndex = -1,
                        spectrogramVersion = it.spectrogramVersion + 1L
                    )
                }
                _events.tryEmit("Analyzed ${analyzed.frames.size} frames from ${analyzed.metadata.sourceName}")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        analysisState = AnalysisState.IDLE,
                        importProgress = 0f,
                        errorBanner = "Audio import failed: ${err.message ?: "unsupported format"}"
                    )
                }
                _events.tryEmit("Failed to decode audio file.")
            }
        }
    }

    fun saveCurrentSession(title: String, notes: String) {
        val snapshotFrames = synchronized(historyLock) { frameHistory.toList() }
        if (snapshotFrames.isEmpty()) {
            _events.tryEmit("No analyzed frames yet. Record or import audio first.")
            return
        }
        val state = _uiState.value
        viewModelScope.launch {
            runCatching {
                repository.saveSession(
                    title = title,
                    notes = notes,
                    metadata = state.sourceMetadata,
                    config = state.config,
                    frames = snapshotFrames,
                    manifold = state.manifold
                )
            }.onSuccess {
                _events.tryEmit("Experiment saved to archive.")
            }.onFailure { err ->
                _events.tryEmit("Save failed: ${err.message ?: "database error"}")
            }
        }
    }

    fun loadExperiment(experimentId: Long, onLoaded: () -> Unit = {}) {
        audioEngine.stop()
        viewModelScope.launch {
            val loaded = repository.loadExperimentFrames(experimentId)
            if (loaded == null || loaded.second.isEmpty()) {
                _events.tryEmit("Experiment contains no frame data.")
                return@launch
            }
            val (exp, frames) = loaded
            resetBuffers()
            synchronized(historyLock) {
                frames.forEach { frameHistory.addLast(it) }
            }
            rebuildSpectrogramFromHistory(frames)
            updatePeakHoldFromFrames(frames)

            val computedManifold = withContext(Dispatchers.Default) {
                val m = PcaEngine.computeManifold(
                    frames = frames,
                    version = manifoldVersion.incrementAndGet(),
                    useStoredPcaIfPresent = true,
                    clusterCount = _uiState.value.clusterCount
                )
                m.copy(
                    explainedVar1 = exp.pcaVar1,
                    explainedVar2 = exp.pcaVar2,
                    explainedVar3 = exp.pcaVar3
                )
            }

            val parsedWindow = runCatching { WindowType.valueOf(exp.windowType) }
                .getOrDefault(WindowType.HANN)
            val rt60Res = withContext(Dispatchers.Default) {
                Rt60Estimator.estimate(frames)
            }

            _uiState.update {
                it.copy(
                    analysisState = AnalysisState.LOADED_FILE,
                    config = AnalysisConfig(
                        sampleRate = exp.sampleRate,
                        fftSize = exp.fftSize,
                        overlapRatio = exp.overlapRatio,
                        windowType = parsedWindow
                    ),
                    sourceMetadata = AudioSourceMetadata(
                        sourceType = exp.sourceType,
                        sourceName = exp.title,
                        sampleRate = exp.sampleRate,
                        channels = 1,
                        durationMs = exp.durationMs
                    ),
                    currentFrame = frames.lastOrNull(),
                    peakHoldBands = peakHold.copyOf(),
                    rt60 = rt60Res,
                    playbackCursorIndex = -1,
                    selectedNodeIndex = -1,
                    framesCollected = frames.size,
                    elapsedMs = exp.durationMs,
                    manifold = computedManifold,
                    spectrogramVersion = it.spectrogramVersion + 1L
                )
            }
            _events.tryEmit("Loaded \"${exp.title}\" (${frames.size} frames)")
            onLoaded()
        }
    }

    fun deleteExperiment(id: Long) {
        viewModelScope.launch {
            repository.deleteExperiment(id)
            _uiState.update { st ->
                st.copy(compareIds = st.compareIds.filter { it != id })
            }
            _events.tryEmit("Experiment deleted.")
        }
    }

    fun toggleCompareExperiment(id: Long) {
        _uiState.update { st ->
            val current = st.compareIds
            val next = when {
                current.contains(id) -> current.filter { it != id }
                current.size >= 2 -> listOf(current.last(), id)
                else -> current + id
            }
            st.copy(compareIds = next)
        }
    }

    fun clearComparison() {
        _uiState.update { it.copy(compareIds = emptyList()) }
    }

    fun prepareModelExport(
        experimentId: Long?,
        format: ModelExportFormat,
        includeFrameVectors: Boolean,
        customTitle: String = "",
        onReady: (suggestedFilename: String, mimeType: String) -> Unit
    ) {
        viewModelScope.launch {
            val pair: Pair<String, String>? = if (experimentId != null) {
                repository.buildModelExport(experimentId, format, includeFrameVectors)
            } else {
                val snapshotFrames = synchronized(historyLock) { frameHistory.toList() }
                if (snapshotFrames.isEmpty()) {
                    null
                } else {
                    val state = _uiState.value
                    val title = customTitle.trim().ifBlank {
                        if (state.sourceMetadata.sourceType == "MICROPHONE") "Live Acoustic Model"
                        else state.sourceMetadata.sourceName.substringBeforeLast('.')
                    }
                    val content = withContext(Dispatchers.Default) {
                        AcousticModelExporter.export(
                            format = format,
                            title = title,
                            notes = "Captured via ${state.sourceMetadata.sourceType}",
                            metadata = state.sourceMetadata,
                            config = state.config,
                            frames = snapshotFrames,
                            manifold = state.manifold,
                            includeFrameVectors = includeFrameVectors,
                            splOffsetDb = state.splOffsetDb,
                            markers = state.markers
                        )
                    }
                    val safeName = title
                        .lowercase()
                        .replace(Regex("[^a-z0-9]+"), "_")
                        .trim('_')
                        .ifBlank { "sonic_model" }
                    "${safeName}_model.${format.extension}" to content
                }
            }

            if (pair == null) {
                _events.tryEmit("No analyzed audio data to export.")
                return@launch
            }
            pendingExportContent = pair.second
            pendingExportFormat = format
            onReady(pair.first, format.mimeType)
        }
    }

    fun buildModelShareText(
        experimentId: Long?,
        format: ModelExportFormat,
        includeFrameVectors: Boolean,
        customTitle: String = "",
        onReady: (title: String, content: String, mimeType: String) -> Unit
    ) {
        viewModelScope.launch {
            val pair: Pair<String, String>? = if (experimentId != null) {
                repository.buildModelExport(experimentId, format, includeFrameVectors)
            } else {
                val snapshotFrames = synchronized(historyLock) { frameHistory.toList() }
                if (snapshotFrames.isEmpty()) {
                    null
                } else {
                    val state = _uiState.value
                    val title = customTitle.trim().ifBlank {
                        if (state.sourceMetadata.sourceType == "MICROPHONE") "Live Acoustic Model"
                        else state.sourceMetadata.sourceName.substringBeforeLast('.')
                    }
                    val content = withContext(Dispatchers.Default) {
                        AcousticModelExporter.export(
                            format = format,
                            title = title,
                            notes = "Captured via ${state.sourceMetadata.sourceType}",
                            metadata = state.sourceMetadata,
                            config = state.config,
                            frames = snapshotFrames,
                            manifold = state.manifold,
                            includeFrameVectors = includeFrameVectors,
                            splOffsetDb = state.splOffsetDb,
                            markers = state.markers
                        )
                    }
                    title to content
                }
            }

            if (pair == null) {
                _events.tryEmit("No analyzed audio data to share.")
                return@launch
            }
            onReady(pair.first, pair.second, "text/plain")
        }
    }

    fun writePendingExportToUri(uri: Uri) {
        val content = pendingExportContent ?: return
        val format = pendingExportFormat
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
                    OutputStreamWriter(stream, Charsets.UTF_8).use { writer ->
                        writer.write(content)
                        writer.flush()
                    }
                } ?: error("Unable to open destination file.")
            }.onSuccess {
                pendingExportContent = null
                _events.tryEmit("Exported mathematical model (.${format.extension}).")
            }.onFailure { err ->
                _events.tryEmit("Export failed: ${err.message ?: "I/O error"}")
            }
        }
    }

    private fun handleIncomingFrame(frame: AcousticFrame) {
        val totalFrames: Int
        synchronized(historyLock) {
            frameHistory.addLast(frame)
            if (frameHistory.size > MAX_MANIFOLD_FRAMES) {
                frameHistory.removeFirst()
            }
            totalFrames = frameHistory.size
        }

        // Update peak-hold envelope with gentle decay
        val bands = frame.spectrumBands
        for (i in peakHold.indices) {
            val decayed = (peakHold[i] - 0.012f).coerceAtLeast(0f)
            val cur = bands.getOrElse(i) { 0f }
            peakHold[i] = maxOf(decayed, cur)
        }

        pushSpectrogramColumn(bands)

        val anomaly = _uiState.value.anomalyBaseline?.let { AnomalyDetector.evaluate(frame, it) }

        _uiState.update { st ->
            if (st.isSpectrumFrozen) {
                st.copy(
                    spectrogramVersion = st.spectrogramVersion + 1L,
                    framesCollected = totalFrames,
                    elapsedMs = frame.timestampMs,
                    anomalyAssessment = anomaly
                )
            } else {
                st.copy(
                    currentFrame = frame,
                    peakHoldBands = peakHold.copyOf(),
                    spectrogramVersion = st.spectrogramVersion + 1L,
                    framesCollected = totalFrames,
                    elapsedMs = frame.timestampMs,
                    anomalyAssessment = anomaly
                )
            }
        }

        val now = System.currentTimeMillis()
        if (now - lastPcaComputeMs >= PCA_UPDATE_INTERVAL_MS && totalFrames >= 4) {
            lastPcaComputeMs = now
            triggerPcaUpdate(force = false)
        }
    }

    private fun triggerPcaUpdate(force: Boolean) {
        if (!force && pcaJob?.isActive == true) return
        val snapshotFrames = synchronized(historyLock) { frameHistory.toList() }
        if (snapshotFrames.isEmpty()) return
        val k = _uiState.value.clusterCount

        pcaJob = viewModelScope.launch(Dispatchers.Default) {
            val manifold = PcaEngine.computeManifold(
                frames = snapshotFrames,
                version = manifoldVersion.incrementAndGet(),
                useStoredPcaIfPresent = false,
                clusterCount = k
            )
            _uiState.update { it.copy(manifold = manifold) }
        }
    }

    private fun resetBuffers() {
        synchronized(historyLock) {
            frameHistory.clear()
        }
        peakHold.fill(0f)
        clearSpectrogram()
    }

    private fun clearSpectrogram() {
        synchronized(spectrogramLock) {
            spectrogramPixels.fill(Color.rgb(9, 11, 13))
            spectrogramBitmap.setPixels(
                spectrogramPixels,
                0,
                SPECTROGRAM_WIDTH,
                0,
                0,
                SPECTROGRAM_WIDTH,
                DspPipeline.VISUAL_BANDS
            )
        }
    }

    private fun pushSpectrogramColumn(bands: FloatArray) {
        synchronized(spectrogramLock) {
            val w = SPECTROGRAM_WIDTH
            val h = DspPipeline.VISUAL_BANDS
            // Shift left by 1 pixel per row
            for (y in 0 until h) {
                val rowStart = y * w
                System.arraycopy(spectrogramPixels, rowStart + 1, spectrogramPixels, rowStart, w - 1)
                val bandIdx = (h - 1 - y).coerceIn(0, bands.lastIndex)
                spectrogramPixels[rowStart + w - 1] = spectrogramColor(bands[bandIdx])
            }
            spectrogramBitmap.setPixels(spectrogramPixels, 0, w, 0, 0, w, h)
        }
    }

    private fun rebuildSpectrogramFromHistory(frames: List<AcousticFrame>) {
        synchronized(spectrogramLock) {
            val w = SPECTROGRAM_WIDTH
            val h = DspPipeline.VISUAL_BANDS
            spectrogramPixels.fill(Color.rgb(9, 11, 13))
            if (frames.isNotEmpty()) {
                for (x in 0 until w) {
                    val fIdx = ((x.toFloat() / (w - 1).coerceAtLeast(1)) * frames.lastIndex)
                        .toInt()
                        .coerceIn(0, frames.lastIndex)
                    val bands = frames[fIdx].spectrumBands
                    for (y in 0 until h) {
                        val bandIdx = (h - 1 - y).coerceIn(0, bands.lastIndex)
                        spectrogramPixels[y * w + x] = spectrogramColor(bands[bandIdx])
                    }
                }
            }
            spectrogramBitmap.setPixels(spectrogramPixels, 0, w, 0, 0, w, h)
        }
    }

    private fun updatePeakHoldFromFrames(frames: List<AcousticFrame>) {
        peakHold.fill(0f)
        for (f in frames) {
            for (i in peakHold.indices) {
                val v = f.spectrumBands.getOrElse(i) { 0f }
                if (v > peakHold[i]) peakHold[i] = v
            }
        }
    }

    private fun spectrogramColor(intensityRaw: Float): Int {
        val v = intensityRaw.coerceIn(0f, 1f)
        return when {
            v < 0.18f -> lerpRgb(9, 11, 13, 28, 36, 44, v / 0.18f)
            v < 0.42f -> lerpRgb(28, 36, 44, 168, 86, 26, (v - 0.18f) / 0.24f)
            v < 0.68f -> lerpRgb(168, 86, 26, 245, 166, 35, (v - 0.42f) / 0.26f)
            v < 0.86f -> lerpRgb(245, 166, 35, 76, 217, 139, (v - 0.68f) / 0.18f)
            else -> lerpRgb(76, 217, 139, 242, 239, 233, (v - 0.86f) / 0.14f)
        }
    }

    private fun lerpRgb(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        return Color.rgb(
            (r1 + (r2 - r1) * u).toInt(),
            (g1 + (g2 - g1) * u).toInt(),
            (b1 + (b2 - b1) * u).toInt()
        )
    }

    override fun onCleared() {
        stopTrajectoryPlayback()
        audioEngine.stop()
        signalGenerator.stop()
        super.onCleared()
    }

    companion object {
        const val SPECTROGRAM_WIDTH = 160
        const val MAX_MANIFOLD_FRAMES = 220
        const val PCA_UPDATE_INTERVAL_MS = 180L
    }
}
