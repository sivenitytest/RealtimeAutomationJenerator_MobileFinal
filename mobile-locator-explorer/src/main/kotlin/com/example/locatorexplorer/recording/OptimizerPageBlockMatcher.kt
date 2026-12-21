package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.LocatorKeyExtractor

/**
 * Maps recorded step blocks to pages and page method names.
 */
object OptimizerPageBlockMatcher {

    fun findBlockForMethodName(methodName: String, blocks: List<String>): String? {
        blocks.firstOrNull { RecordedBlockLift.inferMethodName(it) == methodName }?.let { return it }
        val hints = resourceIdHintsForMethod(methodName)
        if (hints.isEmpty()) return null
        return blocks.firstOrNull { block ->
            val blob = block.lowercase()
            hints.any { hint -> blob.contains(hint) }
        }
    }

    fun resourceIdHintsForMethod(methodName: String): List<String> = when (methodName) {
        "enterMemberNumber" -> listOf("member_number_input", "activate_my_account_member_number")
        "enterFirstName" -> listOf("first_name_input", "first_name")
        "enterLastName" -> listOf("last_name_input", "last_name")
        "enterEmail" -> listOf("email")
        "enterPassword" -> listOf("password")
        "tapContinue" -> listOf("continue_button", "_continue")
        "tapNeedHelp" -> listOf("sign_in_need_help", "need_help")
        "tapNeedToActivateAccount" -> listOf(
            "need_help_create_password",
            "need to activate your account",
        )
        "verifyCollapsibleHeaderDisplayed" -> listOf("collapsable_header", "collapsible_header")
        "pressDeviceBack" -> listOf("press back", "androidkey.back", "navigate().back")
        else -> inferHintsFromCamelMethod(methodName)
    }

    private fun inferHintsFromCamelMethod(methodName: String): List<String> {
        val raw = when {
            methodName.startsWith("enter", ignoreCase = true) ->
                methodName.removePrefix("enter")
            methodName.startsWith("tap", ignoreCase = true) ->
                methodName.removePrefix("tap")
            methodName.startsWith("verify", ignoreCase = true) ->
                methodName.removePrefix("verify")
            methodName.startsWith("press", ignoreCase = true) ->
                methodName.removePrefix("press")
            else -> return emptyList()
        }.replace(Regex("([a-z])([A-Z])"), "$1_$2").lowercase()
        return listOf(raw, "${raw}_input", raw.replace('_', ' '), raw.replace("device_", ""))
    }

    fun matchBlocksForPage(
        page: FlowOptimizerResponseParser.ProposedPage,
        blocks: List<String>,
    ): List<String> {
        val pageIds = LocatorKeyExtractor.resourceIdsFromText(page.source)
            .map { LocatorKeyExtractor.simpleName(it) }
            .toSet()
        val classHint = page.className.removeSuffix("Page").lowercase()

        val scored = blocks.mapNotNull { block ->
            val blockIds = LocatorKeyExtractor.resourceIdsFromText(block)
                .map { LocatorKeyExtractor.simpleName(it) }
            val overlap = blockIds.count { id -> pageIds.any { pid -> idsMatch(id, pid) } }
            val blobOverlap = blockIds.count { id ->
                page.source.lowercase().contains(id.lowercase())
            }
            val hintScore = if (classHintBlockMatch(classHint, block)) 2 else 0
            val total = overlap + blobOverlap + hintScore
            if (total > 0) block to total else null
        }.sortedByDescending { it.second }

        val overlapBlocks = if (scored.isNotEmpty()) {
            scored.map { it.first }
        } else {
            emptyList()
        }
        val hintBlocks = blocks.filter { block -> classHintBlockMatch(classHint, block) }
        return (overlapBlocks + hintBlocks).distinct()
    }

    fun expandBlocksForDeclaredMethods(
        page: FlowOptimizerResponseParser.ProposedPage,
        matched: List<String>,
        candidateBlocks: List<String>,
        compositeMethodName: String?,
    ): List<String> {
        val result = matched.toMutableList()
        val declared = OptimizerPageStubDetector.parsePageMethods(page.source)
        val actionMethods = declared.filter { method ->
            if (method.name == compositeMethodName) return@filter false
            if (method.isActionMethod) return@filter true
            method.isStub
        }
        for (method in actionMethods) {
            val hasBlock = result.any { block ->
                blockMapsToMethodName(block, method.name)
            }
            if (hasBlock && !method.isStub) continue
            val pool = candidateBlocks.filter { it !in result }
            val block = findBlockForMethodName(method.name, pool)
                ?: if (method.isStub) findBlockForMethodName(method.name, candidateBlocks) else null
            if (block != null && block !in result) {
                result += block
            }
        }
        for (method in declared.filter { it.isStub }) {
            if (result.any { blockMapsToMethodName(it, method.name) }) continue
            findBlockForMethodName(method.name, candidateBlocks.filter { it !in result })?.let { result += it }
        }
        return result.distinct()
    }

    fun blockMapsToMethodName(block: String, methodName: String): Boolean {
        if (RecordedBlockLift.inferMethodName(block) == methodName) return true
        val hints = resourceIdHintsForMethod(methodName)
        if (hints.isEmpty()) return false
        val blob = block.lowercase()
        return hints.any { blob.contains(it) }
    }

    fun classHintBlockMatch(classHint: String, block: String): Boolean {
        val blob = block.lowercase()
        return when {
            classHint.contains("activateaccount") ->
                blob.contains("activate_my_account") || blob.contains("first_name_input") ||
                    blob.contains("last_name_input") || blob.contains("member_number")
            classHint.contains("signinhelp") ->
                blob.contains("sign_in_need_help") || blob.contains("need_help_create_password") ||
                    blob.contains("need to activate")
            classHint == "signin" || classHint.contains("signin") && !classHint.contains("help") ->
                blob.contains("collapsable_header") || blob.contains("sign_in") ||
                    blob.contains("press back") || blob.contains("androidkey.back")
            else -> false
        }
    }

    fun idsMatch(a: String, b: String): Boolean =
        a == b || a.contains(b, ignoreCase = true) || b.contains(a, ignoreCase = true)
}