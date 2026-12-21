package com.example.locatorexplorer.project

import java.nio.file.Path

data class IndexedClass(
    val packageName: String,
    val simpleName: String,
    val kind: ClassKind,
    val file: Path,
    val isPublic: Boolean,
) {
    val fqn: String get() = "$packageName.$simpleName"
}

enum class ClassKind {
    PAGE,
    TEST,
    UTIL,
    CONFIG,
    DATA,
    BASE,
    OTHER,
}

data class IndexedLocatorField(
    val packageName: String,
    val className: String,
    val fieldName: String,
    val locatorExpression: String,
    val resourceIds: Set<String>,
    val isPrivate: Boolean,
    val file: Path,
)

data class IndexedMethod(
    val packageName: String,
    val className: String,
    val methodName: String,
    val isPublic: Boolean,
    /** Parameter names only (no types); empty for no-arg methods. */
    val parameterNames: List<String> = emptyList(),
    val resourceIds: Set<String>,
    val callsClick: Boolean,
    val callsSendKeys: Boolean,
    val callsScroll: Boolean,
    val callsWaitUtils: Boolean,
    val file: Path,
) {
    val receiverType: String get() = className
    val needsDriver: Boolean get() = className.endsWith("Page") || className.endsWith("Test")
}

data class IndexedUtility(
    val packageName: String,
    val objectName: String,
    val methodNames: List<String>,
    val file: Path,
)

data class IndexedTestData(
    val packageName: String,
    val objectName: String,
    val methodNames: List<String>,
    val file: Path,
)

data class ProjectKotlinIndex(
    val layout: ProjectLayout,
    val kotlinFileCount: Int,
    val classes: List<IndexedClass>,
    val locatorFields: List<IndexedLocatorField>,
    val methods: List<IndexedMethod>,
    val utilities: List<IndexedUtility>,
    val testData: List<IndexedTestData>,
    val defaultTestPackage: String?,
    val baseTestFqn: String?,
    val analyzedAtEpochMs: Long,
    /** Optional Cursor/Gemini framework map from Analyze project (read-only, no file edits). */
    val aiNotes: String = "",
    val aiBackend: String = "",
) {
    fun summaryLines(): List<String> = listOf(
        "Project: ${layout.projectRoot}",
        layout.hint,
        "Kotlin files indexed: $kotlinFileCount",
        "Classes: ${classes.size} (pages=${classes.count { it.kind == ClassKind.PAGE }}, tests=${classes.count { it.kind == ClassKind.TEST }})",
        "Locator fields: ${locatorFields.size} · Methods: ${methods.size}",
        "Utils: ${utilities.joinToString { it.objectName }}",
        if (testData.isNotEmpty()) "Test data: ${testData.joinToString { it.objectName }}" else "",
        baseTestFqn?.let { "Base test: $it" }.orEmpty(),
        if (aiNotes.isNotBlank()) "AI map: $aiBackend" else "",
    ).filter { it.isNotBlank() }
}