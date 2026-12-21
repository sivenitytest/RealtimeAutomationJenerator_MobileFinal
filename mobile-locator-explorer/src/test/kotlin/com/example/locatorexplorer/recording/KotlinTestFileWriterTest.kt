package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import kotlin.io.path.createTempDirectory

class KotlinTestFileWriterTest {

    @Test
    fun saveTest_writesFullGeneratedClass() {
        val dir = createTempDirectory("tests")
        val editor = KotlinTestExporter.export(
            session = RecordingSession(
                name = "room_flow",
                appPackage = "com.app",
                appIdPrefix = "com.app",
            ),
            className = "RoomFlow",
            framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
        )
        val result = KotlinTestFileWriter.saveTest(
            directory = dir,
            testClassName = "RoomFlow",
            editorKotlin = editor,
            framework = FrameworkExportProfile.SAMPLE_MYAPPLICATION,
            index = null,
            recordingLabel = "room_flow",
        )
        assertEquals("RoomFlow", result.className)
        assertTrue(Files.exists(result.file))
        val text = Files.readString(result.file)
        assertTrue(text.contains("class RoomFlow"))
        assertTrue(text.contains(": BaseTest"))
    }
}