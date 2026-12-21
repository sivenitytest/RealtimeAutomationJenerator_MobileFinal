package com.example.testflowexplorer.config

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.outputStream

object UserSettingsStore {

    private val settingsPath: Path =
        Path.of(System.getProperty("user.home"), ".test-flow-explorer", "settings.properties")

    fun loadOrNull(): ExplorerSettings? {
        if (!settingsPath.exists()) return null
        val properties = Properties()
        settingsPath.inputStream().use { properties.load(it) }
        val root = properties.getProperty("repository.root", "").trim()
        if (root.isEmpty()) return null
        return ExplorerSettings(
            repositoryRoot = Path.of(root),
            testSourceGlob = properties.getProperty("test.source.glob", "automation/src/test/kotlin"),
        )
    }

    fun defaultRepositoryRoot(): Path {
        val env = System.getenv("TEST_FLOW_REPO_ROOT")?.trim().orEmpty()
        if (env.isNotEmpty()) return Path.of(env)
        val prop = System.getProperty("test.flow.repo.root")?.trim().orEmpty()
        if (prop.isNotEmpty()) return Path.of(prop)
        val cwd = Path.of(System.getProperty("user.dir"))
        return if (cwd.fileName.toString() == "test-flow-explorer") cwd.parent else cwd
    }

    fun loadOrDefault(): ExplorerSettings =
        loadOrNull() ?: ExplorerSettings(repositoryRoot = defaultRepositoryRoot())

    fun save(settings: ExplorerSettings) {
        Files.createDirectories(settingsPath.parent)
        val properties = Properties().apply {
            setProperty("repository.root", settings.repositoryRoot.toString())
            setProperty("test.source.glob", settings.testSourceGlob)
        }
        settingsPath.outputStream().use { properties.store(it, "Test Flow Explorer settings") }
    }

    fun settingsFilePath(): Path = settingsPath
}
