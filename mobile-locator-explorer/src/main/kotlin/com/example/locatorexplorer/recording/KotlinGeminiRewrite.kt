package com.example.locatorexplorer.recording

import com.example.locatorexplorer.config.AutomationFailurePlaybook
import com.example.locatorexplorer.config.CodegenProjectRules
import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectRefactorContextBuilder

/** Shared Gemini user payload: trim file context, tiered models, stable system vs volatile user. */
object KotlinGeminiRewrite {

    data class ContextFlags(
        val includeFullFileResourceIds: Boolean = false,
        val maxFileChars: Int = KotlinContextTrimmer.DEFAULT_MAX_FILE_CHARS,
    )

    fun call(
        apiKey: String,
        systemPrompt: String,
        selected: String,
        instruction: String,
        framework: FrameworkExportProfile,
        fullKotlinFile: String,
        projectIndex: ProjectKotlinIndex?,
        customCodegenRules: String,
        progress: GeminiTieredChat.Progress? = null,
        forceFullTier: Boolean = false,
        contextFlags: ContextFlags = ContextFlags(),
        userPrefix: String = "",
        isCancelled: () -> Boolean = { false },
        includeProjectContext: Boolean = true,
    ): GeminiTieredChat.TieredResult {
        val system = CodegenProjectRules.composeSystemContext(systemPrompt, customCodegenRules)
        val user = buildUserMessage(
            selected = selected,
            instruction = instruction,
            framework = framework,
            fullKotlinFile = fullKotlinFile,
            projectIndex = projectIndex,
            contextFlags = contextFlags,
            userPrefix = userPrefix,
            includeProjectContext = includeProjectContext,
        )
        return GeminiTieredChat.chatForCodeEdit(
            apiKey = apiKey,
            systemContext = system,
            userMessage = user,
            progress = progress,
            forceFullTier = forceFullTier,
            isCancelled = isCancelled,
        )
    }

    fun buildUserMessage(
        selected: String,
        instruction: String,
        framework: FrameworkExportProfile,
        fullKotlinFile: String,
        projectIndex: ProjectKotlinIndex?,
        contextFlags: ContextFlags,
        userPrefix: String = "",
        includeProjectContext: Boolean = true,
    ): String = buildString {
        if (userPrefix.isNotBlank()) {
            append(userPrefix.trimEnd())
            if (!userPrefix.endsWith("\n")) appendLine()
            appendLine()
        }
        if (instruction.isNotBlank()) {
            appendLine("Instruction: $instruction")
            appendLine()
        }
        if (includeProjectContext && projectIndex != null) {
            appendLine("--- project context ---")
            appendLine(
                ProjectRefactorContextBuilder.build(
                    projectIndex,
                    selected,
                    framework,
                    fullFile = KotlinContextTrimmer.fileContextForRewrite(
                        fullKotlinFile,
                        selected,
                        contextFlags.maxFileChars,
                    ),
                    userHint = instruction,
                    includeFullFileResourceIds = contextFlags.includeFullFileResourceIds,
                ),
            )
            appendLine("--- end project context ---")
            appendLine()
        }
        appendLine("--- selected snippet (replace entirely) ---")
        appendLine(selected)
        appendLine("--- end snippet ---")
        val trimmedFile = KotlinContextTrimmer.fileContextForRewrite(
            fullKotlinFile,
            selected,
            contextFlags.maxFileChars,
        )
        if (trimmedFile.isNotBlank()) {
            appendLine()
            appendLine("--- test context (trimmed) ---")
            appendLine(trimmedFile)
        }
    }

    fun baseSystemPromptEditor(): String = buildString {
        appendLine(AutomationFailurePlaybook.systemSection())
        appendLine()
        appendLine("You edit Android Appium Kotlin test step snippets.")
        appendLine("Return ONLY the replacement Kotlin code for the selected snippet.")
        appendLine("No markdown fences, no explanation, no package/import changes.")
        appendLine("Keep indentation consistent with the selection.")
        appendLine("Never redeclare an existing val in the same method.")
        appendLine("Search placeholders: booking_search_bar_include + EditText for sendKeys.")
        appendLine("Page methods: include all required parameters (use testData.* when present).")
    }

    fun baseSystemPromptRefactor(): String = buildString {
        appendLine(AutomationFailurePlaybook.systemSection())
        appendLine()
        appendLine("You refactor Android Appium/TestNG Kotlin automation steps.")
        appendLine("Reuse Page objects, shared locators, WaitUtils/Config.resourceId from project context.")
        appendLine("Return ONLY refactored Kotlin. No markdown. No package/import blocks.")
        appendLine("Refactor EVERY selected statement — do not drop steps.")
        appendLine("Page method calls MUST include every required parameter from signatures in context.")
        appendLine("COMPILE AGAINST PAGE API ALLOWLIST in project context — never invent Page classes or methods.")
        appendLine("If SignInPage (or similar) exists in the allowlist, use it directly — do not invent AccountPage or navigation stubs.")
    }

    fun baseSystemPromptDataDrivenRefactor(skipProjectPageReuse: Boolean): String = buildString {
        appendLine(AutomationFailurePlaybook.systemSection())
        appendLine()
        appendLine("You rewrite Android Appium/TestNG Kotlin steps per the user's data-driven instruction.")
        appendLine("Return ONE complete replacement for the ENTIRE selected snippet — must compile inside the test method.")
        appendLine("Include: data class or pairs list, forEach/for loop, hoisted val ...ByOptions = listOf(...) copied from selection locators,")
        appendLine("step bodies (WaitUtils / runCatching / sendKeys / click), and if/else assertions from the instruction.")
        appendLine("Do NOT return a fragment that references undefined vals (every *ByOptions and validationCase must be declared).")
        appendLine("Preserve every AppiumBy.androidUIAutomator / resourceId string from the selected snippet (hoist to named lists).")
        appendLine("Keep // Step N: comments for each logical step inside the loop.")
        appendLine("No markdown. No package/import blocks.")
        if (skipProjectPageReuse) {
            appendLine("Do NOT call Page object methods or reuse indexed project page APIs — inline WaitUtils + AppiumBy only.")
        } else {
            appendLine("Prefer inline WaitUtils + AppiumBy from the selection unless user explicitly asked for Page reuse.")
        }
        appendLine("Unique val names; clear() before sendKeys when re-running fields in a loop.")
    }

    fun baseSystemPromptTestGenerator(): String = buildString {
        appendLine(AutomationFailurePlaybook.systemSection())
        appendLine()
        appendLine("You generate Android Appium/TestNG Kotlin test classes from manual test-case steps.")
        appendLine("Return ONE complete Kotlin source file: package, imports, class, @Test method.")
        appendLine("No markdown fences. No explanation outside code.")
        appendLine("Cover EVERY manual step in order (use // Step N: comments matching the case).")
        appendLine("COMPILE AGAINST PROJECT INDEX: only call Page methods listed under PAGE API ALLOWLIST.")
        appendLine("Never invent method names (e.g. navigateToBookTab if only openBookTab is listed).")
        appendLine("Include all parameters for page methods; use testData.* when indexed tests do.")
        appendLine("If no page method fits, use WaitUtils + Config.resourceId or indexed locator fields.")
        appendLine("Reuse BaseTest driver; do not redeclare driver.")
        appendLine("Unique val names; hoist shared page instances (e.g. val homePage = HomePage(driver)).")
    }
}