package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.LocatorKeyExtractor
import com.example.locatorexplorer.project.ProjectKotlinIndex

/**
 * Rebuilds optimizer PAGE_FILE sources from recorded step blocks (preserves listOf / fallbacks / timeouts).
 */
object OptimizerPagePreserver {

    data class Result(
        val pages: List<FlowOptimizerResponseParser.ProposedPage>,
        val warnings: List<String>,
    )

    fun preservePages(
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        selection: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
    ): Result {
        if (proposedPages.isEmpty()) return Result(proposedPages, emptyList())
        val warnings = mutableListOf<String>()
        val allBlocks = KotlinSelectionStructure.splitBlocks(selection)
            .filter { !RecordedBlockLift.isIndexedPageCallOnly(it) }
            .filter { !RecordedBlockLift.isDriverUtilityOnly(it) }
        if (allBlocks.isEmpty()) return Result(proposedPages, emptyList())

        val remaining = allBlocks.toMutableList()
        val rebuilt = proposedPages.map { page ->
            preserveSinglePage(page, remaining, allBlocks, framework, index, warnings)
        }
        if (remaining.isNotEmpty()) {
            warnings += "${remaining.size} recorded step block(s) were not assigned to any PAGE_FILE (check page split)"
        }
        return Result(rebuilt, warnings.distinct())
    }

    private fun preserveSinglePage(
        page: FlowOptimizerResponseParser.ProposedPage,
        remaining: MutableList<String>,
        allBlocks: List<String>,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        warnings: MutableList<String>,
    ): FlowOptimizerResponseParser.ProposedPage {
        val compositeName = findCompositeMethodName(page.source, emptyList())?.first
        var matched = OptimizerPageBlockMatcher.matchBlocksForPage(page, remaining)
            .filter { it in remaining }
        matched = OptimizerPageBlockMatcher.expandBlocksForDeclaredMethods(
            page = page,
            matched = matched,
            candidateBlocks = remaining.ifEmpty { allBlocks },
            compositeMethodName = compositeName,
        ).filter { it in remaining || it in allBlocks }
        matched = matched.distinct().sortedBy { allBlocks.indexOf(it) }

        val stubs = OptimizerPageStubDetector.parsePageMethods(page.source).filter { it.isStub }
        if (stubs.isNotEmpty()) {
            warnings += "${page.className}: model left stub method(s): ${stubs.joinToString { it.name }} — replacing from recording"
        }

        if (matched.isEmpty()) {
            val hintOnly = allBlocks.filter { block ->
                OptimizerPageBlockMatcher.classHintBlockMatch(
                    page.className.removeSuffix("Page").lowercase(),
                    block,
                )
            }
            if (hintOnly.isNotEmpty()) {
                matched = OptimizerPageBlockMatcher.expandBlocksForDeclaredMethods(
                    page = page,
                    matched = hintOnly,
                    candidateBlocks = hintOnly,
                    compositeMethodName = compositeName,
                ).distinct().sortedBy { allBlocks.indexOf(it) }
            }
        }

        if (matched.isEmpty()) {
            warnings += "${page.className}: no recorded blocks matched — kept model output (review locators)"
            return page
        }

        remaining.removeAll(matched)
        val source = buildPageFromBlocks(page, matched, framework, index)
        val stillStub = OptimizerPageStubDetector.parsePageMethods(source).filter { it.isActionMethod && it.isStub }
        if (stillStub.isNotEmpty()) {
            warnings += "${page.className}: missing recording for ${stillStub.joinToString { it.name }} after lift"
        }
        warnings += "${page.className}: preserved ${matched.size} step block(s) from selection"
        return page.copy(source = source)
    }

    private fun resolveMethodName(page: FlowOptimizerResponseParser.ProposedPage, block: String): String {
        val blockIds = LocatorKeyExtractor.resourceIdsFromText(block)
            .map { LocatorKeyExtractor.simpleName(it) }
        Regex("""fun\s+(\w+)\s*\(""").findAll(page.source).forEach { match ->
            val name = match.groupValues[1]
            if (name == "class" || name.startsWith("get")) return@forEach
            val start = match.range.first
            val end = page.source.indexOf("fun ", start + 4).let { if (it < 0) page.source.length else it }
            val chunk = page.source.substring(start, end)
            val body = OptimizerPageStubDetector.parsePageMethods(chunk).singleOrNull()?.body.orEmpty()
            if (!OptimizerPageStubDetector.isStubMethodBody(body)) {
                val methodIds = LocatorKeyExtractor.resourceIdsFromText(chunk)
                    .map { LocatorKeyExtractor.simpleName(it) }
                if (blockIds.any { id -> methodIds.any { mid -> OptimizerPageBlockMatcher.idsMatch(id, mid) } }) {
                    return name
                }
            }
            val hints = OptimizerPageBlockMatcher.resourceIdHintsForMethod(name)
            if (hints.any { h -> blockIds.any { id -> OptimizerPageBlockMatcher.idsMatch(id, h) } }) {
                return name
            }
        }
        return RecordedBlockLift.inferMethodName(block)
    }

