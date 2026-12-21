package com.example.locatorexplorer.jira

/**
 * Extracts a single JSON object property value from issue/field payloads (strings, objects, null).
 */
internal object JiraJsonValueExtractor {

    fun fieldValue(json: String, fieldKey: String): String? {
        val keyPattern = "\"${fieldKey.replace("\"", "\\\"")}\""
        var searchFrom = 0
        while (true) {
            val keyIdx = json.indexOf(keyPattern, searchFrom)
            if (keyIdx < 0) return null
            val colon = json.indexOf(':', keyIdx + keyPattern.length)
            if (colon < 0) return null
            var i = colon + 1
            while (i < json.length && json[i].isWhitespace()) i++
            if (i >= json.length) return null
            when {
                json.regionMatches(i, "null", 0, 4) -> return null
                json[i] == '"' -> return readJsonString(json, i)
                json[i] == '{' -> return readJsonObject(json, i)
                json[i] == '[' -> return readJsonArray(json, i)
                else -> {
                    searchFrom = keyIdx + 1
                    continue
                }
            }
        }
    }

    private fun readJsonString(json: String, startQuote: Int): String {
        require(json[startQuote] == '"')
        val content = StringBuilder()
        var i = startQuote + 1
        while (i < json.length) {
            when (val c = json[i]) {
                '"' -> return content.toString()
                '\\' -> {
                    i++
                    if (i >= json.length) break
                    when (json[i]) {
                        '"', '\\', '/' -> content.append(json[i])
                        'n' -> content.append('\n')
                        'r' -> content.append('\r')
                        't' -> content.append('\t')
                        'b' -> content.append('\b')
                        'f' -> content.append('\u000c')
                        'u' -> {
                            if (i + 4 < json.length) {
                                val hex = json.substring(i + 1, i + 5)
                                content.append(hex.toIntOrNull(16)?.toChar() ?: '?')
                                i += 4
                            }
                        }
                        else -> content.append(json[i])
                    }
                }
                else -> content.append(c)
            }
            i++
        }
        return content.toString()
    }

    private fun readJsonObject(json: String, startBrace: Int): String? =
        sliceBalanced(json, startBrace, '{', '}')

    private fun readJsonArray(json: String, startBracket: Int): String? =
        sliceBalanced(json, startBracket, '[', ']')

    private fun sliceBalanced(json: String, start: Int, open: Char, close: Char): String? {
        if (start >= json.length || json[start] != open) return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until json.length) {
            val c = json[i]
            if (inString) {
                if (escape) escape = false
                else if (c == '\\') escape = true
                else if (c == '"') inString = false
                continue
            }
            when (c) {
                '"' -> inString = true
                open -> depth++
                close -> {
                    depth--
                    if (depth == 0) return json.substring(start, i + 1)
                }
            }
        }
        return null
    }
}