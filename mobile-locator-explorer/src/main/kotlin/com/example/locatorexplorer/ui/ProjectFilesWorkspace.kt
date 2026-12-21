package com.example.locatorexplorer.ui

import com.example.locatorexplorer.project.ProjectFileAccess
import javafx.geometry.Insets
import javafx.scene.control.Alert
import javafx.scene.control.Button
import javafx.scene.control.ButtonType
import javafx.scene.control.Label
import javafx.scene.control.SplitPane
import javafx.scene.control.TextField
import javafx.scene.control.TreeItem
import javafx.scene.control.Tooltip
import javafx.scene.control.TreeView
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.VBox
import javafx.stage.DirectoryChooser
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.toPath

/**
 * Android Studio–style project tree plus shared codegen chrome for editing files on disk.
 */
class ProjectFilesWorkspace(
    val editorSection: KotlinExportSection,
    private val agentPanel: ProjectAgentPanel? = null,
) : VBox(4.0) {

    private val rootPathField = TextField().apply {
        promptText = "Project root (set in Project settings or Browse)"
        isEditable = false
    }
    private val browseRootBtn = Button("Browse…")
    private val refreshTreeBtn = Button("↻").apply {
        tooltip = Tooltip("Refresh project tree and sync open file from disk")
        style = "-fx-font-size: 14px;"
    }
    private val reloadFileBtn = Button("Reload file")
    private val revertDiskBtn = Button("Revert")
    private val restoreBackupBtn = Button("Restore backup")
    private val pathLabel = Label("No file open").apply { style = "-fx-text-fill: #555; -fx-font-size: 11px;" }

    private val tree = TreeView<FileTreeNode>()
    private var projectRoot: Path? = null
    private var openFile: Path? = null

    var projectRootProvider: () -> String = { "" }
    var onProjectRootChosen: ((Path) -> Unit)? = null

    init {
        padding = Insets(4.0)
        minHeight = 420.0

        tree.isShowRoot = true
        tree.setOnMouseClicked { event ->
            if (event.clickCount >= 1) {
                tree.selectionModel.selectedItem?.value?.path?.let { tryOpenFile(it) }
            }
        }

        val fileBar = HBox(
            8.0,
            Label("Root:"),
            rootPathField,
            browseRootBtn,
            reloadFileBtn,
            revertDiskBtn,
            restoreBackupBtn,
        ).apply {
            HBox.setHgrow(rootPathField, Priority.ALWAYS)
        }

        val treeHeader = HBox(
            6.0,
            Label("Project"),
            Region().also { HBox.setHgrow(it, Priority.ALWAYS) },
            refreshTreeBtn,
        )
        val treePane = VBox(4.0, treeHeader, tree).apply {
            VBox.setVgrow(tree, Priority.ALWAYS)
            minWidth = 220.0
        }
        val editorWrap = VBox(4.0, pathLabel, editorSection).apply {
            VBox.setVgrow(editorSection, Priority.ALWAYS)
        }

        val editorAndAgent = if (agentPanel != null) {
            SplitPane(editorWrap, agentPanel).apply {
                setDividerPositions(0.62)
                VBox.setVgrow(this, Priority.ALWAYS)
            }
        } else {
            editorWrap
        }

        val split = SplitPane(treePane, editorAndAgent).apply {
            setDividerPositions(0.22)
            VBox.setVgrow(this, Priority.ALWAYS)
        }

        children.addAll(fileBar, split)

        browseRootBtn.setOnAction { browseProjectRoot() }
        refreshTreeBtn.setOnAction { refreshProjectTree() }
        reloadFileBtn.setOnAction { reloadOpenFileFromDisk(force = true) }
        revertDiskBtn.setOnAction { revertUnsavedToDisk() }
        restoreBackupBtn.setOnAction { restoreFromLastBackup() }
    }

    fun refreshRootFromSettings() {
        val text = projectRootProvider().trim()
        if (text.isBlank()) {
            projectRoot = null
            rootPathField.text = ""
            tree.root = TreeItem(FileTreeNode("Set project root in Project settings", null))
            return
        }
        val path = Path.of(text)
        if (path.toFile().exists()) {
            setProjectRoot(path)
        }
    }

    /** Re-scan folders from disk; keeps expanded paths; reloads open file when editor is clean. */
    fun refreshProjectTree() {
        val root = projectRoot
        if (root == null || !root.toFile().exists()) {
            refreshRootFromSettings()
            editorSection.setSaveStatus(
                if (projectRoot == null) "Refresh — set project root first"
                else "Refreshed project tree",
            )
            return
        }
        val expandedDirs = collectExpandedDirectoryPaths(tree.root)
        val selectedPath = tree.selectionModel.selectedItem?.value?.path
        val openOnDisk = openFile
        setProjectRoot(root)
        expandedDirs.sortedBy { it.nameCount }.forEach { expandDirectoryPath(it) }
        selectedPath?.let { selectPathInTree(it) }
        when {
            openOnDisk == null -> editorSection.setSaveStatus("Project tree refreshed")
            !openOnDisk.toFile().exists() -> {
                openFile = null
                pathLabel.text = "No file open"
                editorSection.setSaveStatus("Tree refreshed — previously open file was removed")
            }
            editorSection.isDirty() ->
                editorSection.setSaveStatus("Tree refreshed — Reload file to pick up disk changes (unsaved edits kept)")
            else -> {
                tryOpenFile(openOnDisk)
                editorSection.setSaveStatus("Project tree and open file refreshed from disk")
            }
        }
    }

    fun setProjectRoot(root: Path) {
        projectRoot = root.toAbsolutePath().normalize()
        rootPathField.text = projectRoot.toString()
        val rootItem = TreeItem(FileTreeNode(root.fileName.toString(), projectRoot))
        rootItem.isExpanded = true
        populateChildren(rootItem, projectRoot!!)
        tree.root = rootItem
    }

    fun openFileIfExists(path: Path) {
        tryOpenFile(path)
    }

    private fun browseProjectRoot() {
        val chooser = DirectoryChooser().apply {
            title = "Choose project root"
            projectRoot?.let { initialDirectory = it.toFile() }
        }
        val dir = chooser.showDialog(null) ?: return
        val chosen = dir.toPath().toAbsolutePath().normalize()
        setProjectRoot(chosen)
        onProjectRootChosen?.invoke(chosen)
    }

    private fun collectExpandedDirectoryPaths(rootItem: TreeItem<FileTreeNode>?): Set<Path> {
        if (rootItem == null) return emptySet()
        val out = mutableSetOf<Path>()
        fun walk(item: TreeItem<FileTreeNode>) {
            val path = item.value.path ?: return
            if (item.isExpanded && path.toFile().isDirectory) {
                out.add(path.toAbsolutePath().normalize())
            }
            item.children.forEach { walk(it) }
        }
        walk(rootItem)
        return out
    }

    private fun expandDirectoryPath(targetDir: Path) {
        val root = projectRoot ?: return
        val rootItem = tree.root ?: return
        val normalized = targetDir.toAbsolutePath().normalize()
        if (normalized == root) {
            rootItem.isExpanded = true
            return
        }
        if (!normalized.startsWith(root)) return
        var currentItem = rootItem
        var currentDir = root
        rootItem.isExpanded = true
        ensureChildrenLoaded(currentItem, currentDir)
        for (part in root.relativize(normalized)) {
            currentDir = currentDir.resolve(part)
            val child = currentItem.children.firstOrNull { it.value.path == currentDir } ?: return
            ensureChildrenLoaded(child, currentDir)
            child.isExpanded = true
            currentItem = child
        }
    }

    private fun ensureChildrenLoaded(item: TreeItem<FileTreeNode>, dir: Path) {
        if (item.children.size == 1 && item.children[0].value.path == null) {
            item.children.clear()
            populateChildren(item, dir)
        }
    }

    private fun selectPathInTree(path: Path) {
        val normalized = path.toAbsolutePath().normalize()
        fun walk(item: TreeItem<FileTreeNode>): TreeItem<FileTreeNode>? {
            if (item.value.path == normalized) return item
            for (child in item.children) {
                walk(child)?.let { found ->
                    tree.selectionModel.select(found)
                    return found
                }
            }
            return null
        }
        tree.root?.let { walk(it) }
    }

    private fun populateChildren(parentItem: TreeItem<FileTreeNode>, dir: Path) {
        val root = projectRoot ?: return
        parentItem.children.clear()
        for (child in ProjectFileAccess.listChildren(dir, root)) {
            val node = FileTreeNode(child.fileName.toString(), child)
            val item = TreeItem(node)
            parentItem.children.add(item)
            if (child.isDirectory()) {
                item.children.add(TreeItem(FileTreeNode("…", null)))
                item.expandedProperty().addListener { _, was, expanded ->
                    if (expanded && !was && item.children.size == 1 && item.children[0].value.path == null) {
                        item.children.clear()
                        populateChildren(item, child)
                    }
                }
            }
        }
    }

    private fun tryOpenFile(path: Path) {
        val root = projectRoot ?: return
        if (path.isDirectory()) return
        if (!path.isRegularFile()) return
        if (editorSection.isDirty() &&
            !confirm("Discard unsaved edits and open ${path.fileName}?")
        ) {
            return
        }
        try {
            val text = ProjectFileAccess.readTextFile(path, root)
            openFile = path
            pathLabel.text = root.relativize(path.toAbsolutePath().normalize()).toString()
            val polishKotlin = path.fileName.toString().endsWith(".kt", ignoreCase = true)
            editorSection.setTextFromProgram(text, if (polishKotlin) "Loaded file" else "Loaded (raw)")
        } catch (e: Exception) {
            Alert(Alert.AlertType.ERROR, e.message ?: e.toString(), ButtonType.OK).showAndWait()
        }
    }

    fun saveOpenFileToDisk(): Boolean {
        val root = projectRoot ?: return false
        val file = openFile ?: return false
        return try {
            ProjectFileAccess.writeTextFile(file, root, editorSection.currentText())
            editorSection.markSavedOnDisk("Saved ${file.fileName}")
            true
        } catch (e: Exception) {
            editorSection.setSaveStatus("Save failed: ${e.message}")
            false
        }
    }

    private fun reloadOpenFileFromDisk(force: Boolean) {
        val file = openFile ?: run {
            editorSection.setSaveStatus("Open a file from the tree first")
            return
        }
        if (!force && editorSection.isDirty() && !confirm("Reload from disk and discard editor changes?")) return
        tryOpenFile(file)
        editorSection.setSaveStatus("Reloaded from disk")
    }

    private fun revertUnsavedToDisk() {
        reloadOpenFileFromDisk(force = false)
    }

    private fun restoreFromLastBackup() {
        val root = projectRoot ?: return
        val file = openFile ?: run {
            editorSection.setSaveStatus("Open a file first")
            return
        }
        if (!confirm("Restore file from last on-save backup? This overwrites the file on disk.")) return
        try {
            val text = ProjectFileAccess.restoreFromBackup(file, root)
            editorSection.setTextFromProgram(text, "Restored from backup")
            editorSection.setSaveStatus("Restored backup → saved to disk")
        } catch (e: Exception) {
            Alert(Alert.AlertType.ERROR, e.message ?: e.toString(), ButtonType.OK).showAndWait()
        }
    }

    private fun confirm(message: String): Boolean {
        val alert = Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.OK, ButtonType.CANCEL)
        return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK
    }

    fun openFilePath(): Path? = openFile

    fun openFileRelativePath(): String? {
        val root = projectRoot ?: return null
        val file = openFile ?: return null
        return root.relativize(file.toAbsolutePath().normalize()).toString()
    }

    /** Show proposed fix in the editor without writing disk. */
    fun previewProposedFile(relativePath: String, content: String) {
        val root = projectRoot ?: run {
            editorSection.setSaveStatus("Set project root first")
            return
        }
        val path = try {
            ProjectFileAccess.resolveUnderRoot(root, relativePath)
        } catch (e: Exception) {
            editorSection.setSaveStatus("Invalid path: ${e.message}")
            return
        }
        openFile = path
        pathLabel.text = root.relativize(path.toAbsolutePath().normalize()).toString()
        val polishKotlin = path.fileName.toString().endsWith(".kt", ignoreCase = true)
        editorSection.setTextFromProgram(content, "Debug fix preview (unsaved)")
        if (!polishKotlin) {
            editorSection.setSaveStatus("Preview (raw file)")
        }
    }

    fun writeProjectFile(relativePath: String, content: String): String? {
        val root = projectRoot ?: return "Project root not set"
        return try {
            val path = ProjectFileAccess.resolveUnderRoot(root, relativePath)
            ProjectFileAccess.writeTextFile(path, root, content)
            if (openFile?.toAbsolutePath()?.normalize() == path.toAbsolutePath().normalize()) {
                editorSection.markSavedOnDisk("Saved from debug fix")
                editorSection.setTextFromProgram(content, "Synced from disk")
            }
            refreshTreeKeepingSelection()
            null
        } catch (e: Exception) {
            e.message ?: e.toString()
        }
    }

    private fun refreshTreeKeepingSelection() {
        val selected = openFile
        refreshProjectTree()
        selected?.let { tryOpenFileSilent(it) }
    }

    private fun tryOpenFileSilent(path: Path) {
        val root = projectRoot ?: return
        if (!path.isRegularFile()) return
        try {
            openFile = path
            pathLabel.text = root.relativize(path.toAbsolutePath().normalize()).toString()
        } catch (_: Exception) {
        }
    }

    data class FileTreeNode(val label: String, val path: Path?) {
        override fun toString(): String = label
    }
}