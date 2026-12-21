package com.example.locatorexplorer.project

/**
 * Fixes invented page calls (e.g. tapBookTab) to indexed methods (e.g. openBookTab).
 */
object PageMethodCallValidator {

    private val pageCallPattern = Regex("""(\w+Page)\(driver\)\.(\w+)\s*\(([^)]*)\)""")

    fun alignPageMethodCalls(
        code: String,
        index: ProjectKotlinIndex?,
        kotlinFile: String = "",
    ): String {
        if (index == null || code.isBlank()) return code
        val methodsByPage = index.methods
            .filter { it.isPublic && it.className.endsWith("Page") }
            .groupBy { it.className }
        return pageCallPattern.replace(code) { match ->
            val page = match.groupValues[1]
            val called = match.groupValues[2]
            val argsInside = match.groupValues[3].trim()
            val pageMethods = methodsByPage[page].orEmpty()
            val indexed = pageMethods.firstOrNull { it.methodName == called }
            if (indexed != null) {
                if (indexed.parameterNames.isNotEmpty() && argsInside.isEmpty()) {
                    return@replace PageMethodArgumentResolver.formatCall(indexed, kotlinFile = kotlinFile)
                }
                if (indexed.parameterNames.isNotEmpty() &&
                    argsInside.split(",").size < indexed.parameterNames.size
                ) {
                    return@replace PageMethodArgumentResolver.formatCall(indexed, kotlinFile = kotlinFile)
                }
                return@replace match.value
            }
            val replacementMethod = findReplacement(page, called, pageMethods)
            if (replacementMethod != null) {
                val method = pageMethods.first { it.methodName == replacementMethod }
                PageMethodArgumentResolver.formatCall(method, kotlinFile = kotlinFile)
            } else {
                match.value
            }
        }
    }

    internal fun findReplacement(
        page: String,
        inventedName: String,
        pageMethods: List<IndexedMethod>,
    ): String? {
        if (pageMethods.isEmpty()) return null
        val inventedStem = actionStem(inventedName)
        if (inventedStem.isBlank()) return null

        pageMethods
            .filter { it.callsClick || it.methodName.startsWith("open", ignoreCase = true) }
            .firstOrNull { actionStem(it.methodName) == inventedStem }
            ?.let { return it.methodName }

        val best = pageMethods
            .filter { it.callsClick }
            .maxByOrNull { scoreStemSimilarity(inventedStem, actionStem(it.methodName)) }
        return best?.methodName?.takeIf {
            scoreStemSimilarity(inventedStem, actionStem(best.methodName)) >= 4
        }
    }

    internal fun actionStem(methodName: String): String =
        methodName.replaceFirst(
            Regex("""^(tap|open|select|click|navigateTo|goTo)""", RegexOption.IGNORE_CASE),
            "",
        ).lowercase()

    private fun scoreStemSimilarity(a: String, b: String): Int {
        if (a == b) return 10
        if (a.contains(b) || b.contains(a)) return 6
        val aTokens = camelTokens(a)
        val bTokens = camelTokens(b)
        return aTokens.intersect(bTokens).size * 2
    }

    private fun camelTokens(name: String): Set<String> =
        name
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .lowercase()
            .split(Regex("""\W+"""))
            .filter { it.length > 1 }
            .toSet()
}