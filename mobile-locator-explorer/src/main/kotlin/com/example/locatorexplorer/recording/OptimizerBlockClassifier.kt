package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.LocatorKeyExtractor
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.replay.PageMethodCallParser

/**
 * Maps each recorded step block to page method, indexed reuse, or driver utility.
 */
object OptimizerBlockClassifier {

    sealed class Outcome {
        abstract val stepNum: Int?

        data class PageMethod(
            override val stepNum: Int?,
            val pageClass: String,
            val methodName: String,
            val block: String,
            val testCallArgs: String?,
        ) : Outcome()

        data class IndexedReuse(
            override val stepNum: Int?,
            val pageClass: String,
            val methodName: String,
            val argsInside: String,
        ) : Outcome()

        data class DriverUtility(
            override val stepNum: Int?,
            val kotlinLine: String,
            val extraImports: Set<String> = emptySet(),
        ) : Outcome()
    }

    fun classify(blocks: List<String>, index: ProjectKotlinIndex): List<Outcome> {
        val results = mutableListOf<Outcome>()
        for (block in blocks) {
            val step = OptimizerExecutableSelection.stepNumber(block)
            when {
                RecordedBlockLift.isDriverUtilityOnly(block) -> {
                    val line = keyboardLine(index)
                    results += Outcome.DriverUtility(step, line, keyboardImports(index))
                }
                RecordedBlockLift.isIndexedPageCallOnly(block) -> {
                    val call = PageMethodCallParser.parsePrimary(block)
                        ?: error("Expected indexed page call in block")
                    results += Outcome.IndexedReuse(
                        stepNum = step,
                        pageClass = call.pageClass,
                        methodName = call.methodName,
                        argsInside = call.argsInside,
                    )
                }
                else -> {
                    val reuse = tryIndexedMethodReuse(block, index)
                    if (reuse != null) {
                        results += Outcome.IndexedReuse(
                            stepNum = step,
                            pageClass = reuse.pageClass,
                            methodName = reuse.methodName,
                            argsInside = reuse.argsInside,
                        )
                    } else {
                        val page = inferPageClass(block, index)
                        val method = OptimizerBlockMethodNaming.inferMethodName(block)
                        val args = inferTestCallArgs(block, method)
                        results += Outcome.PageMethod(step, page, method, block, args)
                    }
                }
            }
        }
        return results
    }

    private fun tryIndexedMethodReuse(block: String, index: ProjectKotlinIndex): Outcome.IndexedReuse? {
        val ids = LocatorKeyExtractor.resourceIdsFromText(block).map { LocatorKeyExtractor.simpleName(it) }.toSet()
        if (ids.isEmpty()) return null
        val isClick = block.contains("clickable", ignoreCase = true) || block.contains(".click()")
        val isSendKeys = block.contains("sendKeys", ignoreCase = true)
        val isVisible = block.contains("visible", ignoreCase = true) && !isClick

        val candidates = index.methods.filter { m ->
            m.isPublic && m.className.endsWith("Page") &&
                m.resourceIds.any { id -> ids.contains(id) || ids.contains(LocatorKeyExtractor.simpleName(id)) }
        }.filter { m ->
            when {
                isSendKeys -> m.callsSendKeys || m.methodName.startsWith("enter", ignoreCase = true)
                isClick -> m.methodName.startsWith("tap", ignoreCase = true) ||
                    m.methodName.startsWith("open", ignoreCase = true) ||
                    m.methodName.contains("click", ignoreCase = true)
                isVisible -> m.methodName.startsWith("verify", ignoreCase = true) ||
                    m.methodName.startsWith("wait", ignoreCase = true) ||
                    !m.callsSendKeys
                else -> true
            }
        }
        val best = candidates.maxByOrNull { m -> m.resourceIds.count { ids.contains(LocatorKeyExtractor.simpleName(it)) } }
            ?: return null
        if (best.resourceIds.none { ids.contains(LocatorKeyExtractor.simpleName(it)) }) return null
        return Outcome.IndexedReuse(
            stepNum = null,
            pageClass = best.className,
            methodName = best.methodName,
            argsInside = "",
        )
    }

