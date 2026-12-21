package com.example.locatorexplorer.ui

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.LocatorKeyExtractor
import com.example.locatorexplorer.project.ProjectKotlinIndex
import javafx.geometry.Insets
import javafx.scene.Scene
import javafx.scene.control.Button
import javafx.scene.control.ComboBox
import javafx.scene.control.Label
import javafx.scene.control.ListView
import javafx.scene.control.SplitPane
import javafx.scene.control.TextArea
import javafx.scene.control.TextField
import javafx.scene.layout.BorderPane
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.VBox
import javafx.stage.Modality
import javafx.stage.Stage
import javafx.stage.Window
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Browse indexed page objects, tests, utils, test data, and related methods/locators.
 */
class ProjectIndexPreviewDialog(
    private val owner: Window?,
    private val index: ProjectKotlinIndex,
) {
    private enum class PreviewCategory(val label: String) {
        PAGES("Page classes"),
        TESTS("Tests"),
        UTILS("Utils"),
        TEST_DATA("Test data"),
        OTHER("Other"),
        ;

        override fun toString(): String = label
    }

    private val stage = Stage().apply {
        initOwner(owner)
        initModality(Modality.NONE)
        title = "Project index preview"
        minWidth = 640.0
        minHeight = 480.0
    }

    private val categoryCombo = ComboBox<PreviewCategory>().apply {
        items.setAll(PreviewCategory.entries)
        value = PreviewCategory.PAGES
        maxWidth = Double.MAX_VALUE
    }
    private val searchField = TextField().apply {
        promptText = "Filter pages (e.g. SignIn)"
    }
    private val listHeading = Label("Page classes")
    private val itemList = ListView<String>()
    private val detailHeading = Label("Public methods & locators")
    private val detailArea = TextArea().apply {
        isEditable = false
        isWrapText = false
        style = "-fx-font-family: monospace; -fx-font-size: 12px;"
    }
    private val summaryLabel = Label().apply {
        isWrapText = true
        style = "-fx-text-fill: #555; -fx-font-size: 11px;"
    }

    private val allPages: List<String> = index.classes
        .filter { it.kind == ClassKind.PAGE && it.isPublic }
        .map { it.simpleName }
        .distinct()
        .sorted()

    private val allTests: List<String> = index.classes
        .filter { it.kind == ClassKind.TEST }
        .map { it.simpleName }
        .distinct()
        .sorted()

    private val allUtils: List<String> = index.utilities
        .map { it.objectName }
        .distinct()
        .sorted()

    private val allTestData: List<String> = index.testData
        .map { it.objectName }
        .distinct()
        .sorted()

    private val allOther: List<String> = index.classes
        .filter { cls ->
            when (cls.kind) {
                ClassKind.BASE, ClassKind.CONFIG, ClassKind.OTHER -> true
                ClassKind.UTIL -> cls.simpleName !in allUtils
                ClassKind.DATA -> cls.simpleName !in allTestData
                ClassKind.PAGE, ClassKind.TEST -> false
            }
        }
        .map { it.simpleName }
        .distinct()
        .sorted()

    private var currentCategory: PreviewCategory = PreviewCategory.PAGES
    private var filterQuery: String = ""

    fun show() {
        val analyzed = if (index.analyzedAtEpochMs > 0) {
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(index.analyzedAtEpochMs))
        } else {
            "unknown"
        }
        summaryLabel.text = buildString {
            appendLine(index.summaryLines().joinToString(" · "))
            append("Indexed at: $analyzed · Root: ${index.layout.projectRoot}")
            if (index.aiNotes.isNotBlank()) append(" · AI map: ${index.aiBackend}")
        }

        categoryCombo.valueProperty().addListener { _, _, category ->
            if (category != null) applyCategory(category)
        }
        searchField.textProperty().addListener { _, _, query ->
            filterQuery = query.trim()
            refreshListItems()
        }
        itemList.selectionModel.selectedItemProperty().addListener { _, _, name ->
            detailArea.text = name?.let { formatDetail(it, currentCategory) }.orEmpty()
        }

        applyCategory(PreviewCategory.PAGES)
        selectDefaultItem(PreviewCategory.PAGES)

        val listPane = VBox(
            4.0,
           HBox(8.0, Label("Category").apply { minWidth = 64.0 }, categoryCombo).apply {
                HBox.setHgrow(categoryCombo, Priority.ALWAYS)
            },
            listHeading,
            searchField,
            itemList,
        ).apply {
            VBox.setVgrow(itemList, Priority.ALWAYS)
            minWidth = 220.0
        }
        val detailPane = VBox(4.0, detailHeading, detailArea).apply {
            VBox.setVgrow(detailArea, Priority.ALWAYS)
        }
        val split = SplitPane(listPane, detailPane).apply {
            setDividerPositions(0.32)
        }

        val closeBtn = Button("Close").apply { setOnAction { stage.close() } }
        val root = BorderPane().apply {
            padding = Insets(10.0)
            top = VBox(8.0, summaryLabel)
            center = split
            bottom = HBox(8.0, closeBtn).apply {
                style = "-fx-alignment: center-right;"
            }
        }

        stage.scene = Scene(root)
        stage.show()
    }

    private fun applyCategory(category: PreviewCategory) {
        currentCategory = category
        listHeading.text = category.label
        detailHeading.text = when (category) {
            PreviewCategory.PAGES -> "Public methods & locators"
            PreviewCategory.TESTS -> "Test methods & helpers"
            PreviewCategory.UTILS -> "Utility methods"
            PreviewCategory.TEST_DATA -> "Test data members"
            PreviewCategory.OTHER -> "Class details"
        }
        searchField.promptText = when (category) {
            PreviewCategory.PAGES -> "Filter pages (e.g. SignIn)"
            PreviewCategory.TESTS -> "Filter tests (e.g. Login)"
            PreviewCategory.UTILS -> "Filter utils (e.g. Wait)"
            PreviewCategory.TEST_DATA -> "Filter test data (e.g. Join)"
            PreviewCategory.OTHER -> "Filter (e.g. BaseTest)"
        }
        refreshListItems()
        selectDefaultItem(category)
    }

    private fun itemsForCategory(category: PreviewCategory): List<String> = when (category) {
        PreviewCategory.PAGES -> allPages
        PreviewCategory.TESTS -> allTests
        PreviewCategory.UTILS -> allUtils
        PreviewCategory.TEST_DATA -> allTestData
        PreviewCategory.OTHER -> allOther
    }

    private fun refreshListItems() {
        val source = itemsForCategory(currentCategory)
        val q = filterQuery.lowercase()
        itemList.items.setAll(
            if (q.isBlank()) source else source.filter { it.lowercase().contains(q) },
        )
    }

    private fun selectDefaultItem(category: PreviewCategory) {
        when (category) {
            PreviewCategory.PAGES -> {
                if (itemList.items.any { it.equals("SignInPage", ignoreCase = true) }) {
                    itemList.selectionModel.select("SignInPage")
                } else {
                    itemList.selectionModel.selectFirst()
                }
            }
            else -> itemList.selectionModel.selectFirst()
        }
    }

    private fun formatDetail(name: String, category: PreviewCategory): String = when (category) {
        PreviewCategory.PAGES -> formatPageDetail(name)
        PreviewCategory.TESTS -> formatClassDetail(name, ClassKind.TEST)
        PreviewCategory.UTILS -> formatUtilityDetail(name)
        PreviewCategory.TEST_DATA -> formatTestDataDetail(name)
        PreviewCategory.OTHER -> formatOtherDetail(name)
    }

    private fun formatPageDetail(pageSimpleName: String): String = buildString {
        val cls = index.classes.firstOrNull { it.simpleName == pageSimpleName && it.kind == ClassKind.PAGE }
        if (cls != null) {
            appendLine("Class: ${cls.fqn}")
            appendLine("File: ${cls.file}")
            appendLine()
        }

        val methods = index.methods
            .filter { it.className == pageSimpleName && it.isPublic }
            .sortedBy { it.methodName }
        appendLine("Public methods (${methods.size}):")
        appendMethodsBlock(methods, emptyFooter = methods.isEmpty())

        val fields = index.locatorFields
            .filter { it.className == pageSimpleName }
            .sortedBy { it.fieldName }
        if (fields.isNotEmpty()) {
            appendLine()
            appendLine("Locator fields (${fields.size}):")
            fields.take(40).forEach { f ->
                val vis = if (f.isPrivate) "private " else ""
                appendLine("  $vis${f.fieldName}: ${f.locatorExpression.take(100)}")
            }
            if (fields.size > 40) appendLine("  … +${fields.size - 40} more")
        }

        appendLine()
        appendLine("Use Refactor / Test Generator only with methods listed above.")
    }

    private fun formatClassDetail(simpleName: String, kind: ClassKind): String = buildString {
        val cls = index.classes.firstOrNull { it.simpleName == simpleName && it.kind == kind }
        if (cls != null) {
            appendLine("Class: ${cls.fqn}")
            appendLine("File: ${cls.file}")
            appendLine()
        }

        val methods = index.methods
            .filter { it.className == simpleName }
            .sortedBy { it.methodName }
        appendLine("Indexed methods (${methods.size}):")
        appendMethodsBlock(methods, emptyFooter = methods.isEmpty())

        val fields = index.locatorFields.filter { it.className == simpleName }
        if (fields.isNotEmpty()) {
            appendLine()
            appendLine("Locator fields (${fields.size}):")
            fields.take(20).forEach { f ->
                appendLine("  ${f.fieldName}: ${f.locatorExpression.take(100)}")
            }
        }
        appendLine()
        appendLine("Codegen reuses page methods from the index; tests are context for packages and flow.")
    }

    private fun formatUtilityDetail(objectName: String): String = buildString {
        val util = index.utilities.firstOrNull { it.objectName == objectName }
        if (util != null) {
            appendLine("Object: ${util.packageName}.${util.objectName}")
            appendLine("File: ${util.file}")
            appendLine()
            appendLine("Methods (${util.methodNames.size}):")
            if (util.methodNames.isEmpty()) {
                appendLine("  (none indexed)")
            } else {
                util.methodNames.sorted().forEach { appendLine("  $it()") }
            }
        } else {
            formatClassDetail(objectName, ClassKind.UTIL)
        }
        appendLine()
        appendLine("WaitUtils / TapUtils / ScrollUtils calls in recordings prefer these when applicable.")
    }

    private fun formatTestDataDetail(objectName: String): String = buildString {
        val data = index.testData.firstOrNull { it.objectName == objectName }
        if (data != null) {
            appendLine("Object: ${data.packageName}.${data.objectName}")
            appendLine("File: ${data.file}")
            appendLine()
            appendLine("Members (${data.methodNames.size}):")
            if (data.methodNames.isEmpty()) {
                appendLine("  (none indexed)")
            } else {
                data.methodNames.sorted().forEach { appendLine("  $it") }
            }
        } else {
            formatClassDetail(objectName, ClassKind.DATA)
        }
        appendLine()
        appendLine("Test Generator may reference these for parameterized steps.")
    }

    private fun formatOtherDetail(simpleName: String): String = buildString {
        val cls = index.classes.firstOrNull { it.simpleName == simpleName }
        if (cls == null) {
            appendLine("(Not found in index)")
            return@buildString
        }
        appendLine("Class: ${cls.fqn}")
        appendLine("Kind: ${cls.kind}")
        appendLine("File: ${cls.file}")
        appendLine()

        val methods = index.methods.filter { it.className == simpleName }.sortedBy { it.methodName }
        if (methods.isNotEmpty()) {
            appendLine("Methods (${methods.size}):")
            appendMethodsBlock(methods, emptyFooter = false)
        }

        val fields = index.locatorFields.filter { it.className == simpleName }
        if (fields.isNotEmpty()) {
            appendLine()
            appendLine("Fields (${fields.size}):")
            fields.take(20).forEach { f ->
                appendLine("  ${f.fieldName}: ${f.locatorExpression.take(80)}")
            }
        }
    }

    private fun StringBuilder.appendMethodsBlock(methods: List<com.example.locatorexplorer.project.IndexedMethod>, emptyFooter: Boolean) {
        if (emptyFooter) {
            appendLine("  (none indexed)")
            return
        }
        methods.forEach { m ->
            val params = if (m.parameterNames.isEmpty()) "()" else {
                m.parameterNames.joinToString(", ", "(", ")")
            }
            val flags = buildList {
                if (m.callsClick) add("click")
                if (m.callsSendKeys) add("sendKeys")
                if (m.callsScroll) add("scroll")
                if (m.callsWaitUtils) add("wait")
            }
            val flagSuffix = if (flags.isEmpty()) "" else "  // ${flags.joinToString()}"
            val ids = m.resourceIds.take(3).joinToString { LocatorKeyExtractor.simpleName(it) }
            val idSuffix = if (ids.isNotBlank()) "  // ids: $ids" else ""
            val vis = if (m.isPublic) "" else "internal "
            appendLine("  $vis${m.methodName}$params$flagSuffix$idSuffix")
        }
    }
}