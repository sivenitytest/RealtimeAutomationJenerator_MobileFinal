package com.example.locatorexplorer.project

import java.nio.file.Path

/** Resolved package and import targets from a analyzed framework project. */
data class FrameworkExportProfile(
    val testPackage: String,
    val baseTestFqn: String,
    val configFqn: String?,
    val waitUtilsFqn: String,
    val scrollUtilsFqn: String?,
    val tapUtilsFqn: String?,
) {
    val baseTestSimpleName: String get() = baseTestFqn.substringAfterLast('.')

    val usesConfigShorthand: Boolean get() = configFqn != null

    companion object {
        val SAMPLE_MYAPPLICATION = FrameworkExportProfile(
            testPackage = "com.example.myapplication.automation.tests.recorded",
            baseTestFqn = "com.example.myapplication.automation.base.BaseTest",
            configFqn = "com.example.myapplication.automation.config.Config",
            waitUtilsFqn = "com.example.myapplication.automation.utils.WaitUtils",
            scrollUtilsFqn = "com.example.myapplication.automation.utils.ScrollUtils",
            tapUtilsFqn = "com.example.myapplication.automation.utils.TapUtils",
        )
    }
}

fun ProjectKotlinIndex.toFrameworkExportProfile(): FrameworkExportProfile {
    val root = inferFrameworkRoot()
    return FrameworkExportProfile(
        testPackage = inferRecordedTestPackage(root),
        baseTestFqn = baseTestFqn ?: "$root.base.BaseTest",
        configFqn = classes.firstOrNull { it.simpleName == "Config" }?.fqn
            ?: classes.firstOrNull { it.kind == ClassKind.CONFIG }?.fqn
            ?: findConfigByConvention(root),
        waitUtilsFqn = utilityFqn("WaitUtils") ?: "$root.utils.WaitUtils",
        scrollUtilsFqn = utilityFqn("ScrollUtils"),
        tapUtilsFqn = utilityFqn("TapUtils"),
    )
}

private fun ProjectKotlinIndex.utilityFqn(objectName: String): String? =
    utilities.firstOrNull { it.objectName == objectName }?.let { "${it.packageName}.$objectName" }

/** FQN for `AutomationLog` import — index utility, indexed class, or utils package convention. */
fun ProjectKotlinIndex.automationLogImportFqn(framework: FrameworkExportProfile? = null): String? {
    utilities.firstOrNull { it.objectName == "AutomationLog" }?.let {
        return "${it.packageName}.AutomationLog"
    }
    classes.firstOrNull { it.simpleName == "AutomationLog" }?.let { return it.fqn }
    val utilsPackage = utilities.firstOrNull()?.packageName
        ?: framework?.waitUtilsFqn?.substringBeforeLast('.')
        ?: inferFrameworkRoot().let { if (it.isNotBlank()) "$it.utils" else null }
    return utilsPackage?.let { "$it.AutomationLog" }
}

private fun ProjectKotlinIndex.findConfigByConvention(root: String): String? {
    val configPkg = classes.firstOrNull { it.packageName.endsWith(".config") }?.packageName
    return configPkg?.let { "$it.Config" } ?: "$root.config.Config".takeIf {
        classes.any { c -> c.packageName == "$root.config" }
    }
}

private fun ProjectKotlinIndex.inferFrameworkRoot(): String {
    baseTestFqn?.let { fqn ->
        val baseMarker = ".base."
        if (fqn.contains(baseMarker)) return fqn.substringBefore(baseMarker)
        return fqn.substringBeforeLast('.')
    }
    defaultTestPackage?.let { pkg ->
        val testsMarker = ".tests."
        if (pkg.contains(testsMarker)) return pkg.substringBefore(testsMarker)
    }
    utilities.firstOrNull()?.packageName?.let { utilsPkg ->
        if (utilsPkg.endsWith(".utils")) return utilsPkg.removeSuffix(".utils")
        return utilsPkg.substringBeforeLast('.')
    }
    return FrameworkExportProfile.SAMPLE_MYAPPLICATION.baseTestFqn.substringBefore(".base.")
}

private fun ProjectKotlinIndex.inferRecordedTestPackage(root: String): String {
    defaultTestPackage?.let { pkg ->
        if (!pkg.startsWith("$root.")) {
            return "$root.tests.recorded"
        }
        val testsMarker = ".tests."
        if (pkg.contains(testsMarker)) {
            return pkg.substringBefore(testsMarker) + ".tests.recorded"
        }
    }
    return "$root.tests.recorded"
}

fun minimalIndexForTests(
    baseTestFqn: String,
    defaultTestPackage: String?,
    utilities: List<IndexedUtility> = emptyList(),
): ProjectKotlinIndex = ProjectKotlinIndex(
    layout = ProjectLayout(
        projectRoot = Path.of("."),
        automationModule = null,
        kotlinSourceRoots = emptyList(),
        hint = "test",
    ),
    kotlinFileCount = 0,
    classes = emptyList(),
    locatorFields = emptyList(),
    methods = emptyList(),
    utilities = utilities,
    testData = emptyList(),
    defaultTestPackage = defaultTestPackage,
    baseTestFqn = baseTestFqn,
    analyzedAtEpochMs = 0L,
)