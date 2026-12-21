package com.example.locatorexplorer.recording

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files

class RecordingFileStoreTest {

    @Test
    fun roundTrip_sessionJson() {
        val session = RecordingSession(
            name = "join_flow",
            appPackage = "com.example.app",
            appIdPrefix = "com.example.app",
        )
        session.steps.add(
            RecordedStep(
                index = 1,
                action = RecordedActionType.CLICK,
                elementLabel = "Submit",
                locatorSnippet = """AppiumBy.id("com.example.app:id/submit")""",
                locatorUnique = true,
                activity = ".MainActivity",
            ),
        )
        val dir = Files.createTempDirectory("recording-test")
        val path = RecordingFileStore.save(session, dir)
        val loaded = RecordingFileStore.load(path)
        assertEquals("join_flow", loaded.name)
        assertEquals(1, loaded.steps.size)
        assertEquals(RecordedActionType.CLICK, loaded.steps[0].action)
    }
}
