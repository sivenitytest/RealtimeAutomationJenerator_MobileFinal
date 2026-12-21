package com.example.locatorexplorer.recording

import com.example.locatorexplorer.config.AutomationFailurePlaybook
import com.example.locatorexplorer.config.CodegenProjectRules
import com.example.locatorexplorer.debug.CursorRefactorClient
import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.PageMethodCallValidator
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectRefactorContextBuilder
import com.example.locatorexplorer.model.UiElement
import java.nio.file.Path

/**
 * AI-generated Kotlin step for Element Actions → Add Step (project-aware).
 */
object ActionPromptStepGenerator {

    data class ElementContext(
        val label: String,
        val primaryLocator: String,
        val fallbackLocators: List<String> = emptyList(),
        val locatorUnique: Boolean = true,
        /** Normalized By expressions (primary first) — same list as recorded steps export. */
        val locatorExprs: List<String> = emptyList(),
        val userLocatorsPinned: Boolean = false,
    )

    data class Result(
        val block: String,
        val source: String,
        val modelUsed: String,
        val warnings: List<String> = emptyList(),
    )

    fun generate(
        instruction: String,
        element: ElementContext?,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        editorKotlin: String,
        geminiApiKey: String,
        cursorApiKey: String = "",
        projectRoot: Path?,
        customCodegenRules: String = "",
        progress: GeminiTieredChat.Progress? = null,
        stepIndex: Int = 1,
        elementForInterpret: UiElement? = null,
    ): Result {
        val prompt = instruction.trim()
        require(prompt.isNotBlank()) { "Enter instructions in Action prompt." }

        val useCursor = RefactorBackendSelector.useCursor(cursorApiKey, geminiApiKey)
        val geminiKey = RefactorBackendSelector.resolveGeminiKey(geminiApiKey)
        val cursorKey = RefactorBackendSelector.resolveCursorKey(cursorApiKey)
        if (useCursor) {
            val root = projectRoot ?: error("Set project root and click Analyze project before Add Step.")
            require(root.toFile().exists()) { "Project root does not exist: $root" }
        } else {
            require(geminiKey.isNotBlank()) {
                "Add Step needs a Gemini API key, or a Cursor API key under Project settings."
            }
        }

        val locatorSummary = buildLocatorSummary(element)
        val system = CodegenProjectRules.composeSystemContext(
            buildString {
                appendLine(AutomationFailurePlaybook.systemSection())
                appendLine()
                appendLine("You implement ONE new Appium/TestNG Kotlin test step inside an existing @Test method.")
                appendLine("REUSE indexed Page methods, Helper/Utils APIs, shared locators, WaitUtils, Config.resourceId when applicable.")
                appendLine("Return ONLY the step: optional // Step comment line(s) plus Kotlin lines at 8-space indent.")
                appendLine("No package, class, or @Test wrapper. No markdown fences.")
                appendLine("Prefer CalendarHelper / page helpers from allowlist over raw WaitUtils when they fit the instruction.")
                appendLine("Use unique val names per run{} block (byOptions3 style) — never reuse byOptions/el across separate run blocks.")
                appendLine("If a page or helper method exists for the flow, call it instead of duplicating locators.")
                appendLine(
                    "If the instruction lists multiple actions (e.g. click, clear, sendKeys), " +
                        "emit ALL of them in order on the same element inside one run { } block.",
                )
                appendLine(
                    "For sendKeys with test data, use the exact expression given (e.g. testData.confirmationnumber) — not a string literal.",
                )
                if (element?.userLocatorsPinned == true && element.locatorExprs.size > 1) {
                    appendLine()
                    appendLine(
                        "User pinned ${element.locatorExprs.size} locators (ordered). " +
                            "For raw WaitUtils/AppiumBy steps you MUST use run { val byOptions = listOf(...) ... firstNotNullOfOrNull } " +
                            "trying each By in order — same as recorded export.",
                    )
                }
            },
            customCodegenRules,
        )
        val user = buildString {
            appendLine("Instruction:")
            appendLine(prompt)
            appendLine()
            appendLine("--- project context ---")
            appendLine(
                ProjectRefactorContextBuilder.buildForAgentStep(
                    index = index,
                    instruction = prompt,
                    framework = framework,
                    editorDraft = editorKotlin,
                    elementLabel = element?.label.orEmpty(),
                    locatorSummary = locatorSummary,
                ),
            )
            appendLine("--- end project context ---")
            val trimmed = KotlinContextTrimmer.fileContextForRewrite(editorKotlin, prompt, 6000)
            if (trimmed.isNotBlank()) {
                appendLine()
                appendLine("--- generated kotlin context (trimmed) ---")
                appendLine(trimmed)
            }
        }

        val raw: String
        val modelUsed: String
        val source: String
        if (useCursor) {
            progress?.update("Cursor Add Step…")
            val cursor = CursorRefactorClient.prompt(
                projectRoot = projectRoot!!,
                cursorApiKey = cursorKey,
                systemPrompt = system + "\nReturn only Kotlin step lines for the editor.\n",
                userMessage = user,
                customCodegenRules = customCodegenRules,
            )
            raw = cursor.text
            modelUsed = cursor.modelUsed
            source = "add-step+cursor+index"
        } else {
            progress?.update("Gemini Add Step…")
            val tiered = GeminiTieredChat.chatForCodeEdit(
                apiKey = geminiKey,
                systemContext = system,
                userMessage = user,
                progress = progress,
            )
            raw = tiered.result.text
            modelUsed = tiered.result.modelUsed
            source = "add-step+gemini+index+${tiered.tier}"
        }

        var block = KotlinSnippetRewriter.sanitizeModelOutput(raw, framework)
        block = normalizeStepBlock(block)
        val validated = AppiumCodegenValidator.validateAndRepair(
            originalSnippet = locatorSummary,
            generated = block,
            framework = framework,
            index = index,
            userHint = prompt,
        )
        block = validated.code
        val warnings = mutableListOf<String>()
        if (validated.autoFixed) warnings += "Validator adjusted generated step"
        block = PageMethodCallValidator.alignPageMethodCalls(block, index, editorKotlin)
        val beforeEnforce = block
        block = AddStepMultiLocatorEnforcer.apply(
            block = block,
            instruction = prompt,
            element = elementForInterpret,
            locatorExprs = element?.locatorExprs.orEmpty(),
            userLocatorsPinned = element?.userLocatorsPinned == true,
            stepIndex = stepIndex,
            draftContext = editorKotlin,
        )
        if (block != beforeEnforce) {
            warnings += if (CompoundActionPromptParser.parse(prompt, elementForInterpret, editorKotlin).size > 1) {
                "Applied compound actions with multi-locator fallback"
            } else {
                "Applied multi-locator fallback (checked locators in order)"
            }
        }

        return Result(block = block, source = source, modelUsed = modelUsed, warnings = warnings)
    }

