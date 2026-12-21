package com.example.locatorexplorer.project

/**
 * Reports page method calls that are not present in the analyzed project index.
 */
object PageMethodIndexValidator {

    private val pageCallPattern = Regex("""(\w+Page)\(driver\)\.(\w+)\s*\(""")
    private val pageValCallPattern = Regex("""(\w+Page)\([^)]*\)\.(\w+)\s*\(""")

    fun unresolvedCalls(code: String, index: ProjectKotlinIndex): List<String> {
        if (code.isBlank()) return emptyList()
        val methodsByPage = index.methods
            .filter { it.isPublic && it.className.endsWith("Page") }
            .groupBy { it.className }
        val unresolved = mutableListOf<String>()
        for (pattern in listOf(pageCallPattern, pageValCallPattern)) {
            pattern.findAll(code).forEach { match ->
                val page = match.groupValues[1]
                val called = match.groupValues[2]
                val exists = methodsByPage[page]?.any { it.methodName == called } == true
                if (!exists) {
                    unresolved += "$page.$called()"
                }
            }
        }
        return unresolved.distinct()
    }
}