package com.example.testflowexplorer.parse

import com.example.testflowexplorer.config.ExplorerSettings
import com.example.testflowexplorer.config.UserSettingsStore
import com.example.testflowexplorer.model.FlowNodeKind
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

class JoinTestFlowTest {

    @Test
    fun joinTest_hasFourMainStepsAndAssertions() {
        val root = UserSettingsStore.defaultRepositoryRoot()
        val settings = ExplorerSettings(root)
        KotlinPsiEnvironment().use { env ->
            val index = KotlinSourceIndex(settings, env)
            val discovered = index.discoverTests()
            assertTrue(discovered.any { it.methodName.contains("join_signedOut") })
            val result = TestFlowBuilder(index).buildForQuery(
                "join_signedOutUser_completesRegistrationAndSeesHome",
                discovered,
            )
            val mainSteps = result.root.children.filter { it.kind == FlowNodeKind.MAIN_STEP }
            assertTrue(mainSteps.size >= 4)
            val flat = flatten(result.root)
            assertTrue(flat.any { it.kind == FlowNodeKind.ASSERTION })
            assertTrue(flat.any { it.title.contains("LandingPage") })
        }
    }

    private fun flatten(node: com.example.testflowexplorer.model.FlowNode): List<com.example.testflowexplorer.model.FlowNode> =
        listOf(node) + node.children.flatMap { flatten(it) }
}
