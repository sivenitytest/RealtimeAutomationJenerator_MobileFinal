package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/**
 * Detects nested / duplicated optimizer page methods and rebuilds the class from best bodies.
 */
object OptimizerPageStructureRepair {

    private val nestedFunInBody = Regex("""(?:^|\n)\s*fun\s+\w+\s*\(""", RegexOption.MULTILINE)
    private val nestedPageClass = Regex("""\bclass\s+\w+Page\s*\(""")

    fun hasStructuralIssues(pageSource: String): Boolean {
        if (pageSource.isBlank()) return false
        val parsed = OptimizerPageStubDetector.parsePageMethods(pageSource)
        val names = parsed.map { it.name }
        if (names.size != names.toSet().size) return true
        return parsed.any {
            it.body.contains("private val testData") ||
                nestedFunInBody.containsMatchIn(it.body) ||
                nestedPageClass.containsMatchIn(it.body)
        }
    }

    fun repairIfNeeded(
        pageSource: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        preferredNames: Map<String, String> = emptyMap(),
    ): Pair<String, List<String>> {
        if (!hasStructuralIssues(pageSource)) return pageSource to emptyList()
        val warnings = mutableListOf<String>()
        val className = Regex("""class\s+(\w+)""").find(pageSource)?.groupValues?.get(1)
            ?: return pageSource to listOf("Could not repair page — no class name")
        val (pkg, imports, props) = OptimizerPageSourceRenderer.extractMetadata(pageSource, framework, index)

        val allMethods = OptimizerPageStubDetector.parsePageMethods(pageSource)
        val byName = linkedMapOf<String, OptimizerPageStubDetector.PageMethod>()

        for (method in allMethods) {
            val body = normalizeMethodBody(method.body)
            if (body.isBlank()) continue
            if (nestedPageClass.containsMatchIn(body) && !OptimizerPageStubDetector.hasExecutableKotlin(body)) {
                continue
            }
            val inner = extractInnermostExecutableBody(body)
            val inferred = OptimizerBlockMethodNaming.inferMethodName(syntheticBlock(inner))
            val targetName = preferredNames[method.name]
                ?: preferredNames[inferred]
                ?: if (inferred != "performAction" && inferred != "tapAction" && inferred != "enterText") {
                    inferred
                } else {
                    method.name
                }
            val candidate = OptimizerPageStubDetector.PageMethod(targetName, inner)
            val existing = byName[targetName]
            val existingScore = existing?.let { scoreBody(extractInnermostExecutableBody(it.body)) } ?: Int.MIN_VALUE
            val candidateScore = scoreBody(inner)
            if (existing == null || candidateScore > existingScore) {
                byName[targetName] = candidate.copy(body = inner)
            }
        }

        byName.entries.removeAll { (_, m) ->
            m.name == "performAction" && !OptimizerPageStubDetector.hasExecutableKotlin(m.body)
        }

        val renderMethods = byName.values.map { m ->
            val peeled = extractInnermostExecutableBody(m.body)
            OptimizerPageSourceRenderer.RenderMethod(
                name = m.name,
                body = indentBody(peeled, baseIndent = 8),
            )
        }
        if (renderMethods.isEmpty()) {
            warnings += "$className: repair found no executable methods — kept original"
            return pageSource to warnings
        }

        warnings += "$className: rebuilt page (${renderMethods.size} method(s)) — removed nested/duplicate declarations"
        val fixed = OptimizerPageSourceRenderer.render(
            className = className,
            packageName = pkg,
            imports = imports,
            classProperties = props,
            methods = renderMethods,
            framework = framework,
        )
        return fixed to warnings
    }

    private fun extractInnermostExecutableBody(body: String): String {
        var current = body.trim()
        while (nestedFunInBody.containsMatchIn(current)) {
            val innerName = nestedFunInBody.find(current) ?: break
            val funMatch = Regex("""fun\s+(\w+)\s*\(""").find(current, innerName.range.first) ?: break
            val open = current.indexOf('{', funMatch.range.last)
            val close = KotlinSourceBodyExtractor.indexOfMatchingBrace(current, open) ?: break
            val innerBody = current.substring(open + 1, close).trim()
            if (OptimizerPageStubDetector.hasExecutableKotlin(innerBody)) {
                current = innerBody
            } else {
                break
            }
        }
        return current
    }

    private fun normalizeMethodBody(body: String): String = body.trim()

    private fun scoreBody(body: String): Int {
        var score = body.length
        if (body.contains("run {")) score += 50
        if (body.contains("WaitUtils.")) score += 40
        if (body.contains("AppiumBy.")) score += 20
        if (body.contains(".sendKeys(")) score += 10
        if (nestedFunInBody.containsMatchIn(body)) score -= 100
        if (nestedPageClass.containsMatchIn(body)) score -= 200
        return score
    }

    private fun indentBody(body: String, baseIndent: Int): String {
        val pad = " ".repeat(baseIndent)
        return body.lineSequence()
            .map { line ->
                when {
                    line.isBlank() -> line
                    line.startsWith(pad) -> line
                    else -> pad + line.trimStart()
                }
            }
            .joinToString("\n")
    }

    private fun syntheticBlock(body: String): String =
        "// Step 0:\n${body.lineSequence().firstOrNull { it.contains("resourceId") || it.contains("WaitUtils") } ?: body.take(200)}"

}