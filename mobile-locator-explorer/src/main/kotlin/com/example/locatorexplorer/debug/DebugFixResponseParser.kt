package com.example.locatorexplorer.debug

import com.example.locatorexplorer.recording.FlowOptimizerResponseParser

/** Parses structured multi-file debug fix output from the project agent. */
object DebugFixResponseParser {

    enum class FileKind { TEST, PAGE, UTIL, OTHER }

    data class ProposedFileChange(
        val relativePath: String,
        val kind: FileKind,
        val summary: String,
        val source: String,
    )

    data class Parsed(
        val summary: String,
        val files: List<ProposedFileChange>,
    )

    fun parse(raw: String): Parsed {
        val summary = extractSummary(raw)
        val markerFiles = parseProposedFileMarkers(raw)
        val markdownFiles = if (markerFiles.isEmpty()) parseMarkdownFileHeaders(raw) else emptyList()
        val files = (markerFiles + markdownFiles).distinctBy { it.relativePath }
        return Parsed(summary = summary, files = files)
    }

    fun hasProposals(raw: String): Boolean = parse(raw).files.isNotEmpty()

    private fun extractSummary(raw: String): String {
        val marker = "---DEBUG_SUMMARY---"
        val start = raw.indexOf(marker)
        if (start < 0) return ""
        val contentStart = start + marker.length
        val end = raw.indexOf("---PROPOSED_FILE:", contentStart).let { if (it < 0) raw.length else it }
        return raw.substring(contentStart, end).trim()
    }

    private fun parseProposedFileMarkers(raw: String): List<ProposedFileChange> {
        val fileMarker = Regex("""---PROPOSED_FILE:\s*([^\n-]+?)\s*---""", RegexOption.IGNORE_CASE)
        val markers = fileMarker.findAll(raw).toList()
        if (markers.isEmpty()) return emptyList()
        val result = mutableListOf<ProposedFileChange>()
        markers.forEachIndexed { i, match ->
            val path = normalizePath(match.groupValues[1])
            if (path.isBlank()) return@forEachIndexed
            val chunkStart = match.range.last + 1
            val chunkEnd = markers.getOrNull(i + 1)?.range?.first ?: raw.length
            val chunk = raw.substring(chunkStart, chunkEnd)
            val kind = parseKind(chunk)
            val summary = parseSummaryLine(chunk)
            val source = FlowOptimizerResponseParser.extractKotlin(chunk)
            if (source.isNotBlank()) {
                result += ProposedFileChange(path, kind, summary, source)
            }
        }
        return result
    }

    private fun parseMarkdownFileHeaders(raw: String): List<ProposedFileChange> {
        val header = Regex("""###\s*File:\s*(`?)([^\n`]+)\1""", RegexOption.IGNORE_CASE)
        val markers = header.findAll(raw).toList()
        if (markers.isEmpty()) return emptyList()
        val result = mutableListOf<ProposedFileChange>()
        markers.forEachIndexed { i, match ->
            val path = normalizePath(match.groupValues[2])
            val chunkStart = match.range.last + 1
            val chunkEnd = markers.getOrNull(i + 1)?.range?.first ?: raw.length
            val chunk = raw.substring(chunkStart, chunkEnd)
            val source = FlowOptimizerResponseParser.extractKotlin(chunk)
            if (source.isNotBlank()) {
                val kind = inferKind(path, source)
                result += ProposedFileChange(path, kind, "", source)
            }
        }
        return result
    }

    private fun parseKind(chunk: String): FileKind {
        val line = chunk.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("KIND:", ignoreCase = true) }
            ?: return FileKind.OTHER
        return when (line.substringAfter(':').trim().uppercase()) {
            "TEST" -> FileKind.TEST
            "PAGE" -> FileKind.PAGE
            "UTIL" -> FileKind.UTIL
            else -> FileKind.OTHER
        }
    }

    private fun parseSummaryLine(chunk: String): String =
        chunk.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("SUMMARY:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            .orEmpty()

    private fun inferKind(path: String, source: String): FileKind = when {
        path.contains("/pages/", ignoreCase = true) || source.contains("Page(") -> FileKind.PAGE
        path.contains("/test", ignoreCase = true) || source.contains("@Test") || source.contains("BaseTest") -> FileKind.TEST
        path.contains("/utils/", ignoreCase = true) -> FileKind.UTIL
        else -> FileKind.OTHER
    }

    private fun normalizePath(raw: String): String =
        raw.trim()
            .removePrefix("/")
            .replace('\\', '/')
            .trim('`', '"', '\'')
}