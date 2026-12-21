package com.example.locatorexplorer.project

/** Compact project index context for AI refactor of a Kotlin snippet. */
object ProjectRefactorContextBuilder {

    private val resIdPatterns = listOf(
        Regex("""Config\.resourceId\("([^"]+)"\)"""),
        Regex("""resourceId\(\s*["']([^"']+)["']"""),
        Regex("""AppiumBy\.id\("([^"]+)"\)"""),
    )

    fun resourceIdsInSnippet(snippet: String): Set<String> {
        val ids = mutableSetOf<String>()
        for (pattern in resIdPatterns) {
            pattern.findAll(snippet).forEach { m ->
                val raw = m.groupValues[1]
                ids += raw
                ids += LocatorKeyExtractor.simpleName(raw)
            }
        }
        return ids
    }

    fun build(
        index: ProjectKotlinIndex?,
        selectedSnippet: String,
        framework: FrameworkExportProfile,
        fullFile: String = "",
        userHint: String = "",
        includeFullFileResourceIds: Boolean = false,
        maxMethods: Int = 16,
        maxFields: Int = 14,
        aiNotesMaxChars: Int = 6000,
    ): String = buildString {
        appendLine("Framework test package: ${framework.testPackage}")
        appendLine("Base test: ${framework.baseTestFqn}")
        appendLine("WaitUtils: ${framework.waitUtilsFqn}")
        framework.scrollUtilsFqn?.let { appendLine("ScrollUtils: $it") }
        framework.tapUtilsFqn?.let { appendLine("TapUtils: $it") }
        framework.configFqn?.let { appendLine("Config: $it") }

        if (index == null) {
            appendLine("(Project not analyzed — use framework packages above; prefer WaitUtils and Config patterns.)")
            return@buildString
        }

        index.summaryLines().forEach { appendLine(it) }
        if (index.aiNotes.isNotBlank()) {
            appendLine()
            appendLine("--- AI framework map (${index.aiBackend}) ---")
            appendLine(index.aiNotes.take(aiNotesMaxChars))
            appendLine("--- end AI framework map ---")
        }

        val ids = resourceIdsInSnippet(selectedSnippet).toMutableSet()
        if (includeFullFileResourceIds && fullFile.isNotBlank()) {
            ids += resourceIdsInSnippet(fullFile)
        }
        if (ids.isNotEmpty()) {
            appendLine()
            appendLine("Matching project locators / methods for ids: ${ids.joinToString()}")

            val fields = index.locatorFields.filter { f ->
                f.resourceIds.any { id ->
                    ids.contains(id) || ids.contains(LocatorKeyExtractor.simpleName(id))
                }
            }.take(maxFields)
            fields.forEach { f ->
                appendLine(
                    "- Locator ${f.className}.${f.fieldName}: ${f.locatorExpression.take(120)}",
                )
            }

            val methods = index.methods.filter { m ->
                m.isPublic && m.resourceIds.any { id ->
                    ids.contains(id) || ids.contains(LocatorKeyExtractor.simpleName(id))
                }
            }.take(maxMethods)
            methods.forEach { m ->
                val params = if (m.parameterNames.isEmpty()) {
                    "()"
                } else {
                    m.parameterNames.joinToString(", ", "(", ")")
                }
                appendLine("- Method ${m.packageName}.${m.className}.${m.methodName}$params")
            }

            val pages = index.classes.filter { it.kind == ClassKind.PAGE }
                .filter { page -> methods.any { it.className == page.simpleName } || fields.any { it.className == page.simpleName } }
                .take(8)
            pages.forEach { appendLine("- Page ${it.fqn}") }
        }

        appendLine()
        appendLine("Utils in project: ${index.utilities.joinToString { it.objectName }}")
        index.testData.takeIf { it.isNotEmpty() }?.let {
            appendLine("Test data: ${it.joinToString { td -> td.objectName }}")
        }

        appendSemanticContext(index, selectedSnippet, fullFile, userHint)

        appendLine()
        appendPageApiAllowlist(
            index,
            listOf(selectedSnippet, fullFile, userHint).joinToString("\n"),
        )
    }.trim()

    /** Compact index context for Debug / Agent chat (faster API, smaller payloads). */
    fun buildForDebugChat(
        index: ProjectKotlinIndex,
        framework: FrameworkExportProfile,
        snippet: String,
        editorTail: String,
        userHint: String = "",
    ): String = build(
        index = index,
        selectedSnippet = snippet,
        framework = framework,
        fullFile = editorTail.take(5000),
        userHint = userHint,
        includeFullFileResourceIds = false,
        maxMethods = 12,
        maxFields = 8,
        aiNotesMaxChars = 1200,
    )

