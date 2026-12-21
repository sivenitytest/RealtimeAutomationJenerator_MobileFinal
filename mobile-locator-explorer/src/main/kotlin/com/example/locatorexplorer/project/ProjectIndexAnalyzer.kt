package com.example.locatorexplorer.project

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import kotlin.streams.asSequence

object ProjectIndexAnalyzer {

    fun analyze(projectRoot: Path): ProjectKotlinIndex {
        val layout = ProjectLayoutDetector.detect(projectRoot)
        val kotlinFiles = collectKotlinFiles(layout.kotlinSourceRoots, layout.projectRoot)
        val classes = mutableListOf<IndexedClass>()
        val locatorFields = mutableListOf<IndexedLocatorField>()
        val methods = mutableListOf<IndexedMethod>()
        val utilities = mutableListOf<IndexedUtility>()
        val testData = mutableListOf<IndexedTestData>()

        for (file in kotlinFiles) {
            val text = runCatching { file.readText() }.getOrNull() ?: continue
            val pkg = Regex("""^\s*package\s+([\w.]+)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1).orEmpty()
            parseClasses(text, pkg, file, layout.kotlinSourceRoots).forEach { classes += it }
            val fileFields = parseLocatorFields(text, pkg, file)
            fileFields.forEach { locatorFields += it }
            parseMethods(text, pkg, file, fileFields).forEach { methods += it }
            parseUtilityObject(text, pkg, file)?.let { utilities += it }
            parseTestData(text, pkg, file)?.let { testData += it }
        }

        val baseTest = classes.firstOrNull { it.kind == ClassKind.BASE }?.fqn
            ?: classes.firstOrNull { it.simpleName == "BaseTest" }?.fqn
        val frameworkRoot = baseTest?.let { fqn ->
            when {
                fqn.contains(".base.") -> fqn.substringBefore(".base.")
                else -> fqn.substringBeforeLast('.')
            }
        }
        val testPkg = classes
            .filter { it.kind == ClassKind.TEST }
            .map { it.packageName }
            .distinct()
            .firstOrNull { pkg -> frameworkRoot != null && pkg.startsWith("$frameworkRoot.") }
            ?: classes.firstOrNull { it.kind == ClassKind.TEST }?.packageName

        return ProjectKotlinIndex(
            layout = layout,
            kotlinFileCount = kotlinFiles.size,
            classes = classes,
            locatorFields = locatorFields,
            methods = methods,
            utilities = utilities,
            testData = testData,
            defaultTestPackage = testPkg,
            baseTestFqn = baseTest,
            analyzedAtEpochMs = System.currentTimeMillis(),
        )
    }

    private fun collectKotlinFiles(roots: List<Path>, projectRoot: Path): List<Path> {
        val files = mutableListOf<Path>()
        for (root in roots) {
            if (!root.toFile().exists()) continue
            Files.walk(root).use { stream ->
                stream.asSequence()
                    .filter { it.isRegularFile() && it.extension == "kt" }
                    .filter { path -> SKIP_FILE_MARKERS.none { path.toString().contains(it) } }
                    .forEach { files.add(it) }
            }
        }
        if (files.isEmpty()) {
            Files.walk(projectRoot).use { stream ->
                stream.asSequence()
                    .filter { it.isRegularFile() && it.extension == "kt" }
                    .filter { path ->
                        val s = path.toString()
                        SKIP_FILE_MARKERS.none { s.contains(it) }
                    }
                    .take(500)
                    .forEach { files.add(it) }
            }
        }
        return files.distinct()
    }

    private fun parseClasses(
        text: String,
        pkg: String,
        file: Path,
        kotlinSourceRoots: List<Path>,
    ): List<IndexedClass> {
        val out = mutableListOf<IndexedClass>()
        Regex("""\b(?:class|object)\s+(\w+)""").findAll(text).forEach { match ->
            val name = match.groupValues[1]
            val kind = classify(name, text, file, kotlinSourceRoots)
            val isPublic = !text.contains(Regex("""\b(?:private|internal)\s+(?:class|object)\s+$name\b"""))
            out += IndexedClass(pkg, name, kind, file, isPublic)
        }
        return out
    }

    private fun classify(
        name: String,
        text: String,
        file: Path,
        kotlinSourceRoots: List<Path>,
    ): ClassKind = when {
        name.endsWith("Page") -> ClassKind.PAGE
        name == "BaseTest" -> ClassKind.BASE
        name.endsWith("Test") -> ClassKind.TEST
        name == "Config" || file.nameWithoutExtension.equals("Config", ignoreCase = true) -> ClassKind.CONFIG
        name.endsWith("TestData") || file.parent?.fileName?.toString() == "data" -> ClassKind.DATA
        name.endsWith("Utils") || name.endsWith("Helper") -> ClassKind.UTIL
        name == "AutomationLog" -> ClassKind.UTIL
        Regex("""object\s+$name\b""").containsMatchIn(text) &&
            (name.endsWith("Utils") || name.endsWith("Helper") || name == "AutomationLog") -> ClassKind.UTIL
        file.isUnderTestKotlinSource(kotlinSourceRoots) && isAutomationTestClass(name, text) -> ClassKind.TEST
        else -> ClassKind.OTHER
    }

    /** Kotlin classes under `src/test/kotlin` that are not pages/utils/data count as tests even without a `Test` suffix. */
    private fun isAutomationTestClass(name: String, text: String): Boolean {
        if (Regex("""\bobject\s+$name\b""").containsMatchIn(text)) return false
        if (!Regex("""\bclass\s+$name\b""").containsMatchIn(text)) return false
        return true
    }

    private fun Path.isUnderTestKotlinSource(kotlinSourceRoots: List<Path>): Boolean {
        val normalized = normalize().toString().replace('\\', '/')
        if (normalized.contains("/src/test/kotlin/")) return true
        return kotlinSourceRoots.any { root ->
            val rootNorm = root.normalize().toString().replace('\\', '/')
            rootNorm.endsWith("/src/test/kotlin") && normalized.startsWith("$rootNorm/")
        }
    }

    private fun parseLocatorFields(text: String, pkg: String, file: Path): List<IndexedLocatorField> {
        val className = Regex("""\b(?:class|object)\s+(\w+)""").find(text)?.groupValues?.get(1) ?: return emptyList()
        val pattern = Regex(
            """(?:(private|public|internal)\s+)?val\s+(\w+)\s*:\s*By\s*=\s*([^;\n]+)""",
        )
        return pattern.findAll(text).mapNotNull { m ->
            val vis = m.groupValues[1]
            val field = m.groupValues[2]
            val expr = m.groupValues[3].trim().trimEnd(',')
            if (!expr.contains("AppiumBy", ignoreCase = true) && !expr.contains("By.")) return@mapNotNull null
            IndexedLocatorField(
                packageName = pkg,
                className = className,
                fieldName = field,
                locatorExpression = expr,
                resourceIds = LocatorKeyExtractor.resourceIdsFromText(expr),
                isPrivate = vis == "private" || text.contains("private val $field"),
                file = file,
            )
        }.toList()
    }

    private fun parseMethods(
        text: String,
        pkg: String,
        file: Path,
        classFields: List<IndexedLocatorField>,
    ): List<IndexedMethod> {
        val className = Regex("""\b(?:class|object)\s+(\w+)""").find(text)?.groupValues?.get(1) ?: return emptyList()
        val fieldsForClass = classFields.filter { it.className == className }
        val blocks = Regex("""\bfun\s+(\w+)\s*\(([^)]*)\)\s*\{""").findAll(text)
        return blocks.mapNotNull { header ->
            val methodName = header.groupValues[1]
            val parameterNames = parseParameterNames(header.groupValues[2])
            val start = header.range.last + 1
            val body = extractBalancedBody(text, start) ?: return@mapNotNull null
            val isPublic = !text.substring(0, header.range.first).contains(Regex("""private\s+fun\s+$methodName\b"""))
            val idsFromBody = LocatorKeyExtractor.resourceIdsFromText(body)
            val idsFromFields = fieldsForClass
                .filter { f -> Regex("""\b${Regex.escape(f.fieldName)}\b""").containsMatchIn(body) }
                .flatMap { it.resourceIds }
                .toSet()
            IndexedMethod(
                packageName = pkg,
                className = className,
                methodName = methodName,
                isPublic = isPublic,
                parameterNames = parameterNames,
                resourceIds = idsFromBody + idsFromFields,
                callsClick = body.contains(".click()"),
                callsSendKeys = body.contains("sendKeys("),
                callsScroll = body.contains("ScrollUtils."),
                callsWaitUtils = body.contains("WaitUtils."),
                file = file,
            )
        }.toList()
    }

    private fun parseUtilityObject(text: String, pkg: String, file: Path): IndexedUtility? {
        val name = Regex("""object\s+(\w+)\s*\{""").find(text)?.groupValues?.get(1) ?: return null
        val isUtil = name.endsWith("Utils", ignoreCase = true) ||
            name.endsWith("Helper", ignoreCase = true) ||
            name == "AutomationLog"
        if (!isUtil) return null
        val methods = Regex("""fun\s+(\w+)\s*\(""").findAll(text).map { it.groupValues[1] }.toList()
        return IndexedUtility(pkg, name, methods, file)
    }

    private fun parseTestData(text: String, pkg: String, file: Path): IndexedTestData? {
        val name = Regex("""object\s+(\w+TestData)\s*\{""").find(text)?.groupValues?.get(1) ?: return null
        val methods = Regex("""fun\s+(\w+)\s*\(""").findAll(text).map { it.groupValues[1] }.toList()
        return IndexedTestData(pkg, name, methods, file)
    }

    private fun extractBalancedBody(text: String, fromIndex: Int): String? {
        var depth = 0
        val start = text.indexOf('{', fromIndex - 1).takeIf { it >= 0 } ?: return null
        for (i in start until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start + 1, i)
                }
            }
        }
        return null
    }

    private fun parseParameterNames(paramsSection: String): List<String> {
        if (paramsSection.isBlank()) return emptyList()
        return paramsSection.split(",").mapNotNull { segment ->
            val trimmed = segment.trim()
            if (trimmed.isBlank()) return@mapNotNull null
            val name = trimmed.substringBefore(":").trim()
            if (name.isBlank() || name == "driver") null else name
        }
    }

    private val SKIP_FILE_MARKERS = listOf("/build/", "\\build\\", ".gradle/", "/generated/")
}