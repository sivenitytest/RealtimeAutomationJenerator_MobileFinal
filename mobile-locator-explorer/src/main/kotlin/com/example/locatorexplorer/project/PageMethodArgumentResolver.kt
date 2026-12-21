package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.RecordedStep

/**
 * Builds argument lists for indexed page methods using test data conventions in the editor file.
 */
object PageMethodArgumentResolver {

    fun formatCall(
        method: IndexedMethod,
        step: RecordedStep? = null,
        kotlinFile: String = "",
    ): String {
        val names = method.parameterNames
        if (names.isEmpty()) {
            return "${method.className}(driver).${method.methodName}()"
        }
        val prefix = detectTestDataPrefix(kotlinFile)
        val args = names.mapIndexed { index, param ->
            resolveArgument(param, index, names, step, prefix)
        }
        return "${method.className}(driver).${method.methodName}(${args.joinToString(", ")})"
    }

    fun canResolveAllArguments(
        method: IndexedMethod,
        step: RecordedStep? = null,
        kotlinFile: String = "",
    ): Boolean {
        if (method.parameterNames.isEmpty()) return true
        val prefix = detectTestDataPrefix(kotlinFile)
        return method.parameterNames.indices.all { i ->
            resolveArgument(method.parameterNames[i], i, method.parameterNames, step, prefix) != "/* TODO:${
                method.parameterNames[i]
            } */"
        }
    }

    fun detectTestDataPrefix(kotlinFile: String): String {
        if (kotlinFile.isBlank()) return "testData"
        Regex("""\b(\w+)\s*:\s*\w+\.TestData""").find(kotlinFile)?.groupValues?.get(1)?.let { return it }
        Regex("""\b(\w+)\.propertyName\b""").find(kotlinFile)?.groupValues?.get(1)?.let { return it }
        Regex("""\b(\w+)\s*=\s*TestData\.load\b""").find(kotlinFile)?.let { return "TestData.load" }
        Regex("""\b(\w+)\s*=\s*FnaTestData\.load\b""").find(kotlinFile)?.let { return "FnaTestData.load" }
        if (kotlinFile.contains("TestData.load")) return "TestData.load"
        if (kotlinFile.contains("FnaTestData.load")) return "FnaTestData.load"
        return "testData"
    }

    private fun resolveArgument(
        paramName: String,
        index: Int,
        allParams: List<String>,
        step: RecordedStep?,
        testDataPrefix: String,
    ): String {
        val p = paramName.lowercase()
        step?.textValue?.takeIf { it.isNotBlank() }?.let { text ->
            if (p.contains("property") || p.contains("name") || p.contains("text") || p.contains("query")) {
                return escapeStringLiteral(text)
            }
        }
        step?.expectedValue?.takeIf { it.isNotBlank() }?.let { text ->
            if (p.contains("date") || p.contains("expected")) return escapeStringLiteral(text)
        }

        val mapped = when {
            p == "propertyname" || p.contains("property") && p.contains("name") -> "$testDataPrefix.propertyName"
            p == "startdate" || (p.contains("start") && p.contains("date")) -> "$testDataPrefix.searchStartDate"
            p == "enddate" || (p.contains("end") && p.contains("date")) -> "$testDataPrefix.searchEndDate"
            p.contains("email") && p.contains("member") -> "$testDataPrefix.memberEmail"
            p == "email" -> "$testDataPrefix.memberEmail"
            p.contains("password") -> "$testDataPrefix.memberPassword"
            p.contains("night") -> "$testDataPrefix.searchNights"
            p.contains("room") -> "$testDataPrefix.searchRooms"
            else -> fuzzyTestDataField(testDataPrefix, paramName)
        }
        return mapped ?: "/* TODO:$paramName */"
    }

    private fun fuzzyTestDataField(prefix: String, paramName: String): String? {
        val camel = paramName.replaceFirstChar { it.lowercase() }
        val candidates = listOf(
            camel,
            "search${paramName.replaceFirstChar { it.uppercaseChar() }}",
        )
        return candidates.firstOrNull { knownTestDataFields.contains(it) }?.let { "$prefix.$it" }
    }

    private fun escapeStringLiteral(value: String): String {
        val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"")
        return "\"$escaped\""
    }

    private val knownTestDataFields = setOf(
        "propertyName",
        "searchStartDate",
        "searchEndDate",
        "memberEmail",
        "memberPassword",
        "searchNights",
        "searchRooms",
        "guestState",
    )
}