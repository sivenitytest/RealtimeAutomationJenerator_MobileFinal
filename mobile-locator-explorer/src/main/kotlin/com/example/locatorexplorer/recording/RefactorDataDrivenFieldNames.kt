package com.example.locatorexplorer.recording

/** Maps prompt field labels and sendKeys arguments to Kotlin `validationCase` property names. */
object RefactorDataDrivenFieldNames {

    private val propertyAliases = mapOf(
        "membernumber" to "memberNumber",
        "member_number" to "memberNumber",
        "firstname" to "firstName",
        "first_name" to "firstName",
        "lastname" to "lastName",
        "last_name" to "lastName",
        "password_input" to "passwordInput",
        "confirm_password_input" to "confirmPasswordInput",
        "password" to "password",
        "confirm_password" to "confirmPassword",
    )

    fun toKotlinProperty(rawFieldName: String): String {
        val trimmed = rawFieldName.trim()
        if (trimmed.isEmpty()) return "field"
        val snake = trimmed
            .replace(Regex("([a-z])([A-Z])"), "$1_$2")
            .lowercase()
            .replace(Regex("[^a-z0-9_]+"), "_")
            .trim('_')

        propertyAliases[snake]?.let { return it }
        propertyAliases[snake.replace("_", "")]?.let { return it }

        val parts = snake.split('_').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "field"
        return parts.mapIndexed { index, part ->
            if (index == 0) part else part.replaceFirstChar { it.uppercaseChar() }
        }.joinToString("")
    }

    fun resolveSendKeysProperty(sendKeysArg: String?, knownProperties: Collection<String>): String? {
        if (sendKeysArg.isNullOrBlank()) return knownProperties.firstOrNull()
        val propSet = knownProperties.toSet()
        val literal = sendKeysArg.trim()
        val testData = Regex("""testData\.(\w+)""", RegexOption.IGNORE_CASE).find(literal)?.groupValues?.get(1)
        if (testData != null) {
            val mapped = toKotlinProperty(testData)
            if (mapped in propSet) return mapped
        }
        val validationCase = Regex("""validationCase\.(\w+)""").find(literal)?.groupValues?.get(1)
        if (validationCase != null && validationCase in propSet) return validationCase

        val lower = literal.lowercase()
        propSet.forEach { prop ->
            if (matchesPropertyReference(lower, prop)) return prop
        }
        return null
    }

    private fun matchesPropertyReference(sendKeysLower: String, property: String): Boolean {
        val snake = property.replace(Regex("([A-Z])"), "_$1").lowercase().trimStart('_')
        val compact = snake.replace("_", "")
        return sendKeysLower.contains(property.lowercase()) ||
            sendKeysLower.contains(snake) ||
            sendKeysLower.contains(compact)
    }

    /** Maps `resourceId("…member_number…")` (and similar) to a known validation-case property. */
    fun inferPropertyFromLocatorBlob(locatorBlob: String, knownProperties: Collection<String>): String? {
        if (locatorBlob.isBlank()) return null
        val propSet = knownProperties.toSet()
        val haystack = locatorBlob.lowercase()
        val tokens = Regex("""[a-z][a-z0-9_]{3,}""").findAll(haystack).map { it.value }.toList()
        for (token in tokens.asReversed()) {
            toKotlinProperty(token).takeIf { it in propSet }?.let { return it }
            propertyAliases[token]?.takeIf { it in propSet }?.let { return it }
        }
        for (prop in propSet) {
            val snake = prop.replace(Regex("([A-Z])"), "_$1").lowercase().trimStart('_')
            if (haystack.contains(snake)) return prop
        }
        return null
    }
}