    internal fun inferPageClass(block: String, index: ProjectKotlinIndex): String {
        tryIndexedMethodReuse(block, index)?.pageClass?.let { return it }

        val blob = block.lowercase()
        val ids = LocatorKeyExtractor.resourceIdsFromText(block)
            .map { LocatorKeyExtractor.simpleName(it).lowercase() }

        fun hasId(vararg tokens: String): Boolean =
            tokens.any { t -> ids.any { id -> id.contains(t) } || blob.contains(t) }

        when {
            hasId("home_signed_out", "signin_or_join") ->
                return resolvePageName("LandingPage", index)
            hasId("sign_in_need_help", "need_help_create_password") ||
                blob.contains("need to activate your account") ->
                return resolvePageName("SignInHelpPage", index)
            hasId(
                "activate_my_account",
                "member_number_input",
                "first_name_input",
                "last_name_input",
                "password_input",
                "confirm_password_input",
                "activate_my_account_step_two",
                "notification_close",
                "mfa_nudge_close",
            ) || (hasId("account") && hasId("activate")) ->
                return resolvePageName("ActivateAccountPage", index)
            hasId("account") && block.contains("click", ignoreCase = true) ->
                return resolvePageName("ActivateAccountPage", index)
            hasId(
                "profile_image",
                "elite_status",
                "profile_hub",
                "new_password_edit",
                "confirm_change_password",
                "button_text_view",
            ) || blob.contains("security") ->
                return resolvePageName("ProfilePage", index)
            else -> {
                val byMethod = index.methods
                    .filter { m -> m.isPublic && m.className.endsWith("Page") }
                    .filter { m ->
                        m.resourceIds.any { id -> ids.contains(LocatorKeyExtractor.simpleName(id).lowercase()) }
                    }
                    .maxByOrNull { it.resourceIds.size }
                if (byMethod != null) return byMethod.className
            }
        }
        return resolvePageName("RecordedFlowPage", index)
    }

    private fun resolvePageName(preferred: String, index: ProjectKotlinIndex): String {
        val pages = index.classes.filter { it.kind == ClassKind.PAGE }.map { it.simpleName }.toSet()
        if (preferred in pages) return preferred
        return when (preferred) {
            "SignInHelpPage" -> pages.firstOrNull { it.contains("SignInHelp", ignoreCase = true) } ?: preferred
            "PostJoinNudgesPage" -> pages.firstOrNull { it.contains("Nudge", ignoreCase = true) } ?: preferred
            "RecordedFlowPage" -> pages.firstOrNull() ?: "RecordedFlowPage"
            else -> preferred
        }
    }

    private fun inferTestCallArgs(block: String, methodName: String): String? {
        if (!block.contains("sendKeys", ignoreCase = true)) return null
        val testData = Regex("""sendKeys\(\s*(testData\.\w+)\s*\)""").find(block)?.groupValues?.get(1)
        if (testData != null) return testData
        val literal = Regex("""sendKeys\(\s*"([^"]*)"\s*\)""").find(block)?.groupValues?.get(1)
        if (literal != null) {
            val param = RecordedBlockLift.sendKeysParameterName(methodName)
            return if (param != null) "\"$literal\"" else null
        }
        return null
    }

    private fun keyboardLine(index: ProjectKotlinIndex): String {
        val util = index.utilities.firstOrNull {
            it.objectName.contains("Keyboard", ignoreCase = true)
        }
        return if (util != null) {
            "${util.objectName}.hideKeyboard(driver)"
        } else {
            "runCatching { (driver as io.appium.java_client.android.AndroidDriver).hideKeyboard() }"
        }
    }

    private fun keyboardImports(index: ProjectKotlinIndex): Set<String> {
        val util = index.utilities.firstOrNull {
            it.objectName.contains("Keyboard", ignoreCase = true)
        } ?: return emptySet()
        return setOf("${util.packageName}.${util.objectName}")
    }
}