    private fun buildPageFromBlocks(
        page: FlowOptimizerResponseParser.ProposedPage,
        blocks: List<String>,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
    ): String {
        val packageName = Regex("""^\s*package\s+([\w.]+)""", RegexOption.MULTILINE)
            .find(page.source)?.groupValues?.get(1)
            ?: index.classes.firstOrNull { it.kind == ClassKind.PAGE }?.packageName
            ?: framework.testPackage.substringBeforeLast(".tests") + ".pages"

        val className = page.className.removeSuffix(".kt").let {
            if (it.endsWith("Page")) it else "${it}Page"
        }

        val methods = blocks.map { block ->
            val methodName = resolveMethodName(page, block)
            var body = RecordedBlockLift.liftBlockBody(block)
            body = RecordedBlockLift.parameterizeSendKeys(body, methodName)
            methodName to body
        }.dedupeMethodNames()

        val needsConfig = methods.any { it.second.contains("Config.") }
        val needsBy = methods.any { it.second.contains("By.") }
        val needsAssert = methods.any { it.second.contains("Assert.") }

        val composite = findCompositeMethodName(page.source, methods.map { it.first })

        return buildString {
            appendLine("package $packageName")
            appendLine()
            if (needsConfig) framework.configFqn?.let { appendLine("import $it") }
            appendLine("import ${framework.waitUtilsFqn}")
            if (methods.any { it.second.contains("AppiumBy") }) appendLine("import io.appium.java_client.AppiumBy")
            appendLine("import io.appium.java_client.android.AndroidDriver")
            if (needsBy) appendLine("import org.openqa.selenium.By")
            if (needsAssert) appendLine("import org.testng.Assert")
            appendLine()
            appendLine("class $className(private val driver: AndroidDriver) {")
            appendLine()
            methods.forEach { (name, body) ->
                appendMethodWithBody(this, name, body, hasSendKeys = body.contains("sendKeys"))
            }
            composite?.let { comp ->
                val params = comp.second
                if (methods.size >= 2) {
                    val signature = if (params.isNotEmpty()) {
                        params.joinToString(", ")
                    } else {
                        methods.mapNotNull { (name, body) ->
                            if (body.contains("sendKeys")) {
                                val p = RecordedBlockLift.sendKeysParameterName(name) ?: return@mapNotNull null
                                "$p: String"
                            } else {
                                null
                            }
                        }.joinToString(", ")
                    }
                    if (signature.isNotBlank()) {
                        appendLine("    fun ${comp.first}($signature) {")
                        methods.forEach { (name, body) ->
                            if (body.contains("sendKeys")) {
                                val p = RecordedBlockLift.sendKeysParameterName(name)
                                if (p != null) appendLine("        $name($p)")
                            } else {
                                appendLine("        $name()")
                            }
                        }
                        appendLine("    }")
                        appendLine()
                    }
                }
            }
            appendLine("}")
        }.trimEnd() + "\n"
    }

    private fun appendMethodWithBody(
        sb: StringBuilder,
        name: String,
        body: String,
        hasSendKeys: Boolean,
    ) {
        val param = if (hasSendKeys) RecordedBlockLift.sendKeysParameterName(name) else null
        if (param != null) {
            sb.appendLine("    fun $name($param: String) {")
        } else {
            sb.appendLine("    fun $name() {")
        }
        body.lineSequence().forEach { line ->
            if (line.isNotBlank()) sb.appendLine(line)
        }
        sb.appendLine("    }")
        sb.appendLine()
    }

    private fun List<Pair<String, String>>.dedupeMethodNames(): List<Pair<String, String>> {
        val used = mutableSetOf<String>()
        return map { (name, body) ->
            var unique = name
            var n = 2
            while (unique in used) {
                unique = "${name}Step$n"
                n++
            }
            used += unique
            unique to body
        }
    }

    private fun findCompositeMethodName(
        pageSource: String,
        methodNames: List<String>,
    ): Pair<String, List<String>>? {
        val composite = Regex("""fun\s+(\w+)\s*\(([^)]*)\)\s*\{""").findAll(pageSource)
            .map { it.groupValues[1] to it.groupValues[2] }
            .firstOrNull { (name, _) ->
                name.startsWith("activate", ignoreCase = true) ||
                    name.startsWith("fill", ignoreCase = true) ||
                    name.startsWith("complete", ignoreCase = true)
            }
            ?: return null
        val params = composite.second.split(",").mapNotNull { segment ->
            val p = segment.trim().substringBefore(":").trim()
            p.ifBlank { null }
        }
        if (methodNames.isEmpty() || methodNames.count { it.startsWith("enter") } >= 2) {
            return composite.first to params
        }
        return null
    }
}