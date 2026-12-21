package com.example.locatorexplorer.recording

/**
 * Lifts executable Kotlin from recorded optimizer selection blocks without rewriting locators.
 */
object RecordedBlockLift {

    private val stripCommentPrefixes = listOf(
        "// Step",
        "// Reuses",
        "// import",
        "// WARNING",
        "// Locator fallbacks",
    )

    fun isIndexedPageCallOnly(block: String): Boolean {
        val lines = meaningfulLines(block)
        if (lines.isEmpty()) return false
        return lines.all { line ->
            Regex("""\w+Page\s*\(\s*driver\s*\)\.\w+\s*\(\s*[^)]*\)""").containsMatchIn(line) &&
                !line.contains("run {")
        }
    }

    fun isDriverUtilityOnly(block: String): Boolean {
        val t = block.lowercase()
        return t.contains("hidekeyboard") ||
            (t.contains("presskey") && t.contains("back"))
    }

    private val hoistValOpen = Regex("""(?m)^\s*val\s+(byOptions\d+)\s*=\s*listOf\s*\(""")

    /**
     * Lifts a step block into page-method body text and inlines any `val byOptionsN = listOf(...)` hoists
     * from the block prefix so page code does not rely on test-scoped hoists.
     */
    fun preparePageMethodBody(
        block: String,
        methodName: String,
        loopHoists: Map<String, String> = emptyMap(),
    ): String {
        val hoists = extractHoistDeclarations(block) + loopHoistsForBlock(block, loopHoists)
        var body = liftBlockBody(block)
        body = attachMissingHoists(body, hoists)
        body = unwrapRunPreservingLeadingHoists(body)
        return body
    }

    /** Prepends `val byOptionsN = listOf(...)` for references that appear only in the run body. */
    fun embedReferencedHoists(block: String, loopHoists: Map<String, String>): String {
        if (loopHoists.isEmpty()) return block
        val merged = loopHoistsForBlock(block, loopHoists)
        if (merged.isEmpty()) return block
        val prepend = merged.values.joinToString("\n")
        return prepend + "\n" + block
    }

    private fun loopHoistsForBlock(block: String, loopHoists: Map<String, String>): Map<String, String> {
        if (loopHoists.isEmpty()) return emptyMap()
        val referenced = Regex("""\b(byOptions\d+)\b""").findAll(block).map { it.groupValues[1] }.toSet()
        val inBlock = extractHoistDeclarations(block).keys
        return loopHoists.filterKeys { it in referenced && it !in inBlock }
    }

    fun liftBlockBody(block: String): String {
        val lines = block.lineSequence()
            .map { it.trimEnd() }
            .filter { line ->
                val t = line.trim()
                if (t.isBlank()) return@filter false
                if (t.startsWith("AutomationLog.")) return@filter false
                stripCommentPrefixes.none { t.startsWith(it) }
            }
            .toList()
        return reindentTo(lines, targetIndent = 8).trimEnd()
    }

    fun parameterizeSendKeys(body: String, methodName: String): String {
        if (!body.contains("sendKeys")) return body
        val param = sendKeysParameterName(methodName) ?: return body
        var out = body.replace(Regex("""\.sendKeys\(\s*"([^"]*)"\s*\)"""), ".sendKeys($param)")
        out = out.replace(Regex("""\.sendKeys\(\s*validationCase\.(\w+)\s*\)"""), ".sendKeys($param)")
        out = out.replace(Regex("""\.sendKeys\(\s*text\s*\)"""), ".sendKeys($param)")
        return out
    }

    fun sendKeysParameterName(methodName: String): String? {
        if (!methodName.startsWith("enter", ignoreCase = true)) return null
        val tail = methodName.removePrefix("enter")
        return when {
            tail.equals("MemberNumber", ignoreCase = true) -> "memberNumber"
            tail.equals("FirstName", ignoreCase = true) -> "firstName"
            tail.equals("LastName", ignoreCase = true) -> "lastName"
            tail.isBlank() -> null
            else -> tail.replaceFirstChar { it.lowercase() }
        }
    }

