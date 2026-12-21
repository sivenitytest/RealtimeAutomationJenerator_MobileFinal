package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ProjectKotlinIndex

/** Maps page marker labels to Kotlin page class names. */
object OptimizerPageRegionNames {

    fun toPageClassName(markerLabel: String, index: ProjectKotlinIndex): String {
        val normalized = markerLabel.trim()
        if (normalized.isEmpty()) return "RecordedFlowPage"
        val alias = aliasPageClass(normalized)
        if (alias != null) {
            val pages = index.classes.map { it.simpleName }.toSet()
            if (alias in pages) return alias
            return alias
        }
        val built = labelToPageClass(normalized)
        val pages = index.classes.map { it.simpleName }.toSet()
        if (built in pages) return built
        return built
    }

    fun pageVarName(pageClass: String): String =
        pageClass.replaceFirstChar { it.lowercaseChar() }

    private fun aliasPageClass(label: String): String? {
        val key = label.lowercase().replace(Regex("[^a-z0-9]+"), " ")
            .trim()
        return when {
            key.contains("activat") && key.contains("account") -> "ActivateAccountPage"
            key.contains("password") -> "PasswordSettingPage"
            else -> null
        }
    }

    private fun labelToPageClass(label: String): String {
        val words = label.split(Regex("[^A-Za-z0-9]+"))
            .filter { it.isNotBlank() }
            .map { it.replaceFirstChar { c -> c.uppercaseChar() } }
        if (words.isEmpty()) return "RecordedFlowPage"
        val base = words.joinToString("")
        return if (base.endsWith("Page")) base else "${base}Page"
    }
}