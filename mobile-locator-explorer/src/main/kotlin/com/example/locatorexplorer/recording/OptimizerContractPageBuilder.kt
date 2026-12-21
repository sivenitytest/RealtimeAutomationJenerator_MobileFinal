package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/** Builds PAGE_FILE Kotlin from lifted recording blocks (no model bodies). */
object OptimizerContractPageBuilder {

    data class MethodEntry(
        val name: String,
        val body: String,
        val hasSendKeys: Boolean,
    )

    fun buildPages(
        pageMethods: Map<String, List<OptimizerBlockClassifier.Outcome.PageMethod>>,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        mergeDistinctMethodBodies: Boolean = false,
        loopHoists: Map<String, String> = emptyMap(),
    ): List<FlowOptimizerResponseParser.ProposedPage> = buildPagesInternal(pageMethods, framework, index, mergeDistinctMethodBodies, loopHoists)

    private fun buildPagesInternal(
        pageMethods: Map<String, List<OptimizerBlockClassifier.Outcome.PageMethod>>,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        mergeDistinctMethodBodies: Boolean,
        loopHoists: Map<String, String>,
    ): List<FlowOptimizerResponseParser.ProposedPage> {
        if (pageMethods.isEmpty()) return emptyList()
        val packageName = index.classes.firstOrNull { it.kind == ClassKind.PAGE }?.packageName
            ?: framework.testPackage.substringBeforeLast(".test").let {
                if (it.contains(".test")) it.substringBeforeLast(".test") + ".pages"
                else "$it.pages"
            }

        return pageMethods.map { (pageClass, methods) ->
            val entries = methods
                .map { pm ->
                    var body = RecordedBlockLift.preparePageMethodBody(pm.block, pm.methodName, loopHoists)
                    body = RecordedBlockLift.parameterizeSendKeys(body, pm.methodName)
                    MethodEntry(
                        name = pm.methodName,
                        body = body,
                        hasSendKeys = body.contains("sendKeys"),
                    )
                }
                .dedupeMethodNames(mergeDistinctMethodBodies)

            val source = renderPageSource(pageClass, packageName, entries, framework, index)
            FlowOptimizerResponseParser.ProposedPage(pageClass, source)
        }
    }

    private fun renderPageSource(
        className: String,
        packageName: String,
        methods: List<MethodEntry>,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
    ): String {
        val bodies = methods.map { it.body }
        val needsConfig = bodies.any { it.contains("Config.") }
        val needsBy = bodies.any { it.contains("By.") }
        val needsScroll = bodies.any { it.contains("ScrollUtils") }
        val needsTestData = bodies.any { it.contains("testData.") }
        val needsAssert = methods.any { it.name == "assertMismatchMessage" }

        return buildString {
            appendLine("package $packageName")
            appendLine()
            if (needsConfig) framework.configFqn?.let { appendLine("import $it") }
            if (needsTestData) {
                testDataImportFqn(index, framework)?.let { appendLine("import $it") }
            }
            appendLine("import ${framework.waitUtilsFqn}")
            if (needsScroll) framework.scrollUtilsFqn?.let { appendLine("import $it") }
            if (bodies.any { it.contains("AppiumBy") }) appendLine("import io.appium.java_client.AppiumBy")
            appendLine("import io.appium.java_client.android.AndroidDriver")
            if (needsBy) appendLine("import org.openqa.selenium.By")
            if (needsAssert) appendLine("import org.testng.Assert")
            appendLine()
            appendLine("class $className(private val driver: AndroidDriver) {")
            appendLine()
            if (needsTestData) {
                val type = testDataPropertyType(index)
                appendLine("    private val testData: $type")
                appendLine("        get() = ${testDataLoadExpr(index)}")
                appendLine()
            }
            methods.forEach { entry ->
                val param = when (entry.name) {
                    "assertMismatchMessage" -> "expectedMessage"
                    "waitForSuccessText" -> "successUiText"
                    else -> if (entry.hasSendKeys) {
                        RecordedBlockLift.sendKeysParameterName(entry.name)
                    } else {
                        null
                    }
                }
                if (param != null) {
                    appendLine("    fun ${entry.name}($param: String) {")
                } else {
                    appendLine("    fun ${entry.name}() {")
                }
                entry.body.lineSequence().forEach { line ->
                    if (line.isNotBlank()) appendLine(line)
                }
                appendLine("    }")
                appendLine()
            }
            appendLine("}")
        }.trimEnd() + "\n"
    }

    private fun testDataImportFqn(index: ProjectKotlinIndex, @Suppress("UNUSED_PARAMETER") framework: FrameworkExportProfile): String? {
        val td = index.testData.firstOrNull() ?: return null
        return "${td.packageName}.${td.objectName}"
    }

    private fun testDataPropertyType(index: ProjectKotlinIndex): String {
        val td = index.testData.firstOrNull() ?: return "FnaTestData.FnaData"
        return "${td.objectName}.FnaData"
    }

    private fun testDataLoadExpr(index: ProjectKotlinIndex): String {
        val td = index.testData.firstOrNull()
        val load = td?.methodNames?.firstOrNull { it.equals("load", ignoreCase = true) } ?: "load"
        return if (td != null) "${td.objectName}.$load" else "FnaTestData.load"
    }

    private fun List<MethodEntry>.dedupeMethodNames(mergeDistinctMethodBodies: Boolean): List<MethodEntry> {
        if (!mergeDistinctMethodBodies) {
            val byName = linkedMapOf<String, MethodEntry>()
            for (entry in this) {
                byName[entry.name] = entry
            }
            return byName.values.toList()
        }
        val byName = linkedMapOf<String, MethodEntry>()
        for (entry in this) {
            val existing = byName[entry.name]
            if (existing == null) {
                byName[entry.name] = entry
            } else if (normalizeBody(existing.body) == normalizeBody(entry.body)) {
                byName[entry.name] = entry
            } else {
                var suffix = 2
                var candidate = "${entry.name}Step$suffix"
                while (candidate in byName) {
                    suffix++
                    candidate = "${entry.name}Step$suffix"
                }
                byName[candidate] = entry.copy(name = candidate)
            }
        }
        return byName.values.toList()
    }

    private fun normalizeBody(body: String): String =
        body.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n")
}