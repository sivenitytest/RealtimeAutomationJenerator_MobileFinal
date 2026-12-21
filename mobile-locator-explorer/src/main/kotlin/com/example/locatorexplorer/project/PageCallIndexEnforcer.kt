package com.example.locatorexplorer.project

import com.example.locatorexplorer.recording.FlowOptimizerResponseParser
import com.example.locatorexplorer.recording.OptimizerTestPageSync

/**
 * Post-process generated/refactored Kotlin against [ProjectKotlinIndex]:
 * indexed page constructors, variable→page method calls, sign-in flow heuristics.
 */
object PageCallIndexEnforcer {

    private val valPageCtor = Regex("""val\s+(\w+)\s*=\s*(\w+Page)\s*\(\s*driver\s*\)""")
    private val pageCtor = Regex("""\b(\w+Page)\s*\(\s*driver\s*\)""")
    private val varCall = Regex("""(\w+)\.(\w+)\s*\(""")

    fun enforce(
        code: String,
        index: ProjectKotlinIndex,
        context: String = "",
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage> = emptyList(),
    ): Pair<String, List<String>> {
        if (code.isBlank()) return code to emptyList()
        val warnings = mutableListOf<String>()
        val proposedPageNames = proposedPages.map { OptimizerTestPageSync.normalizePageClassName(it.className) }.toSet()
        var out = PageMethodCallValidator.alignPageMethodCalls(code, index, code)
        out = fixPageConstructors(out, index, context, warnings, proposedPageNames)
        out = fixCallsOnTypedPageVars(out, index, warnings)
        out = rewriteInventedSignInNavigation(out, index, context, warnings)
        return out to warnings.distinct()
    }

    private fun indexedPageNames(index: ProjectKotlinIndex): Set<String> =
        index.classes.filter { it.kind == ClassKind.PAGE }.map { it.simpleName }.toSet()

    private fun fixPageConstructors(
        code: String,
        index: ProjectKotlinIndex,
        context: String,
        warnings: MutableList<String>,
        proposedPageNames: Set<String> = emptySet(),
    ): String {
        val allowed = indexedPageNames(index) + proposedPageNames
        if (allowed.isEmpty()) return code
        return pageCtor.replace(code) { match ->
            val page = match.groupValues[1]
            if (page in allowed) return@replace match.value
            if (page in proposedPageNames) return@replace match.value
            val replacement = fuzzyPageClass(page, allowed - proposedPageNames, code + context)
            if (replacement != null) {
                warnings += "Replaced invented page $page with indexed $replacement"
                "${replacement}(driver)"
            } else {
                warnings += "Unknown page class $page (not in project index)"
                match.value
            }
        }
    }

    private fun fuzzyPageClass(invented: String, allowed: Set<String>, corpus: String): String? {
        if (invented in allowed) return invented
        val lower = corpus.lowercase()
        when {
            invented.contains("ActivateAccount", ignoreCase = true) ||
                invented.equals("ActivateAccountPage", ignoreCase = true) -> return invented.takeIf { it in allowed }
            invented.contains("Account", ignoreCase = true) && !invented.contains("SignIn", ignoreCase = true) ->
                allowed.firstOrNull { it.contains("ActivateAccount", ignoreCase = true) }?.let { return it }
            invented.contains("SignIn", ignoreCase = true) ||
                lower.contains("sign in") || lower.contains("sign on") || lower.contains("login") -> {
                allowed.firstOrNull { it.equals("SignInPage", ignoreCase = true) }
                    ?.let { return it }
            }
        }
        val stem = invented.removeSuffix("Page").lowercase()
        return allowed
            .map { it to scoreStem(stem, it.removeSuffix("Page").lowercase()) }
            .filter { it.second >= 5 }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun scoreStem(a: String, b: String): Int {
        if (a == b) return 10
        if (a.contains(b) || b.contains(a)) return 6
        return 0
    }

    private fun fixCallsOnTypedPageVars(
        code: String,
        index: ProjectKotlinIndex,
        warnings: MutableList<String>,
    ): String {
        val varToClass = mutableMapOf<String, String>()
        valPageCtor.findAll(code).forEach { m ->
            varToClass[m.groupValues[1]] = m.groupValues[2]
        }
        if (varToClass.isEmpty()) return code
        val lines = code.lines().toMutableList()
        for (i in lines.indices) {
            val line = lines[i]
            val match = varCall.find(line) ?: continue
            val varName = match.groupValues[1]
            val method = match.groupValues[2]
            if (varName.endsWith("Page", ignoreCase = true) && varName[0].isLowerCase()) {
                val className = varName.replaceFirstChar { it.uppercaseChar() }
                if (className !in indexedPageNames(index)) continue
                varToClass.putIfAbsent(varName, className)
            }
            val className = varToClass[varName] ?: continue
            val methods = index.methods.filter { it.className == className && it.isPublic }
            if (methods.any { it.methodName == method }) continue
            val replacement = PageMethodCallValidator.findReplacement(className, method, methods)
            if (replacement != null) {
                warnings += "Fixed $className.$method() → $replacement()"
                lines[i] = line.replace("$varName.$method(", "$varName.$replacement(")
            } else {
                warnings += "Call not in index: $className.$method()"
            }
        }
        return lines.joinToString("\n")
    }

    /**
     * Drops invented chains like `val accountPage = homePage.openAccountTab()` when [SignInPage]
     * is indexed and sign-in steps exist.
     */
    private fun rewriteInventedSignInNavigation(
        code: String,
        index: ProjectKotlinIndex,
        context: String,
        warnings: MutableList<String>,
    ): String {
        val allowed = indexedPageNames(index)
        if (!allowed.contains("SignInPage")) return code
        val corpus = (code + context).lowercase()
        if (!corpus.contains("sign") && !corpus.contains("password") && !corpus.contains("email")) return code

        val signInMethods = index.methods.filter { it.className == "SignInPage" && it.isPublic }
        if (signInMethods.isEmpty()) return code

        val inventedNav = Regex(
            """^(\s*)val\s+(\w+)\s*=\s*(\w+)\.(openAccountTab|tapSignIn|navigateToSignIn|goToSignIn)\s*\(\s*\)\s*$""",
            RegexOption.IGNORE_CASE,
        )
        val inventedChainedSignIn = Regex(
            """^(\s*)val\s+signInPage\s*=\s*accountPage\.tapSignIn\s*\(\s*\)\s*$""",
            RegexOption.IGNORE_CASE,
        )
        var replaced = false
        val out = code.lines().map { line ->
            inventedChainedSignIn.matchEntire(line)?.let { m ->
                replaced = true
                warnings += "Replaced accountPage.tapSignIn() with SignInPage(driver)"
                return@map "${m.groupValues[1]}val signInPage = SignInPage(driver)"
            }
            val m = inventedNav.matchEntire(line)
            if (m != null && !m.groupValues[2].equals("signInPage", ignoreCase = true)) {
                replaced = true
                warnings += "Replaced invented navigation ${m.groupValues[3]}.${m.groupValues[4]}() with SignInPage(driver)"
                return@map "${m.groupValues[1]}val signInPage = SignInPage(driver)"
            }
            line
        }
        if (!replaced) {
            val hasSignInCtor = out.any { it.contains("SignInPage(driver)") }
            if (!hasSignInCtor && out.any { it.contains("enterEmail", ignoreCase = true) }) {
                warnings += "SignInPage exists in index — prefer val signInPage = SignInPage(driver) over tab navigation"
            }
        }
        return if (replaced) out.joinToString("\n") else code
    }
}