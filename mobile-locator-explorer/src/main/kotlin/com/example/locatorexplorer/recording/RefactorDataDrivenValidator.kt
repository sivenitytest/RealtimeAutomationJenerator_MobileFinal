package com.example.locatorexplorer.recording

/**
 * Sanity checks for data-driven refactor output before accepting replacement text.
 */
object RefactorDataDrivenValidator {

    private val resourceIdInSource = Regex("""resourceId\(\\?"([^"\\]+)""")
    private val valDecl = Regex("""\bval\s+(\w+)\s*=""")

    /** Full loop + cases + hoists — must not be split on inner `// Step` markers. */
    fun looksLikeWholeDataDrivenSnippet(generated: String): Boolean {
        if (!generated.contains("forEach")) return false
        if (!generated.contains("data class")) return false
        return generated.contains("ValidationCase") ||
            generated.contains("validationCases") ||
            generated.contains("dataDrivenValidationCases") ||
            generated.contains("activateAccountValidationCases") ||
            generated.contains("passwordValidationCases")
    }

    fun validateIssues(original: String, generated: String, userHint: String): List<String> {
        if (!RefactorIntentDetector.isDataDrivenRewrite(userHint, original)) return emptyList()
        if (generated.isBlank()) return listOf("Empty output")

        val issues = mutableListOf<String>()
        val hasLoop = generated.contains("forEach") ||
            Regex("""\bfor\s*\(""").containsMatchIn(generated)
        if (!hasLoop) {
            issues += "Output must wrap steps in forEach { } or for (...) { } per instructions"
        }

        val steps = RefactorRecordedStepExtractor.extractSteps(original)
        val allStepsHoisted = steps.isNotEmpty() && steps.all { step ->
            generated.contains("val ${step.byOptionsVar} = listOf(")
        }
        val trustHoistedLocators = looksLikeWholeDataDrivenSnippet(generated) && hasLoop && allStepsHoisted

        if (!trustHoistedLocators) {
            val origIds = resourceIdTokensFromRecordedSteps(original, steps)
            for (id in origIds) {
                if (!generatedContainsResourceId(generated, id)) {
                    issues += "Preserve locator resourceId \"$id\" from the selected snippet"
                }
            }
        }
        for (step in steps) {
            if (!generated.contains("val ${step.byOptionsVar} = listOf(")) {
                issues += "Define val ${step.byOptionsVar} = listOf(...) with locators from the selection"
            } else if (!trustHoistedLocators) {
                val anchor = step.listOfBody.lines()
                    .map { it.trim() }
                    .firstOrNull { it.contains("UiSelector") || it.contains("AppiumBy") || it.contains("By.") }
                if (anchor != null && !generated.contains(anchor.take(48))) {
                    issues += "Preserve locators in val ${step.byOptionsVar} = listOf(...) from the selection"
                }
            }
        }

        val defined = valDecl.findAll(generated).map { it.groupValues[1] }.toSet()
        val suspectSuffix = Regex("""\b(\w+ByOptions)\b""")
        for (match in suspectSuffix.findAll(generated)) {
            val name = match.groupValues[1]
            if (name !in defined) {
                issues += "Define val $name = listOf(...) with locators from the selection, or inline listOf in the loop"
            }
        }

        if ((generated.contains("validationCase") || generated.contains("testCase")) &&
            !generated.contains("data class") &&
            !generated.contains("listOf(")
        ) {
            issues += "Define validation cases (data class + listOf) when using validationCase"
        }

        val usedByOptions = Regex("""\b(byOptions\d+)\b""")
            .findAll(generated)
            .map { it.groupValues[1] }
            .toSet()
        for (name in usedByOptions) {
            if (name !in defined) {
                issues += "Define val $name = listOf(...) with locators from the selection"
            }
        }

        if (generated.lines().size < original.lines().size / 2 &&
            !trustHoistedLocators &&
            resourceIdTokensFromRecordedSteps(original, steps).size >= 2
        ) {
            issues += "Output looks truncated — include hoisted locator lists and the full loop body"
        }

        return issues
    }

    private fun resourceIdTokensFromRecordedSteps(
        original: String,
        steps: List<RefactorRecordedStepExtractor.StepBlock>,
    ): Set<String> {
        val blob = if (steps.isNotEmpty()) {
            steps.joinToString("\n") { it.listOfBody }
        } else {
            original
        }
        return resourceIdTokensFromLocatorBlob(blob)
    }

    private fun resourceIdTokensFromLocatorBlob(blob: String): Set<String> {
        val fromUi = resourceIdInSource.findAll(blob).map { it.groupValues[1] }.toSet()
        val fromPlain = Regex("""resourceId\("([^"]+)"\)""").findAll(blob).map { it.groupValues[1] }.toSet()
        val fromLoose = Regex("""resourceId\(([^)]+)\)""")
            .findAll(blob)
            .flatMap { m ->
                Regex("""[a-z][a-z0-9_]{4,}""", RegexOption.IGNORE_CASE).findAll(m.groupValues[1])
                    .map { it.value }
            }
            .toSet()
        val noise = setOf(
            "uiselector", "classname", "android", "widget", "childselector", "text",
            "new", "selector", "resourceid", "edittext", "textview",
        )
        return (fromUi + fromPlain + fromLoose)
            .filter { id ->
                id.length > 3 &&
                    !id.contains("Config.", ignoreCase = true) &&
                    !id.contains("\${") &&
                    id.lowercase() !in noise
            }
            .map { it.trim().trimEnd('.') }
            .filter { it.length > 3 }
            .toSet()
    }

    /** Accept literal id or distinctive suffix (e.g. after Config.resourceId prefix in generated code). */
    private fun generatedContainsResourceId(generated: String, id: String): Boolean {
        if (generated.contains(id, ignoreCase = false)) return true
        val suffixes = listOf(
            id.substringAfterLast('.', missingDelimiterValue = id),
            id.removePrefix("activate_my_account_"),
        ).distinct().filter { it.length >= 8 }
        return suffixes.any { generated.contains(it) }
    }
}