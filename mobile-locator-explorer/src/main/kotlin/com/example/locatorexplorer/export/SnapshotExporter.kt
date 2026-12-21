package com.example.locatorexplorer.export

import com.example.locatorexplorer.capture.ScreenCapture
import com.example.locatorexplorer.model.UiElement
import java.nio.file.Files
import java.nio.file.Path
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.io.path.writeText

class SnapshotExporter {

    private val timestampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
        .withZone(ZoneId.systemDefault())

    fun export(
        outputDir: Path,
        screenLabel: String,
        capture: ScreenCapture,
        elements: List<UiElement>,
    ): ExportedSnapshot {
        Files.createDirectories(outputDir)
        val safeLabel = screenLabel.ifBlank { "screen" }
            .replace(Regex("""[^\w\-]+"""), "_")
            .trim('_')
        val ts = timestampFormatter.format(capture.capturedAt)
        val baseName = "${safeLabel}_$ts"

        val xmlPath = outputDir.resolve("$baseName.xml")
        val csvPath = outputDir.resolve("$baseName.csv")
        val jsonPath = outputDir.resolve("$baseName.json")

        xmlPath.writeText(capture.pageSourceXml)

        val csv = buildString {
            appendLine("nodePath,resourceId,text,contentDesc,className,clickable,enabled,bestLocator")
            for (el in elements) {
                val best = el.bestLocator()?.snippet.orEmpty()
                appendLine(
                    listOf(
                        csvEscape(el.nodePath),
                        csvEscape(el.resourceId),
                        csvEscape(el.text),
                        csvEscape(el.contentDesc),
                        csvEscape(el.className),
                        el.clickable,
                        el.enabled,
                        csvEscape(best),
                    ).joinToString(","),
                )
            }
        }
        csvPath.writeText(csv)

        val json = buildString {
            appendLine("[")
            elements.forEachIndexed { index, el ->
                val best = el.bestLocator()?.snippet.orEmpty()
                append("  {")
                append(""""nodePath":${jsonStr(el.nodePath)},""")
                append(""""resourceId":${jsonStr(el.resourceId)},""")
                append(""""text":${jsonStr(el.text)},""")
                append(""""contentDesc":${jsonStr(el.contentDesc)},""")
                append(""""className":${jsonStr(el.className)},""")
                append(""""clickable":${el.clickable},""")
                append(""""bestLocator":${jsonStr(best)}""")
                append("}")
                if (index < elements.lastIndex) appendLine(",") else appendLine()
            }
            appendLine("]")
        }
        jsonPath.writeText(json)

        capture.screenshotPng?.let { png ->
            val pngPath = outputDir.resolve("$baseName.png")
            Files.write(pngPath, png)
        }

        return ExportedSnapshot(baseName, xmlPath, csvPath, jsonPath)
    }

    private fun csvEscape(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n')
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuote) "\"$escaped\"" else escaped
    }

    private fun jsonStr(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}

data class ExportedSnapshot(
    val baseName: String,
    val xml: Path,
    val csv: Path,
    val json: Path,
)