    fun inferMethodName(block: String): String {
        val ids = com.example.locatorexplorer.project.LocatorKeyExtractor.resourceIdsFromText(block)
            .map { com.example.locatorexplorer.project.LocatorKeyExtractor.simpleName(it) }
        val primary = ids.firstOrNull().orEmpty()
        return when {
            block.contains("sendKeys") -> when {
                primary.contains("member_number") -> "enterMemberNumber"
                primary.contains("first_name") -> "enterFirstName"
                primary.contains("last_name") -> "enterLastName"
                primary.contains("email") -> "enterEmail"
                primary.contains("password") -> "enterPassword"
                primary.isNotBlank() -> "enter${primary.toPascalCaseFromSnake()}"
                else -> "enterText"
            }
            block.contains("clickable") || block.contains(".click()") -> when {
                primary.contains("continue") -> "tapContinue"
                primary.contains("need_help") -> "tapNeedHelp"
                primary.contains("create_password") || primary.contains("activate") -> "tapNeedToActivateAccount"
                primary.isNotBlank() -> "tap${primary.toPascalCaseFromSnake()}"
                else -> "tapAction"
            }
            else -> "performAction"
        }
    }

    internal fun extractHoistDeclarations(block: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        var i = 0
        while (i < block.length) {
            val match = hoistValOpen.find(block, i) ?: break
            val varName = match.groupValues[1]
            val listOfOpen = block.indexOf("listOf(", match.range.first)
            if (listOfOpen < 0) break
            val parenStart = listOfOpen + "listOf".length
            val close = KotlinSourceBodyExtractor.indexOfMatchingParen(block, parenStart) ?: break
            var end = close + 1
            while (end < block.length && block[end].isWhitespace()) end++
            result[varName] = block.substring(match.range.first, end).trim()
            i = end
        }
        return result
    }

    private fun attachMissingHoists(body: String, hoists: Map<String, String>): String {
        if (hoists.isEmpty()) return body
        val referenced = Regex("""\b(byOptions\d+)\b""").findAll(body).map { it.groupValues[1] }.toSet()
        val missing = referenced.filter { name ->
            !body.contains("val $name =") && hoists.containsKey(name)
        }
        if (missing.isEmpty()) return body
        val prepend = missing.mapNotNull { hoists[it] }.joinToString("\n")
        val merged = prepend + "\n" + body
        return reindentTo(merged.lines(), targetIndent = 8).trimEnd()
    }

    private fun unwrapRunPreservingLeadingHoists(body: String): String {
        val lines = body.lines()
        val hoistLines = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val t = lines[i].trim()
            if (t.startsWith("val byOptions") && t.contains("listOf")) {
                hoistLines += lines[i]
                i++
            } else if (t.isEmpty()) {
                i++
            } else {
                break
            }
        }
        val rest = lines.drop(i).joinToString("\n").trim()
        val inner = when {
            rest.isEmpty() -> return body
            else -> {
                val runMatch = Regex("""(?s)^run\s*\{\s*(.*)\s*}$""").find(rest) ?: return body
                runMatch.groupValues[1].trim()
            }
        }
        val combined = hoistLines + inner.lines()
        return reindentTo(combined, targetIndent = 8).trimEnd()
    }

    private fun meaningfulLines(block: String): List<String> =
        block.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("//") }
            .toList()

    private fun reindentTo(lines: List<String>, targetIndent: Int): String {
        if (lines.isEmpty()) return ""
        val minLeading = lines
            .filter { it.isNotBlank() }
            .minOfOrNull { line -> line.takeWhile { it == ' ' || it == '\t' }.length }
            ?: 0
        val pad = " ".repeat(targetIndent)
        return lines.joinToString("\n") { line ->
            if (line.isBlank()) "" else pad + line.drop(minLeading)
        }
    }

    private fun String.toPascalCaseFromSnake(): String =
        split('_').joinToString("") { part ->
            part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
}