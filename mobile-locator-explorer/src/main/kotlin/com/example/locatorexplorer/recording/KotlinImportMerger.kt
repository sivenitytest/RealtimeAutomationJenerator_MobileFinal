package com.example.locatorexplorer.recording

/**
 * Adds missing `import` lines to a Kotlin test source and strips legacy `// import` hints from step blocks.
 */
object KotlinImportMerger {

    private val importHintLine = Regex("""^\s*// import ([\w.]+)\s*$""")
    private val packageLine = Regex("""^\s*package\s+([\w.]+)\s*$""", RegexOption.MULTILINE)
    private val importLine = Regex("""^\s*import\s+[\w.]+\s*$""", RegexOption.MULTILINE)

    fun stripImportHintComments(block: String): String =
        block.lineSequence()
            .filterNot { importHintLine.matches(it) }
            .joinToString("\n")

    fun parseImportHints(block: String): Set<String> =
        block.lineSequence()
            .mapNotNull { line -> importHintLine.find(line)?.groupValues?.get(1) }
            .toSet()

    fun mergeMissingImports(source: String, fqns: Collection<String>): String =
        mergeMissingImportsWithShift(source, fqns).text

    data class MergeResult(
        val text: String,
        val insertAtChar: Int,
        val addedChars: Int,
    ) {
        fun adjustOffset(offset: Int): Int =
            if (offset >= insertAtChar) offset + addedChars else offset
    }

    fun mergeMissingImportsWithShift(source: String, fqns: Collection<String>): MergeResult {
        val missing = fqns
            .map { it.trim() }
            .filter { it.isNotBlank() && !hasImport(source, it) }
            .distinct()
            .sorted()
        if (missing.isEmpty()) return MergeResult(source, source.length, 0)

        val insertAt = resolveInsertOffset(source)
        val block = missing.joinToString(separator = "\n", postfix = "\n") { "import $it" }
        val merged = source.substring(0, insertAt) + block + source.substring(insertAt)
        return MergeResult(merged, insertAt, block.length)
    }

    private fun resolveInsertOffset(source: String): Int {
        val lastImport = importLine.findAll(source).lastOrNull()
        if (lastImport != null) {
            val after = lastImport.range.last + 1
            return if (after < source.length && source[after] == '\n') after + 1 else after
        }
        val pkg = packageLine.find(source)?.groupValues?.get(1) ?: return 0
        val pkgTag = "package $pkg"
        val pkgStart = source.indexOf(pkgTag)
        if (pkgStart < 0) return 0
        val lineEnd = source.indexOf('\n', pkgStart)
        return if (lineEnd < 0) source.length else lineEnd + 1
    }

    private fun hasImport(source: String, fqn: String): Boolean {
        val escaped = Regex.escape(fqn)
        return Regex("""^\s*import\s+$escaped\s*$""", RegexOption.MULTILINE).containsMatchIn(source)
    }
}