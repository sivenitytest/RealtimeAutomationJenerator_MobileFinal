package com.example.locatorexplorer.model

/** Human-readable field name for forms (e.g. `first_name` → `FirstName`). */
fun UiElement.formFieldName(): String {
    simpleResourceName?.let { raw ->
        val stem = raw
            .removeSuffix("_input")
            .removeSuffix("_field")
            .removeSuffix("_edit")
            .removeSuffix("_edittext")
        return stem.toPascalCaseFromSnakeOrKebab()
    }
    hint.trim().takeIf { it.isNotBlank() }?.let { return it.toPascalCaseFromWords() }
    text.trim().takeIf { it.isNotBlank() }?.let { return it.toPascalCaseFromWords() }
    contentDesc.trim().takeIf { it.isNotBlank() }?.let { return it.toPascalCaseFromWords() }
    return displayLabel().replace(Regex("""[@\"]/"""), "").take(48)
}

private fun String.toPascalCaseFromSnakeOrKebab(): String =
    split('_', '-')
        .filter { it.isNotBlank() }
        .joinToString("") { part ->
            part.lowercase().replaceFirstChar { c -> c.titlecase() }
        }
        .ifBlank { this }

private fun String.toPascalCaseFromWords(): String =
    split(Regex("""\s+"""))
        .filter { it.isNotBlank() }
        .joinToString("") { part ->
            part.lowercase().replaceFirstChar { c -> c.titlecase() }
        }
        .ifBlank { this }