    /** Context for Element Actions → Add Step (full index + page/helper allowlists). */
    fun buildForAgentStep(
        index: ProjectKotlinIndex,
        instruction: String,
        framework: FrameworkExportProfile,
        editorDraft: String = "",
        elementLabel: String = "",
        locatorSummary: String = "",
    ): String = buildString {
        appendLine(
            build(
                index,
                selectedSnippet = locatorSummary,
                framework = framework,
                fullFile = editorDraft,
                userHint = instruction,
                includeFullFileResourceIds = true,
                maxMethods = 48,
                maxFields = 28,
            ),
        )
        if (elementLabel.isNotBlank() || locatorSummary.isNotBlank()) {
            appendLine()
            appendLine("--- capture context ---")
            if (elementLabel.isNotBlank()) appendLine("Selected element: $elementLabel")
            if (locatorSummary.isNotBlank()) {
                appendLine("Locators (preferred order):")
                appendLine(locatorSummary)
            }
        }
        appendLine()
        appendPageApiAllowlist(index, "$instruction $elementLabel")
        appendHelperUtilAllowlist(index, instruction)
    }.trim()

    /** Context for Test Generator: steps text + page API allowlist (compile against index). */
    fun buildForTestSteps(
        index: ProjectKotlinIndex,
        stepsText: String,
        framework: FrameworkExportProfile,
        editorDraft: String = "",
    ): String = buildString {
        appendLine(build(index, stepsText, framework, fullFile = editorDraft, userHint = stepsText, maxMethods = 32, maxFields = 24))
        appendLine()
        appendPageApiAllowlist(index, stepsText)
    }.trim()

    private fun StringBuilder.appendPageApiAllowlist(index: ProjectKotlinIndex, stepsText: String) {
        val corpus = stepsText.lowercase()
        val tokens = tokensFromSteps(stepsText)
        val pageNames = index.classes
            .filter { it.kind == ClassKind.PAGE }
            .map { it.simpleName }
            .map { name -> name to scorePageRelevance(name, index, tokens, corpus) }
            .sortedByDescending { it.second }
            .take(12)
            .map { it.first }

        appendLine("--- PAGE API ALLOWLIST (compile against index — do not invent methods) ---")
        if (pageNames.isEmpty()) {
            appendLine("(No pages scored — use WaitUtils + indexed locators only.)")
            return
        }
        val methodsByPage = index.methods.filter { it.isPublic }.groupBy { it.className }
        pageNames.forEach { page ->
            appendLine("$page — ALLOWED public methods:")
            val methods = methodsByPage[page].orEmpty().sortedBy { it.methodName }
            if (methods.isEmpty()) {
                appendLine("  (none indexed — use locators from fields below or WaitUtils)")
            } else {
                methods.take(48).forEach { m ->
                    val params = if (m.parameterNames.isEmpty()) {
                        "()"
                    } else {
                        m.parameterNames.joinToString(", ", "(", ")")
                    }
                    val ids = m.resourceIds.take(3).joinToString { LocatorKeyExtractor.simpleName(it) }
                    val idHint = ids.takeIf { it.isNotBlank() }?.let { " // ids: $it" }.orEmpty()
                    appendLine("  ${m.methodName}$params$idHint")
                }
            }
            index.locatorFields
                .filter { it.className == page }
                .take(20)
                .forEach { f ->
                    appendLine("  Locator field ${f.fieldName}: ${f.locatorExpression.take(100)}")
                }
        }
        appendLine("If no ALLOWED method fits a step, use WaitUtils + locator field above — never invent method names.")
    }

