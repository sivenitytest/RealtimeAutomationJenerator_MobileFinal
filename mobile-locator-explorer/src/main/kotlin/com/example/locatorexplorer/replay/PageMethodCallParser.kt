package com.example.locatorexplorer.replay

/** `LandingPage(driver).tapSignIn()` with no-arg or ignored-arg call site. */
data class ParsedPageMethodCall(
    val pageClass: String,
    val methodName: String,
    val argsInside: String,
)

object PageMethodCallParser {

    private val directCall =
        Regex("""(\w+Page)\s*\(\s*driver\s*\)\s*\.\s*(\w+)\s*\(\s*([^)]*)\s*\)""")

    /**
     * First page call on a non-comment line. Selection must be a single call or start with one.
     */
    fun parsePrimary(selection: String): ParsedPageMethodCall? {
        for (line in selection.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isBlank() || trimmed.startsWith("//")) continue
            val match = directCall.find(trimmed) ?: continue
            return ParsedPageMethodCall(
                pageClass = match.groupValues[1],
                methodName = match.groupValues[2],
                argsInside = match.groupValues[3].trim(),
            )
        }
        return null
    }
}