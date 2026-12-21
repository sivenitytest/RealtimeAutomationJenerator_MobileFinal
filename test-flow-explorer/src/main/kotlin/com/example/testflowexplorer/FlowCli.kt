package com.example.testflowexplorer

import com.example.testflowexplorer.config.ExplorerSettings
import com.example.testflowexplorer.config.UserSettingsStore
import com.example.testflowexplorer.export.FlowOutlinePrinter
import com.example.testflowexplorer.parse.KotlinPsiEnvironment
import com.example.testflowexplorer.parse.KotlinSourceIndex
import com.example.testflowexplorer.parse.TestFlowBuilder
import java.nio.file.Path

/**
 * ./gradlew :test-flow-explorer:flowCli --args="join_signedOutUser_completesRegistrationAndSeesHome"
 */
fun main(args: Array<String>) {
  val query = args.firstOrNull()?.trim().orEmpty()
  if (query.isEmpty()) {
    println("Usage: flowCli <testNameOrFragment> [--repo=/path] [--glob=automation/src/test/kotlin]")
    return
  }
  val repoArg = args.firstOrNull { it.startsWith("--repo=") }?.substringAfter("=")
  val globArg = args.firstOrNull { it.startsWith("--glob=") }?.substringAfter("=")
  val settings = when {
    repoArg != null -> ExplorerSettings(Path.of(repoArg), globArg ?: "automation/src/test/kotlin")
    else -> UserSettingsStore.loadOrDefault().let {
      if (globArg != null) it.copy(testSourceGlob = globArg) else it
    }
  }
  KotlinPsiEnvironment().use { env ->
    val index = KotlinSourceIndex(settings, env)
    val discovered = index.discoverTests()
    if (discovered.isEmpty()) {
      error("No @Test methods found under ${settings.testSourceRoot()}")
    }
    val result = TestFlowBuilder(index).buildForQuery(query, discovered)
    println(FlowOutlinePrinter.print(result.root))
  }
}
