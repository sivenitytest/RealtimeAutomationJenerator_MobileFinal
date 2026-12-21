package com.example.locatorexplorer.replay

import com.example.locatorexplorer.project.IndexedMethod
import com.example.locatorexplorer.project.KotlinSourceBodies
import com.example.locatorexplorer.project.ProjectKotlinIndex

object ReplayPageMethodExpander {

    fun findIndexedMethod(
        index: ProjectKotlinIndex,
        pageClass: String,
        methodName: String,
    ): IndexedMethod? =
        index.methods.firstOrNull {
            it.className == pageClass && it.methodName == methodName && it.isPublic
        }

    fun canReplay(index: ProjectKotlinIndex, call: ParsedPageMethodCall): Boolean =
        runCatching {
            plannedActionLines(
                index,
                call,
                appIdPrefix = "replay.probe",
                appPackage = "replay.probe",
            )
        }.isSuccess

    fun plannedActionLines(
        index: ProjectKotlinIndex,
        call: ParsedPageMethodCall,
        appIdPrefix: String = "",
        appPackage: String = "",
    ): List<String> {
        val method = findIndexedMethod(index, call.pageClass, call.methodName)
            ?: error("No indexed public method ${call.pageClass}.${call.methodName}() — run Analyze project.")
        if (method.parameterNames.isNotEmpty()) {
            val argCount = call.argsInside.split(",").map { it.trim() }.count { it.isNotBlank() }
            if (argCount < method.parameterNames.size) {
                error(
                    "Test on device does not replay page methods with parameters yet " +
                        "(needs ${method.parameterNames.joinToString()})",
                )
            }
        }
        val rawBody = KotlinSourceBodies.readMethodBody(method.file, method.methodName)
            ?: error("Could not read method body for ${call.pageClass}.${call.methodName} from ${method.file.fileName}")
        val expanded = inlinePageLocatorFields(rawBody, index, call.pageClass, appIdPrefix, appPackage)
        val coalesced = PageMethodLineCoalescer.coalesce(expanded)
        val lines = actionableLines(coalesced)
        if (lines.isEmpty()) {
            error("Page method ${call.pageClass}.${call.methodName} has no replayable WaitUtils / ScrollUtils steps.")
        }
        lines.forEach { line ->
            if (looksLikeInternalPageDelegation(line)) {
                error(
                    "Unsupported in page method body: $line — select inline WaitUtils lines or a method that only taps/waits.",
                )
            }
        }
        return lines
    }

    private fun inlinePageLocatorFields(
        body: String,
        index: ProjectKotlinIndex,
        pageClass: String,
        appIdPrefix: String,
        appPackage: String,
    ): String {
        var out = body
        val fields = index.locatorFields.filter { it.className == pageClass }
        for (field in fields.sortedByDescending { it.fieldName.length }) {
            val expr = GeneratedKotlinLocatorParser.normalizeExpression(
                field.locatorExpression.trim(),
                appIdPrefix,
                appPackage,
            )
            out = out.replace(Regex("""\b${Regex.escape(field.fieldName)}\b"""), expr)
        }
        return out
    }

    private fun actionableLines(expandedBody: String): List<String> =
        expandedBody
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("//") }
            .filterNot { it.contains("AutomationLog.") }
            .filterNot { Regex("""\blog\.(info|debug|warn|error)\b""").containsMatchIn(it) }
            .filter { isReplayableActionLine(it) }
            .toList()

    private fun isReplayableActionLine(line: String): Boolean {
        if (line.contains(PageMethodLineCoalescer.OPTIONAL_TAP_AT_CENTER_MARKER)) return true
        if (line.contains("WaitUtils.optionalVisible") && line.contains("?.let")) return false
        if (line.contains("WaitUtils.", ignoreCase = false)) return true
        if (line.contains("ScrollUtils.", ignoreCase = false)) return true
        if (line.contains("TapUtils.", ignoreCase = false)) return true
        if (line.contains("hideKeyboard", ignoreCase = true)) return true
        if (line.contains("navigate().back()")) return true
        if (line.contains("AndroidKey.BACK")) return true
        if (HelperCallParser.parsePrimary(line) != null) return true
        if (line.contains("scrollToResourceIdIfNeeded")) return true
        return false
    }

    private fun looksLikeInternalPageDelegation(line: String): Boolean {
        if (Regex("""\w+Page\s*\(\s*driver\s*\)""").containsMatchIn(line)) return true
        if (Regex("""\.\s*(waitFor|navigateTo|open)\w*\s*\(""").containsMatchIn(line) &&
            !line.contains("WaitUtils.") &&
            !line.contains("ScrollUtils.")
        ) {
            return true
        }
        return false
    }
}