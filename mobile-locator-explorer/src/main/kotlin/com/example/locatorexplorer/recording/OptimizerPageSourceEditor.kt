package com.example.locatorexplorer.recording

/** Insert or replace methods on optimizer PAGE_FILE sources. */
object OptimizerPageSourceEditor {

    fun appendOrReplaceMethod(
        pageSource: String,
        methodName: String,
        body: String,
        framework: com.example.locatorexplorer.project.FrameworkExportProfile? = null,
        index: com.example.locatorexplorer.project.ProjectKotlinIndex? = null,
    ): String {
        var text = removeAllMethods(pageSource, methodName)
        text = insertMethodBeforeClassEnd(text, methodName, body)
        if (framework != null && index != null && OptimizerPageStructureRepair.hasStructuralIssues(text)) {
            text = OptimizerPageStructureRepair.repairIfNeeded(text, framework, index).first
        }
        return text
    }

    fun removeMethod(source: String, methodName: String): String = removeAllMethods(source, methodName)

    fun removeAllMethods(source: String, methodName: String): String {
        var text = source
        val escaped = Regex.escape(methodName)
        val regex = Regex("""fun\s+$escaped\s*\([^)]*\)\s*\{""")
        while (true) {
            val match = regex.find(text) ?: break
            val openBrace = match.range.last
            val closeBrace = KotlinSourceBodyExtractor.indexOfMatchingBrace(text, openBrace) ?: break
            text = text.removeRange(match.range.first, closeBrace + 1)
                .replace(Regex("""\n{3,}"""), "\n\n")
        }
        return text
    }

    fun insertMethodBeforeClassEnd(source: String, methodName: String, body: String): String {
        val classIdx = source.indexOf("class ")
        if (classIdx < 0) return source
        val open = source.indexOf('{', classIdx)
        if (open < 0) return source
        val close = KotlinSourceBodyExtractor.indexOfMatchingBrace(source, open) ?: return source
        val hasSendKeys = body.contains("sendKeys")
        val methodBlock = buildString {
            appendLine()
            val param = if (hasSendKeys) RecordedBlockLift.sendKeysParameterName(methodName) else null
            if (param != null) {
                appendLine("    fun $methodName($param: String) {")
            } else {
                appendLine("    fun $methodName() {")
            }
            body.lineSequence().forEach { line ->
                if (line.isNotBlank()) appendLine(line)
            }
            appendLine("    }")
        }
        return source.substring(0, close) + methodBlock + source.substring(close)
    }
}