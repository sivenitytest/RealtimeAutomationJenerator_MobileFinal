package com.example.locatorexplorer.project

object LocatorKeyExtractor {

    fun resourceIdsFromSnippet(snippet: String): Set<String> =
        resourceIdsFromText(snippet)

    fun resourceIdsFromText(text: String): Set<String> {
        val ids = mutableSetOf<String>()
        Regex("""Config\.resourceId\(\s*"([^"]+)"\s*\)""").findAll(text).forEach {
            ids += normalizeId(it.groupValues[1])
        }
        Regex("""AppiumBy\.id\(\s*"([^"]+)"\s*\)""").findAll(text).forEach {
            ids += normalizeId(it.groupValues[1])
        }
        Regex("""\bBy\.id\(\s*"([^"]+)"\s*\)""").findAll(text).forEach {
            ids += normalizeId(it.groupValues[1])
        }
        Regex("""resourceId\(\s*\\"([^"\\]+)\\"\s*\)""").findAll(text).forEach {
            ids += normalizeId(it.groupValues[1])
        }
        Regex("""resourceId\(\s*"([^"]+)"\s*\)""").findAll(text).forEach {
            ids += normalizeId(it.groupValues[1])
        }
        Regex("""@resource-id=\\"([^"]+)\\"""").findAll(text).forEach {
            ids += normalizeId(it.groupValues[1])
        }
        return ids
    }

    fun simpleName(resourceId: String): String {
        val norm = normalizeId(resourceId)
        return norm.substringAfter(":id/", norm).substringAfterLast('/')
    }

    private fun normalizeId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.contains(":id/")) return trimmed
        return trimmed
    }
}