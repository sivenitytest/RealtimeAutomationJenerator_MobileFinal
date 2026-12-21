package com.example.locatorexplorer.recording

/** Parses structured Optimizer model output. */
object FlowOptimizerResponseParser {

    data class ProposedPage(
        val className: String,
        val source: String,
    )

    data class Parsed(
        val plan: String,
        val optimizedTest: String,
        val pages: List<ProposedPage>,
    )

    fun parse(raw: String): Parsed {
        val plan = section(raw, "---PLAN---", "---OPTIMIZED_TEST---").trim()
        val testBlock = section(raw, "---OPTIMIZED_TEST---", "---PAGE_FILE:").trim()
            .ifBlank { section(raw, "---OPTIMIZED_TEST---", null).trim() }
        val optimizedTest = extractKotlin(testBlock)

        val pages = mutableListOf<ProposedPage>()
        val pageMarker = Regex("""---PAGE_FILE:\s*(\w+)\s*---""")
        val markers = pageMarker.findAll(raw).toList()
        markers.forEachIndexed { i, match ->
            val name = match.groupValues[1]
            val start = match.range.last + 1
            val end = markers.getOrNull(i + 1)?.range?.first ?: raw.length
            val chunk = raw.substring(start, end)
            val source = extractKotlin(chunk)
            if (source.isNotBlank()) {
                pages += ProposedPage(className = name.removeSuffix(".kt"), source = source)
            }
        }
        val finalPages = if (pages.size < 2) {
            splitPagesFromCommentHeaders(pages, raw)
        } else {
            pages
        }
        if (optimizedTest.isBlank() && finalPages.isEmpty()) {
            val fallback = extractKotlin(raw)
            if (fallback.contains("@Test") || fallback.contains("class ")) {
                return Parsed(plan = plan.ifBlank { "(no plan section)" }, optimizedTest = fallback, pages = finalPages)
            }
        }
        return Parsed(plan = plan, optimizedTest = optimizedTest, pages = finalPages)
    }

    private val COMMENT_PAGE_HEADER =
        Regex("""(?m)^// ---\s*(\w+)\.kt\s*---\s*$""")

    /**
     * Model sometimes emits multiple pages in one block with `// --- FooPage.kt ---` headers.
     */
    internal fun splitPagesFromCommentHeaders(
        pages: List<ProposedPage>,
        raw: String,
    ): List<ProposedPage> {
        if (pages.size >= 2) return pages
        val blob = when {
            pages.size == 1 -> pages[0].source
            else -> {
                val afterTest = section(raw, "---OPTIMIZED_TEST---", null).trim()
                afterTest.ifBlank { raw }
            }
        }
        val matches = COMMENT_PAGE_HEADER.findAll(blob).toList()
        if (matches.size < 2) return pages
        return matches.mapIndexed { i, match ->
            val name = match.groupValues[1]
            val start = match.range.last + 1
            val end = matches.getOrNull(i + 1)?.range?.first ?: blob.length
            val chunk = blob.substring(start, end).trim()
            val source = extractKotlin(chunk).ifBlank { chunk }
            ProposedPage(className = name, source = source)
        }
    }

    private fun section(text: String, startMarker: String, endMarker: String?): String {
        val startIdx = text.indexOf(startMarker)
        if (startIdx < 0) return ""
        val contentStart = startIdx + startMarker.length
        if (endMarker == null) return text.substring(contentStart)
        val endIdx = text.indexOf(endMarker, contentStart)
        return if (endIdx < 0) text.substring(contentStart) else text.substring(contentStart, endIdx)
    }

    fun extractKotlin(block: String): String {
        val fenced = Regex("""```(?:kotlin)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
            .findAll(block)
            .map { it.groupValues[1].trim() }
            .maxByOrNull { it.length }
        if (!fenced.isNullOrBlank()) return fenced
        return block.trim()
    }
}