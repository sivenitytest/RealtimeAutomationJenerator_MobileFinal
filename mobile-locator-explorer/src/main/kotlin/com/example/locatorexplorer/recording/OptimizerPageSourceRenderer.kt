package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/** Renders a page class from scratch (single class body — no merge). */
object OptimizerPageSourceRenderer {

    data class RenderMethod(
        val name: String,
        val body: String,
        val parameterSuffix: String? = null,
    )

    fun render(
        className: String,
        packageName: String,
        imports: List<String>,
        classProperties: List<String>,
        methods: List<RenderMethod>,
        framework: FrameworkExportProfile,
    ): String {
        val bodies = methods.map { it.body }
        val needsConfig = bodies.any { it.contains("Config.") }
        val needsBy = bodies.any { it.contains("By.") }
        val needsScroll = bodies.any { it.contains("ScrollUtils") }

        return buildString {
            appendLine("package $packageName")
            appendLine()
            val importSet = imports.toMutableSet()
            if (needsConfig) framework.configFqn?.let { importSet.add(it) }
            importSet.add(framework.waitUtilsFqn)
            if (needsScroll) framework.scrollUtilsFqn?.let { importSet.add(it) }
            if (bodies.any { it.contains("AppiumBy") }) importSet.add("io.appium.java_client.AppiumBy")
            importSet.add("io.appium.java_client.android.AndroidDriver")
            if (needsBy) importSet.add("org.openqa.selenium.By")
            importSet.sorted().forEach { appendLine("import $it") }
            appendLine()
            appendLine("class $className(private val driver: AndroidDriver) {")
            appendLine()
            classProperties.forEach { prop ->
                prop.lineSequence().forEach { line ->
                    if (line.isNotBlank()) appendLine(line)
                }
                appendLine()
            }
            methods.forEach { method ->
                val sig = method.parameterSuffix?.let { "fun ${method.name}($it)" }
                    ?: inferSignature(method.name, method.body)
                appendLine("    $sig {")
                method.body.lineSequence().forEach { line ->
                    if (line.isNotBlank()) appendLine(line)
                }
                appendLine("    }")
                appendLine()
            }
            appendLine("}")
        }.trimEnd() + "\n"
    }

    fun inferSignature(methodName: String, body: String): String {
        val param = if (body.contains("sendKeys")) {
            RecordedBlockLift.sendKeysParameterName(methodName)
        } else {
            null
        }
        return if (param != null) "fun $methodName($param: String)" else "fun $methodName()"
    }

    fun extractMetadata(
        pageSource: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
    ): Triple<String, List<String>, List<String>> {
        val pkg = Regex("""^\s*package\s+([\w.]+)\s*$""", RegexOption.MULTILINE)
            .find(pageSource)?.groupValues?.get(1)
            ?: index.classes.firstOrNull { it.simpleName.endsWith("Page") }?.packageName
            ?: defaultPagesPackage(framework)
        val imports = Regex("""^\s*import\s+([\w.]+)\s*$""", RegexOption.MULTILINE)
            .findAll(pageSource).map { it.groupValues[1] }.toList()
        val props = mutableListOf<String>()
        val testDataBlock = Regex(
            """private\s+val\s+testData[\s\S]*?(?=\n\s*fun\s|\n\})""",
        ).find(pageSource)?.value?.trim()
        if (testDataBlock != null) {
            props += testDataBlock.lines().map { "    $it" }.joinToString("\n")
        }
        return Triple(pkg, imports, props)
    }

    private fun defaultPagesPackage(framework: FrameworkExportProfile): String =
        framework.testPackage.substringBeforeLast(".test").let {
            when {
                it.contains(".tests") -> it.substringBeforeLast(".tests") + ".pages"
                it.endsWith(".test") -> it.substringBeforeLast(".test") + ".pages"
                else -> "$it.pages"
            }
        }
}