package com.example.locatorexplorer.replay

import com.example.locatorexplorer.locators.LocatorSnippetParser
import org.openqa.selenium.By

/** Turns generated Kotlin locator expressions into live [By] (Config.resourceId expanded). */
object GeneratedKotlinLocatorParser {

    fun toBy(expr: String, appIdPrefix: String, appPackage: String): By? {
        val normalized = normalizeExpression(expr, appIdPrefix, appPackage)
        return LocatorSnippetParser.parse(normalized)
    }

    fun normalizeExpression(expr: String, appIdPrefix: String, appPackage: String): String {
        val prefix = appIdPrefix.ifBlank { appPackage }
        var e = expr.trim()
        e = e.replace(Regex("""AppiumBy\.id\(\s*Config\.resourceId\("([^"]+)"\)\s*\)""")) {
            """AppiumBy.id("${fullResourceId(it.groupValues[1], prefix)}")"""
        }
        e = e.replace(Regex("""Config\.resourceId\("([^"]+)"\)""")) {
            """"${fullResourceId(it.groupValues[1], prefix)}""""
        }
        return e
    }

    fun fullResourceId(simpleName: String, appIdPrefix: String): String {
        if (simpleName.contains(":id/")) return simpleName
        require(appIdPrefix.isNotBlank()) { "App id prefix / package required for Config.resourceId" }
        return "$appIdPrefix:id/$simpleName"
    }

    fun extractListOfLocatorExpressions(selection: String): List<String>? {
        val idx = selection.indexOf("listOf(")
        if (idx < 0) return null
        val openParen = selection.indexOf('(', idx)
        val inner = extractBalancedParentheses(selection, openParen) ?: return null
        return inner.split(',')
            .map { segment ->
                segment.trim().lines()
                    .filter { it.isNotBlank() && !it.trim().startsWith("//") }
                    .joinToString(" ")
            }
            .filter { it.contains("AppiumBy") || it.contains("By.xpath") }
    }

    fun extractInlineLocatorExpressions(selection: String): List<String> {
        val found = mutableListOf<String>()
        var i = 0
        while (i < selection.length) {
            val appiumIdx = selection.indexOf("AppiumBy", i)
            val xpathIdx = selection.indexOf("By.xpath", i)
            val next = listOf(appiumIdx, xpathIdx).filter { it >= 0 }.minOrNull() ?: break
            val start = next
            val end = findLocatorCallEnd(selection, start) ?: break
            found += selection.substring(start, end)
            i = end
        }
        return found
    }

    private fun findLocatorCallEnd(text: String, start: Int): Int? {
        val open = text.indexOf('(', start)
        if (open < 0) return null
        val stringStart = text.indexOf('"', open)
        if (stringStart < 0) return null
        var i = stringStart + 1
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                '"' -> {
                    var j = i + 1
                    while (j < text.length && text[j].isWhitespace()) j++
                    if (j < text.length && text[j] == ')') return j + 1
                    return null
                }
                else -> i++
            }
        }
        return null
    }

    internal fun extractBalancedParentheses(text: String, openParenIndex: Int): String? {
        if (openParenIndex < 0 || openParenIndex >= text.length || text[openParenIndex] != '(') return null
        var depth = 0
        for (i in openParenIndex until text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return text.substring(openParenIndex + 1, i)
                }
            }
        }
        return null
    }
}