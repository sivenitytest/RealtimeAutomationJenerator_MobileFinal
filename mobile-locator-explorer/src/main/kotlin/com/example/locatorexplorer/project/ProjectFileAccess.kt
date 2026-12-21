package com.example.locatorexplorer.project

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.writeText

object ProjectFileAccess {

    private const val MAX_READ_BYTES = 2 * 1024 * 1024

    val ignoredDirNames: Set<String> = setOf(
        ".git",
        ".gradle",
        "build",
        "out",
        "node_modules",
        ".idea",
        "dist",
        ".cursor",
        "captures",
    )

    fun resolveUnderRoot(projectRoot: Path, relativeOrAbsolute: String): Path {
        val root = projectRoot.toAbsolutePath().normalize()
        val raw = Path.of(relativeOrAbsolute.trim())
        val resolved = if (raw.isAbsolute) raw.normalize() else root.resolve(raw).normalize()
        require(resolved.startsWith(root)) { "Path escapes project root: $relativeOrAbsolute" }
        return resolved
    }

    fun listChildren(dir: Path, projectRoot: Path): List<Path> {
        if (!dir.isDirectory()) return emptyList()
        return Files.list(dir).use { stream ->
            stream
                .filter { path ->
                    val name = path.fileName.name
                    if (path.isDirectory() && name in ignoredDirNames) return@filter false
                    if (name.startsWith(".")) return@filter false
                    true
                }
                .sorted(compareBy<Path> { !it.isDirectory() }.thenBy { it.fileName.toString().lowercase() })
                .toList()
        }
    }

    fun readTextFile(file: Path, projectRoot: Path): String {
        val root = projectRoot.toAbsolutePath().normalize()
        val normalized = file.toAbsolutePath().normalize()
        require(normalized.startsWith(root)) { "File is outside project root" }
        require(normalized.isRegularFile()) { "Not a file: $file" }
        val size = Files.size(normalized)
        require(size <= MAX_READ_BYTES) { "File too large to edit (${size / 1024} KB); open in Android Studio" }
        return normalized.readText(StandardCharsets.UTF_8)
    }

    fun writeTextFile(file: Path, projectRoot: Path, text: String): Path {
        val root = projectRoot.toAbsolutePath().normalize()
        val normalized = file.toAbsolutePath().normalize()
        require(normalized.startsWith(root)) { "File is outside project root" }
        if (normalized.exists() && normalized.isRegularFile()) {
            backupBeforeSave(normalized, projectRoot)
        }
        Files.createDirectories(normalized.parent)
        normalized.writeText(text, StandardCharsets.UTF_8)
        return normalized
    }

  /** Reload on-disk contents — user discards unsaved buffer edits. */
    fun lastBackupFor(file: Path, projectRoot: Path): Path? {
        val rel = file.toAbsolutePath().normalize().relativeTo(projectRoot.toAbsolutePath().normalize())
        val dir = backupDir(projectRoot).resolve(rel.parent?.toString().orEmpty().ifBlank { "." })
        if (!dir.exists()) return null
        return Files.list(dir).use { stream ->
            stream
                .filter { it.fileName.toString().startsWith(rel.fileName.toString() + ".") }
                .max(compareBy { it.fileName.toString() })
                .orElse(null)
        }
    }

    fun restoreFromBackup(file: Path, projectRoot: Path): String {
        val backup = lastBackupFor(file, projectRoot)
            ?: error("No backup found for ${file.fileName} — save at least once before revert from backup")
        val text = backup.readText(StandardCharsets.UTF_8)
        writeTextFile(file, projectRoot, text)
        return text
    }

    private fun backupBeforeSave(file: Path, projectRoot: Path) {
        if (!file.exists()) return
        val rel = file.toAbsolutePath().normalize().relativeTo(projectRoot.toAbsolutePath().normalize())
        val stamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now()).replace(":", "-")
        val target = backupDir(projectRoot)
            .resolve(rel.parent?.toString().orEmpty().ifBlank { "." })
            .resolve("${rel.fileName}.$stamp.bak")
        target.parent.createDirectories()
        Files.copy(file, target)
    }

    private fun backupDir(projectRoot: Path): Path =
        Path.of(System.getProperty("user.home"), ".locator-explorer", "file-backups", projectRoot.fileName.toString())
}