package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

data class CodegenValidationResult(
    val code: String,
    val warnings: List<String>,
    val autoFixed: Boolean,
)

/**
 * Post-AI checks and deterministic repairs for common Appium mistakes.
 */
object AppiumCodegenValidator {

    private val textViewSendKeys = Regex(
        """TextView[^;]*sendKeys|sendKeys[^;]*TextView""",
        RegexOption.IGNORE_CASE,
    )
    private val reuseElementSendKeys = Regex(
        """(\w+)\s*=\s*WaitUtils\.(clickable|visible)[^;]+;\s*TapUtils\.tap[^;]+;\s*\1\.sendKeys""",
        RegexOption.DOT_MATCHES_ALL,
    )

    fun validateAndRepair(
        originalSnippet: String,
        generated: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex?,
        userHint: String = "",
        allowWholeSnippetAutoFix: Boolean = true,
        skipSearchAutofix: Boolean = false,
        preserveWholeGeneratedSnippet: Boolean = false,
    ): CodegenValidationResult {
        val warnings = mutableListOf<String>()
        val multi = KotlinSelectionStructure.analyze(originalSnippet).isMultiBlock
        val keepWholeSnippet = preserveWholeGeneratedSnippet ||
            RefactorDataDrivenValidator.looksLikeWholeDataDrivenSnippet(generated)
        var code = if (keepWholeSnippet) {
            generated
        } else {
            KotlinLocatorExprEscaper.repairLocatorLiteralsInSource(generated)
        }
        val locatorQuotesFixed = code != generated

        if (locatorQuotesFixed) {
            warnings.add("Escaped inner quotes in locator string literals")
        }

        if (multi && !keepWholeSnippet && !allowWholeSnippetAutoFix) {
            code = repairBlocksInPlace(
                originalSnippet, code, framework, index, userHint, warnings, skipSearchAutofix,
            )
            return CodegenValidationResult(code, warnings, autoFixed = warnings.isNotEmpty() || locatorQuotesFixed)
        }

        if (multi && !keepWholeSnippet) {
            code = repairBlocksInPlace(
                originalSnippet, code, framework, index, userHint, warnings, skipSearchAutofix,
            )
            return CodegenValidationResult(code, warnings, autoFixed = warnings.isNotEmpty() || locatorQuotesFixed)
        }

        if (skipSearchAutofix) {
            return CodegenValidationResult(code, warnings, autoFixed = locatorQuotesFixed)
        }

        if (textViewSendKeys.containsMatchIn(code) || reuseElementSendKeys.containsMatchIn(code)) {
            warnings.add("sendKeys on TextView or reused element after tap — attempting search-bar auto-fix")
            SearchPlaceholderAutoFix.tryFix(originalSnippet, framework, index, userHint)?.let { fixed ->
                code = fixed
                warnings.add("Applied booking_search_bar_include + EditText pattern")
                return CodegenValidationResult(code, warnings, autoFixed = true)
            }
        }

        if (SearchPlaceholderAutoFix.looksLikeBrokenSearchStep(code)) {
            warnings.add("Output still uses fragile search placeholder locator")
            SearchPlaceholderAutoFix.tryFix(code, framework, index, userHint)?.let { fixed ->
                code = fixed
                warnings.add("Replaced with booking_search_bar_include + EditText pattern")
                return CodegenValidationResult(code, warnings, autoFixed = true)
            }
        }

        return CodegenValidationResult(code, warnings, autoFixed = locatorQuotesFixed)
    }

    private fun repairBlocksInPlace(
        original: String,
        generated: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex?,
        userHint: String,
        warnings: MutableList<String>,
        skipSearchAutofix: Boolean = false,
    ): String {
        val blocks = KotlinSelectionStructure.splitBlocks(generated)
        if (blocks.isEmpty()) return generated
        val repaired = blocks.map { block ->
            if (skipSearchAutofix ||
                (!SearchPlaceholderAutoFix.looksLikeBrokenSearchStep(block) &&
                    !textViewSendKeys.containsMatchIn(block))
            ) {
                block
            } else {
                SearchPlaceholderAutoFix.tryFix(block, framework, index, userHint)?.also {
                    warnings.add("Auto-fixed search pattern in one block (multi-selection preserved)")
                } ?: block
            }
        }
        return if (repaired.size > 1) repaired.joinToString("\n\n") else repaired.first()
    }
}