    private fun StringBuilder.appendHelperUtilAllowlist(index: ProjectKotlinIndex, instruction: String) {
        val corpus = instruction.lowercase()
        val tokens = tokensFromSteps(instruction)
        appendLine("--- HELPER / UTIL ALLOWLIST (prefer reuse — do not invent APIs) ---")
        val utilObjects = index.utilities
            .map { it to scoreHelperRelevance(it.objectName, it.methodNames, tokens, corpus) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(8)
        utilObjects.forEach { (util, _) ->
            appendLine("${util.objectName} (${util.packageName}):")
            util.methodNames.take(32).forEach { m -> appendLine("  $m()") }
        }
        val helperClasses = index.classes
            .filter { c ->
                c.isPublic && (
                    c.simpleName.endsWith("Helper", ignoreCase = true) ||
                        c.kind == ClassKind.UTIL ||
                        c.simpleName.endsWith("Utils", ignoreCase = true)
                    )
            }
            .map { it.simpleName }
            .distinct()
        val methodsByClass = index.methods.filter { it.isPublic }.groupBy { it.className }
        helperClasses
            .map { name -> name to scoreHelperRelevance(name, methodsByClass[name].orEmpty().map { it.methodName }, tokens, corpus) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(8)
            .forEach { (className, _) ->
                appendLine("$className:")
                methodsByClass[className].orEmpty().take(40).forEach { m ->
                    val params = if (m.parameterNames.isEmpty()) "()" else m.parameterNames.joinToString(", ", "(", ")")
                    appendLine("  ${m.methodName}$params")
                }
            }
        if (utilObjects.isEmpty()) {
            index.utilities.take(8).forEach { util ->
                appendLine("${util.objectName} (${util.packageName}):")
                util.methodNames.take(16).forEach { m -> appendLine("  $m()") }
            }
        }
        val unmatchedHelpers = helperClasses.filter { c ->
            methodsByClass[c].orEmpty().isNotEmpty() &&
                scoreHelperRelevance(c, methodsByClass[c].orEmpty().map { it.methodName }, tokens, corpus) == 0
        }.take(6)
        unmatchedHelpers.forEach { className ->
            appendLine("$className:")
            methodsByClass[className].orEmpty().take(20).forEach { m ->
                val params = if (m.parameterNames.isEmpty()) "()" else m.parameterNames.joinToString(", ", "(", ")")
                appendLine("  ${m.methodName}$params")
            }
        }
    }

    private fun scoreHelperRelevance(
        name: String,
        methodNames: List<String>,
        tokens: Set<String>,
        corpusLower: String,
    ): Int {
        var score = 0
        val base = name.removeSuffix("Helper").removeSuffix("Utils")
        if (corpusLower.contains(name.lowercase())) score += 10
        if (base.length > 2 && corpusLower.contains(base.lowercase())) score += 6
        methodNames.forEach { m ->
            score += camelTokens(m).intersect(tokens).size * 3
            if (corpusLower.contains(m.lowercase())) score += 4
        }
        return score
    }

    internal fun scorePageRelevance(
        pageName: String,
        index: ProjectKotlinIndex,
        tokens: Set<String>,
        corpusLower: String,
    ): Int {
        var score = 0
        if (corpusLower.contains(pageName.removeSuffix("Page").lowercase())) score += 6
        index.methods.filter { it.className == pageName && it.isPublic }.forEach { m ->
            score += camelTokens(m.methodName).intersect(tokens).size * 2
            m.resourceIds.forEach { id ->
                val simple = LocatorKeyExtractor.simpleName(id)
                if (corpusLower.contains(simple.lowercase())) score += 5
            }
        }
        index.locatorFields.filter { it.className == pageName }.forEach { f ->
            if (corpusLower.contains(f.fieldName.lowercase())) score += 4
            f.resourceIds.forEach { id ->
                val simple = LocatorKeyExtractor.simpleName(id)
                if (corpusLower.contains(simple.lowercase())) score += 6
            }
        }
        return score
    }

    internal fun tokensFromSteps(text: String): Set<String> =
        text.lowercase()
            .split(Regex("""\W+"""))
            .filter { it.length > 2 }
            .toSet()

    private fun camelTokens(name: String): Set<String> =
        name
            .replace(Regex("([a-z])([A-Z])"), "$1 $2")
            .lowercase()
            .split(Regex("""\W+"""))
            .filter { it.length > 2 }
            .toSet()

    private fun StringBuilder.appendSemanticContext(
        index: ProjectKotlinIndex,
        snippet: String,
        fullFile: String,
        userHint: String,
    ) {
        val corpus = (snippet + fullFile + userHint).lowercase()
        val searchRelated = corpus.contains("search") ||
            corpus.contains("where can we take") ||
            corpus.contains("staleelement") ||
            corpus.contains("booking")

        if (!searchRelated) return

        appendLine()
        appendLine("--- Search / booking flow hints (from project index) ---")
        appendLine(
            "Known-good pattern in tests: tap Config.resourceId(\"booking_search_bar_include\"), " +
                "then wait for android.widget.EditText, clear + sendKeys. Do not sendKeys on TextView placeholder.",
        )

        index.classes
            .filter { it.kind == ClassKind.PAGE && it.simpleName.contains("Search", ignoreCase = true) }
            .take(6)
            .forEach { appendLine("- Page: ${it.fqn}") }

        index.methods
            .filter { m ->
                m.isPublic && (
                    m.methodName.contains("search", ignoreCase = true) ||
                        m.methodName.contains("hotel", ignoreCase = true)
                    )
            }
            .take(10)
            .forEach { m ->
                val params = if (m.parameterNames.isEmpty()) "" else m.parameterNames.joinToString(", ")
                appendLine("- Method ${m.className}.${m.methodName}($params)")
            }

        val searchFields = index.locatorFields.filter { f ->
            val blob = "${f.fieldName} ${f.locatorExpression}".lowercase()
            blob.contains("search") || blob.contains("booking_search") || blob.contains("location")
        }.take(15)
        searchFields.forEach { f ->
            appendLine("- Field ${f.className}.${f.fieldName}: ${f.locatorExpression.take(140)}")
        }

        Regex("""booking_search[A-Za-z0-9_]*""").findAll(fullFile).map { it.value }.toSet().take(8).forEach { id ->
            appendLine("- Used in current file: Config.resourceId(\"$id\")")
        }
    }
}