    private fun buildLocatorSummary(element: ElementContext?): String {
        if (element == null) return ""
        return buildString {
            if (element.locatorExprs.isNotEmpty()) {
                appendLine("Locators (ordered list — use all when emitting byOptions fallback):")
                element.locatorExprs.forEachIndexed { i, expr -> appendLine("  ${i + 1}. $expr") }
            } else {
                if (element.primaryLocator.isNotBlank()) appendLine(element.primaryLocator)
                element.fallbackLocators.forEach { appendLine(it) }
            }
            if (!element.locatorUnique) appendLine("// locator may not be unique on screen")
        }.trim()
    }

    internal fun normalizeStepBlock(block: String): String {
        val lines = block.lines()
        val stripped = lines.dropWhile { it.trimStart().startsWith("// Step") }
        val body = if (stripped.size == lines.size) lines else stripped
        return body
            .map { line ->
                val t = line.trimEnd()
                when {
                    t.isBlank() -> t
                    t.startsWith("//") -> if (t.startsWith("        ")) t else "        $t"
                    t.startsWith("        ") -> t
                    else -> "        $t"
                }
            }
            .joinToString("\n")
            .trimEnd()
    }

    fun nextStepIndex(editorKotlin: String, recordedStepCount: Int): Int {
        val fromEditor = Regex("""// Step (\d+):""")
            .findAll(editorKotlin)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .maxOrNull() ?: 0
        return maxOf(fromEditor, recordedStepCount) + 1
    }
}