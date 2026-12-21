package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/**
 * Ensures every page method referenced in the optimized test exists in proposed PAGE_FILE
 * sources (or project index), lifting bodies from the recorded selection when missing.
 */
object OptimizerTestPageMethodBackfill {

    data class Result(
        val pages: List<FlowOptimizerResponseParser.ProposedPage>,
        val warnings: List<String>,
    )

    private data class PageMethodCall(
        val className: String,
        val methodName: String,
        val stepNum: Int?,
    )

    private val valPageCtor = Regex("""val\s+(\w+)\s*=\s*(\w+Page)\s*\(\s*driver\s*\)""")
    private val pageCall = Regex("""(\w+)\.(\w+)\s*\(""")
    private val stepComment = Regex("""//\s*Step\s+(\d+)""", RegexOption.IGNORE_CASE)

    fun backfill(
        testCode: String,
        selection: String,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        index: ProjectKotlinIndex,
        framework: FrameworkExportProfile,
    ): Result {
        if (testCode.isBlank()) return Result(proposedPages, emptyList())
        val warnings = mutableListOf<String>()
        val calls = extractPageMethodCalls(testCode)
        if (calls.isEmpty()) return Result(proposedPages, emptyList())

        val blocks = KotlinSelectionStructure.splitBlocks(selection)
            .filter { !RecordedBlockLift.isIndexedPageCallOnly(it) }
        val pages = proposedPages.toMutableList()

        for (call in calls.distinctBy { "${it.className}.${it.methodName}" }) {
            if (methodSatisfied(call.className, call.methodName, pages, index)) {
                continue
            }
            val block = findBlockForCall(call, blocks, selection)
            if (block == null) {
                warnings += "No recorded block for ${call.className}.${call.methodName}() — add PAGE_FILE manually"
                continue
            }
            var body = RecordedBlockLift.liftBlockBody(block)
            body = RecordedBlockLift.parameterizeSendKeys(body, call.methodName)
            val pageIdx = pages.indexOfFirst {
                OptimizerTestPageSync.normalizePageClassName(it.className) == call.className
            }
            if (pageIdx >= 0) {
                val updated = OptimizerPageSourceEditor.appendOrReplaceMethod(
                    pages[pageIdx].source,
                    call.methodName,
                    body,
                    framework = framework,
                    index = index,
                )
                pages[pageIdx] = pages[pageIdx].copy(source = updated)
            } else {
                val base = loadIndexedPageSource(call.className, index)
                    ?: scaffoldPage(call.className, framework, index)
                val updated = OptimizerPageSourceEditor.appendOrReplaceMethod(
                    base,
                    call.methodName,
                    body,
                    framework = framework,
                    index = index,
                )
                pages += FlowOptimizerResponseParser.ProposedPage(call.className, updated)
                warnings += "Added ${call.className} PAGE_FILE for test method ${call.methodName}()"
            }
            warnings += "${call.className}.${call.methodName}() lifted from recording" +
                (call.stepNum?.let { " (Step $it)" } ?: "")
        }
        return Result(pages, warnings.distinct())
    }

    private fun methodSatisfied(
        className: String,
        methodName: String,
        pages: List<FlowOptimizerResponseParser.ProposedPage>,
        index: ProjectKotlinIndex,
    ): Boolean {
        if (index.methods.any { it.className == className && it.isPublic && it.methodName == methodName }) {
            return true
        }
        val proposed = pages.find { OptimizerTestPageSync.normalizePageClassName(it.className) == className }
            ?: return false
        val parsed = OptimizerPageStubDetector.parsePageMethods(proposed.source)
        val method = parsed.find { it.name == methodName } ?: return false
        return !method.isStub && OptimizerPageStubDetector.hasExecutableKotlin(method.body)
    }

    private fun extractPageMethodCalls(testCode: String): List<PageMethodCall> {
        val varToClass = mutableMapOf<String, String>()
        valPageCtor.findAll(testCode).forEach { m ->
            varToClass[m.groupValues[1]] = m.groupValues[2]
        }
        val calls = mutableListOf<PageMethodCall>()
        var lastStep: Int? = null
        for (line in testCode.lines()) {
            stepComment.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let { lastStep = it }
            val match = pageCall.find(line.trim()) ?: continue
            val varName = match.groupValues[1]
            val method = match.groupValues[2]
            if (method == "driver" || method == "pressKey") continue
            val className = varToClass[varName]
                ?: if (varName.endsWith("Page") && varName.first().isUpperCase()) varName else continue
            calls += PageMethodCall(className, method, lastStep)
        }
        return calls
    }

    private fun findBlockForCall(
        call: PageMethodCall,
        blocks: List<String>,
        selection: String,
    ): String? {
        call.stepNum?.let { step ->
            val stepMarker = Regex("""//\s*Step\s+$step\b""", RegexOption.IGNORE_CASE)
            blocks.firstOrNull { stepMarker.containsMatchIn(it) }?.let { return it }
            KotlinSelectionStructure.splitBlocks(selection)
                .firstOrNull { stepMarker.containsMatchIn(it) }
                ?.let { return it }
        }
        OptimizerPageBlockMatcher.findBlockForMethodName(call.methodName, blocks)?.let { return it }
        if (call.methodName.contains("Back", ignoreCase = true)) {
            blocks.firstOrNull { RecordedBlockLift.isDriverUtilityOnly(it) }?.let { return it }
        }
        val hints = OptimizerPageBlockMatcher.resourceIdHintsForMethod(call.methodName)
        if (hints.isNotEmpty()) {
            blocks.firstOrNull { block ->
                val blob = block.lowercase()
                hints.any { blob.contains(it) }
            }?.let { return it }
        }
        return null
    }

    private fun loadIndexedPageSource(className: String, index: ProjectKotlinIndex): String? {
        val file = index.classes.firstOrNull { it.simpleName == className && it.kind == ClassKind.PAGE }?.file
        val f = file?.toFile()
        if (f == null || !f.isFile) return null
        return f.readText()
    }

    private fun scaffoldPage(
        className: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
    ): String {
        val packageName = index.classes.firstOrNull { it.kind == ClassKind.PAGE }?.packageName
            ?: framework.testPackage.substringBeforeLast(".").let { parent ->
                if (parent.contains(".test")) parent.substringBeforeLast(".") + ".pages"
                else "$parent.pages"
            }
        return """
            package $packageName

            import ${framework.waitUtilsFqn}
            import io.appium.java_client.android.AndroidDriver

            class $className(private val driver: AndroidDriver) {

            }
        """.trimIndent() + "\n"
    }
}