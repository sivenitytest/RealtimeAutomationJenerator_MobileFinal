package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.RecordedActionType
import com.example.locatorexplorer.recording.RecordedStep
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Path
import kotlin.io.path.exists

class StepReuseResolverTest {

    @Test
    fun resolve_clickSubmit_reusesTapJoinWhenIndexed() {
        val root = Path.of(System.getProperty("user.dir"))
        if (!root.resolve("automation").exists()) return
        val index = ProjectIndexAnalyzer.analyze(root)
        val step = RecordedStep(
            index = 1,
            action = RecordedActionType.CLICK,
            elementLabel = "Join",
            locatorSnippet = """AppiumBy.id("com.foo:id/join_submit_button")""",
        )
        val plan = StepReuseResolver.resolve(step, index, "com.foo", "com.foo")
        assertEquals(StepReuseKind.PAGE_METHOD, plan.kind)
        assertTrue(plan.kotlinLine.contains("JoinFormPage"))
        assertTrue(plan.kotlinLine.contains("tapJoin"))
    }

    private fun assertTrue(condition: Boolean) {
        org.junit.Assert.assertTrue(condition)
    }
}