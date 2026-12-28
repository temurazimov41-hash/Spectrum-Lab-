package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.AnalysisConfig
import com.example.audio.AudioSourceMetadata
import com.example.audio.WindowType
import com.example.data.ExperimentRepository
import com.example.data.SonicDatabase
import com.example.dsp.DspPipeline
import com.example.math.AcousticEventMarker
import com.example.math.AcousticModelExporter
import com.example.math.AcousticModelImporter
import com.example.math.ModelExportFormat
import com.example.math.PcaEngine
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelRoundTripAndArchiveTest {

    private lateinit var db: SonicDatabase
    private lateinit var repository: ExperimentRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, SonicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ExperimentRepository(db.experimentDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun jsonModelExportAndImportRoundTripPreservesData() {
        val sampleRate = 44100
        val fftSize = 1024
        val config = AnalysisConfig(sampleRate, fftSize, 0.5f, WindowType.HANN)
        val pipeline = DspPipeline(config)
        val frames = listOf(220.0, 440.0, 880.0, 1760.0, 330.0, 660.0).mapIndexed { idx, hz ->
            pipeline.processFrame(
                FloatArray(fftSize) { i -> (0.55 * sin(2.0 * PI * hz * i / sampleRate)).toFloat() },
                idx,
                idx * 40L
            )
        }
        val manifold = PcaEngine.computeManifold(frames, version = 1L, clusterCount = 2)
        val meta = AudioSourceMetadata("MICROPHONE", "RoundTripProbe", sampleRate, 1, 200L)
        val markers = listOf(
            AcousticEventMarker(1L, 40L, "Tone A"),
            AcousticEventMarker(2L, 120L, "Tone B")
        )

        val json = AcousticModelExporter.export(
            format = ModelExportFormat.JSON,
            title = "RoundTrip Model",
            notes = "Robolectric JSON test",
            metadata = meta,
            config = config,
            frames = frames,
            manifold = manifold,
            includeFrameVectors = true,
            splOffsetDb = 94f,
            markers = markers
        )

        val parsed = AcousticModelImporter.parseJson(json)
        assertTrue("Expected valid JSON import, got ${parsed.exceptionOrNull()}", parsed.isSuccess)
        val imported = parsed.getOrThrow()

        assertEquals("RoundTrip Model", imported.title)
        assertEquals(frames.size, imported.frames.size)
        assertEquals(2, imported.markers.size)
        assertEquals("Tone A", imported.markers[0].label)
        assertEquals(fftSize, imported.config.fftSize)
        assertEquals(frames[1].spectralCentroidHz, imported.frames[1].spectralCentroidHz, 1.5f)
        assertEquals(frames[1].mfcc[0], imported.frames[1].mfcc[0], 0.05f)
    }

    @Test
    fun jsonImporterRejectsInvalidSchemaAndMissingFrames() {
        val wrongSchema = AcousticModelImporter.parseJson("""{"schema":"other_app","frames":[]}""")
        assertTrue(wrongSchema.isFailure)

        val emptyFrames = AcousticModelImporter.parseJson(
            """{"schema":"sonic_manifold_acoustic_model","title":"Empty","acquisition":{},"frames":[]}"""
        )
        assertTrue(emptyFrames.isFailure)
    }

    @Test
    fun roomRepositorySavesLoadsExportsAndDeletesExperiment() = runTest {
        val sampleRate = 44100
        val fftSize = 1024
        val config = AnalysisConfig(sampleRate, fftSize, 0.5f, WindowType.BLACKMAN)
        val pipeline = DspPipeline(config)
        val frames = listOf(300.0, 600.0, 900.0, 1200.0).mapIndexed { idx, hz ->
            pipeline.processFrame(
                FloatArray(fftSize) { i -> (0.5 * sin(2.0 * PI * hz * i / sampleRate)).toFloat() },
                idx,
                idx * 30L
            )
        }
        val manifold = PcaEngine.computeManifold(frames, version = 3L, clusterCount = 2)
        val meta = AudioSourceMetadata("WAV", "sweep_test.wav", sampleRate, 1, 120L)

        val id = repository.saveSession(
            title = "Archive Sweep Test",
            notes = "Stored in Room",
            metadata = meta,
            config = config,
            frames = frames,
            manifold = manifold
        )
        assertTrue(id > 0L)

        val loaded = repository.loadExperimentFrames(id)
        assertNotNull(loaded)
        assertEquals("Archive Sweep Test", loaded!!.first.title)
        assertEquals(4, loaded.second.size)

        val pyExport = repository.buildModelExport(id, ModelExportFormat.PYTHON, includeFrameVectors = true)
        assertNotNull(pyExport)
        assertTrue(pyExport!!.first.endsWith(".py"))
        assertTrue(pyExport.second.contains("BASIS_W"))

        val txtExport = repository.buildModelExport(id, ModelExportFormat.TXT, includeFrameVectors = true)
        assertNotNull(txtExport)
        assertTrue(txtExport!!.first.endsWith(".txt"))
        assertTrue(txtExport.second.contains("Archive Sweep Test"))

        repository.deleteExperiment(id)
        val afterDelete = repository.loadExperimentFrames(id)
        assertEquals(null, afterDelete)
    }
}
