package com.example.locatorexplorer.recording

import com.example.locatorexplorer.debug.GeminiTieredChat
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/** Contract optimizer path when selection contains a data-driven validation loop. */
object OptimizerDataDrivenContractPipeline {

    private const val ACTIVATE_PAGE = "ActivateAccountPage"
    private const val DEFAULT_CASES_LIST = "activateAccountValidationCases"
    private const val DEFAULT_PAGE_VAR = "activateAccountPage"

    data class MarkedRegionBuild(
        val proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        val testBodyChunk: String,
        val pageMethods: List<OptimizerBlockClassifier.Outcome.PageMethod>,
        val extraImports: Set<String>,
        val warnings: List<String>,
    )

    data class PostLoopTailBuild(
        val proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        val testBodyChunk: String,
        val outcomes: List<OptimizerBlockClassifier.Outcome>,
        val extraImports: Set<String>,
        val warnings: List<String>,
    )

    /** Lifts one marked data-driven region onto [forcedPageClass] (page-region optimizer). */
    fun buildMarkedDataDrivenRegion(
        parsed: OptimizerDataDrivenRegion.Parsed,
        forcedPageClass: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        progress: GeminiTieredChat.Progress?,
    ): MarkedRegionBuild {
        progress?.update("Contract optimizer: marked region $forcedPageClass…")
        val warnings = mutableListOf<String>()
        val pageClass = forcedPageClass.trim().ifBlank { ACTIVATE_PAGE }
        val innerPageMethods = parsed.innerStepBlocks.map { block ->
            val step = OptimizerExecutableSelection.stepNumber(block)
            val method = inferDataDrivenStepMethodName(block)
            OptimizerBlockClassifier.Outcome.PageMethod(
                stepNum = step,
                pageClass = pageClass,
                methodName = method,
                block = block,
                testCallArgs = loopCallArg(method, block),
            )
        }
        val footerMethods = buildFooterPageMethods(parsed.loopFooter, pageClass)
        val allPageMethods = innerPageMethods + footerMethods

        val byPage = mapOf(pageClass to allPageMethods)
        var pages = OptimizerContractPageBuilder.buildPages(
            byPage,
            framework,
            projectIndex,
            mergeDistinctMethodBodies = false,
            loopHoists = parsed.loopHoists,
        )
        pages = pages.map { page ->
            val src = KotlinCodegenQuality.polishGeneratedKotlin(
                page.source,
                framework,
                preserveDataDrivenWholeBlock = true,
            ).code
            page.copy(source = src)
        }

        val preamble = OptimizerDataDrivenRegion.preambleDeclarationsOnly(parsed.preambleRaw)
        val casesList = validationCasesListName(parsed.preambleRaw)
        val pageVar = OptimizerPageRegionNames.pageVarName(pageClass)
        val loopBody = buildLoopBody(
            innerPageMethods,
            footerMethods,
            parsed.loopFooter,
            casesListName = casesList,
            pageVar = pageVar,
        )
        val chunk = buildString {
            appendLine("val $pageVar = $pageClass(driver)")
            if (preamble.isNotBlank()) {
                appendLine()
                append(preamble)
            }
            appendLine()
            append(loopBody)
        }.trimEnd()

        validateNoValidationCaseInPages(pages, warnings)
        return MarkedRegionBuild(
            proposedPages = pages,
            testBodyChunk = chunk,
            pageMethods = allPageMethods,
            extraImports = footerImports(footerMethods),
            warnings = warnings,
        )
    }

    /**
     * Steps after a data-driven `forEach` in the same page region (e.g. activate password steps 8–10).
     */
    fun buildPostLoopTail(
        postLoopSelection: String,
        forcedPageClass: String?,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        progress: GeminiTieredChat.Progress?,
    ): PostLoopTailBuild? {
        val trimmed = postLoopSelection.trim()
        if (trimmed.isBlank()) return null
        val blocks = OptimizerExecutableSelection.splitExecutableBlocks(trimmed)
        val warnings = mutableListOf<String>()
        if (blocks.isEmpty()) {
            warnings += "Post-loop segment had no executable step blocks"
            return PostLoopTailBuild(emptyList(), "", emptyList(), emptySet(), warnings)
        }
        progress?.update("Contract optimizer: post-loop ${blocks.size} step(s)…")
        val defaultPage = forcedPageClass?.trim().orEmpty().ifBlank { ACTIVATE_PAGE }
        var outcomes = sortOutcomesByStep(OptimizerBlockClassifier.classify(blocks, projectIndex))
        outcomes = outcomes.map { outcome ->
            when (outcome) {
                is OptimizerBlockClassifier.Outcome.PageMethod -> {
                    val page = if (outcome.pageClass == "RecordedFlowPage" || forcedPageClass != null) {
                        forcedPageClass ?: defaultPage
                    } else {
                        outcome.pageClass
                    }
                    outcome.copy(pageClass = page)
                }
                else -> outcome
            }
        }
        val (body, imports) = OptimizerContractTestAssembler.buildTestBodyFromOutcomes(
            outcomes,
            projectIndex,
            emptyList(),
        )
        warnings += "Post-loop steps preserved: ${blocks.size} block(s) on $defaultPage"
        return PostLoopTailBuild(emptyList(), body, outcomes, imports, warnings)
    }

    fun validationCasesListName(preambleOrRaw: String): String {
        val m = Regex("""val\s+(\w+ValidationCases)\s*=\s*listOf""").find(preambleOrRaw)
        return m?.groupValues?.get(1) ?: DEFAULT_CASES_LIST
    }

    fun optimize(
        parsed: OptimizerDataDrivenRegion.Parsed,
        selectedFlow: String,
        framework: FrameworkExportProfile,
        projectIndex: ProjectKotlinIndex,
        testClassName: String,
        recordingLabel: String,
        progress: GeminiTieredChat.Progress?,
    ): KotlinFlowOptimizer.Result {
        progress?.update("Contract optimizer: data-driven loop…")
        val warnings = mutableListOf<String>()
        warnings += "Data-driven region preserved; inner steps lifted to page methods"

        val preBlocks = if (parsed.preLoopSelection.isBlank()) {
            emptyList()
        } else {
            OptimizerExecutableSelection.splitExecutableBlocks(parsed.preLoopSelection)
        }
        val preOutcomes = sortOutcomesByStep(OptimizerBlockClassifier.classify(preBlocks, projectIndex))

        val innerPageMethods = parsed.innerStepBlocks.map { block ->
            val step = OptimizerExecutableSelection.stepNumber(block)
            val page = OptimizerBlockClassifier.inferPageClass(block, projectIndex).let { inferred ->
                if (inferred == "RecordedFlowPage" || !inferred.contains("Activate", ignoreCase = true)) {
                    resolveActivatePage(projectIndex)
                } else {
                    inferred
                }
            }
            val method = inferDataDrivenStepMethodName(block)
            OptimizerBlockClassifier.Outcome.PageMethod(
                stepNum = step,
                pageClass = page,
                methodName = method,
                block = block,
                testCallArgs = loopCallArg(method, block),
            )
        }

        val footerMethods = buildFooterPageMethods(parsed.loopFooter, resolveActivatePage(projectIndex))
        val allPageMethods = innerPageMethods + footerMethods
        val activatePageClass = innerPageMethods.firstOrNull()?.pageClass
            ?: footerMethods.firstOrNull()?.pageClass
            ?: ACTIVATE_PAGE
        val postOutcomes = classifyPostLoopOutcomes(
            parsed.postLoopSelection,
            projectIndex,
            activatePageClass,
        )
        val postPageMethods = postOutcomes.filterIsInstance<OptimizerBlockClassifier.Outcome.PageMethod>()

        val byPage = (
            preOutcomes.filterIsInstance<OptimizerBlockClassifier.Outcome.PageMethod>() +
                allPageMethods +
                postPageMethods
            ).groupBy { it.pageClass }
        val indexedPre = preOutcomes.filterIsInstance<OptimizerBlockClassifier.Outcome.IndexedReuse>()
        val utilitiesPre = preOutcomes.filterIsInstance<OptimizerBlockClassifier.Outcome.DriverUtility>()

        progress?.update("Contract optimizer: lifting page methods…")
        var pages = OptimizerContractPageBuilder.buildPages(
            byPage,
            framework,
            projectIndex,
            mergeDistinctMethodBodies = false,
            loopHoists = parsed.loopHoists,
        )
        pages = pages.map { page ->
            val src = KotlinCodegenQuality.polishGeneratedKotlin(page.source, framework, preserveDataDrivenWholeBlock = true).code
            page.copy(source = src)
        }

        val preamble = OptimizerDataDrivenRegion.preambleDeclarationsOnly(parsed.preambleRaw)
        val loopBody = buildLoopBody(
            innerPageMethods,
            footerMethods,
            parsed.loopFooter,
            casesListName = validationCasesListName(parsed.preambleRaw),
            pageVar = DEFAULT_PAGE_VAR,
        )
        val preBody = OptimizerContractTestAssembler.buildTestBodyFromOutcomes(
            sortOutcomesByStep(utilitiesPre + indexedPre + preOutcomes.filterIsInstance<OptimizerBlockClassifier.Outcome.PageMethod>()),
            projectIndex,
            pages,
        )
        val postBodyBuild = if (postOutcomes.isEmpty()) {
            null
        } else {
            OptimizerContractTestAssembler.buildTestBodyFromOutcomes(
                sortOutcomesByStep(postOutcomes),
                projectIndex,
                pages,
            )
        }
        val combinedBody = buildString {
            append(preBody.first.trimEnd())
            if (activatePageClass.isNotBlank()) {
                appendLine()
                appendLine("val activateAccountPage = $activatePageClass(driver)")
            }
            if (preamble.isNotBlank()) {
                appendLine()
                append(preamble)
            }
            appendLine()
            append(loopBody)
            postBodyBuild?.first?.takeIf { it.isNotBlank() }?.let { postBody ->
                appendLine()
                append(
                    OptimizerContractTestAssembler.stripRedundantPageVarDeclarations(
                        postBody,
                        toString(),
                    ),
                )
            }
        }.trimEnd()

        val postImports = postBodyBuild?.second.orEmpty()

        var testCode = OptimizerContractTestAssembler.wrapDataDrivenTestFile(
            testBody = combinedBody,
            testClassName = testClassName,
            framework = framework,
            index = projectIndex,
            proposedPages = pages,
            recordingLabel = recordingLabel,
            extraImports = preBody.second + footerImports(footerMethods) + postImports,
        )

        if (postOutcomes.isNotEmpty()) {
            warnings += "Post-loop steps preserved after validation forEach (${postPageMethods.size} call(s))"
        }

        warnings += OptimizerContractValidator.validate(
            preOutcomes + allPageMethods + postPageMethods,
            pages,
            testCode,
        )
        validateNoValidationCaseInPages(pages, warnings)

        val planText = buildString {
            appendLine("--- Contract-first (data-driven hybrid) ---")
            appendLine("Pre-loop steps: ${preBlocks.size}; inner loop steps: ${parsed.innerStepBlocks.size}")
            preOutcomes.forEach { o -> appendLine(describeOutcome(o)) }
            allPageMethods.forEach { pm ->
                appendLine("Loop: ${pm.pageClass}.${pm.methodName}(${pm.testCallArgs ?: ""})")
            }
            postOutcomes.forEach { o -> appendLine(describeOutcome(o)) }
        }.trim()

        return KotlinFlowOptimizer.Result(
            planText = planText,
            optimizedTest = testCode,
            proposedPages = pages,
            warnings = warnings.distinct(),
            source = "optimizer+contract+data-driven",
            modelUsed = "deterministic",
        )
    }

    private fun buildLoopBody(
        innerMethods: List<OptimizerBlockClassifier.Outcome.PageMethod>,
        footerMethods: List<OptimizerBlockClassifier.Outcome.PageMethod>,
        rawFooter: String,
        casesListName: String = DEFAULT_CASES_LIST,
        pageVar: String = DEFAULT_PAGE_VAR,
    ): String {
        val lines = mutableListOf<String>()
        lines += "        $casesListName.forEach { validationCase ->"
        for (pm in innerMethods) {
            pm.stepNum?.let { lines += "            // Step $it" }
            val args = pm.testCallArgs ?: ""
            lines += if (args.isBlank()) {
                "            $pageVar.${pm.methodName}()"
            } else {
                "            $pageVar.${pm.methodName}($args)"
            }
        }
        if (footerMethods.isNotEmpty()) {
            lines += rewriteFooterTestLines(rawFooter, pageVar, footerMethods)
        } else if (rawFooter.isNotBlank()) {
            rawFooter.lines().forEach { line ->
                lines += "            ${line.trimStart()}"
            }
        }
        lines += "        }"
        return lines.joinToString("\n")
    }

    private fun rewriteFooterTestLines(
        rawFooter: String,
        pageVar: String,
        footerMethods: List<OptimizerBlockClassifier.Outcome.PageMethod>,
    ): List<String> {
        val out = mutableListOf<String>()
        val hasMismatch = rawFooter.contains("expectedMismatchMessage") &&
            footerMethods.any { it.methodName == "assertMismatchMessage" }
        val hasSuccess = rawFooter.contains("expectSuccessAfterContinue") &&
            footerMethods.any { it.methodName == "waitForSuccessText" }
        when {
            hasMismatch && hasSuccess -> {
                out += "            if (validationCase.expectedMismatchMessage != null) {"
                out += "                $pageVar.assertMismatchMessage(validationCase.expectedMismatchMessage)"
                out += "            } else if (validationCase.expectSuccessAfterContinue) {"
                out += "                validationCase.expectedSuccessUiText?.let { successUiText ->"
                out += "                    $pageVar.waitForSuccessText(successUiText)"
                out += "                }"
                out += "            }"
            }
            hasMismatch -> {
                out += "            if (validationCase.expectedMismatchMessage != null) {"
                out += "                $pageVar.assertMismatchMessage(validationCase.expectedMismatchMessage)"
                out += "            }"
            }
            hasSuccess -> {
                out += "            if (validationCase.expectSuccessAfterContinue) {"
                out += "                validationCase.expectedSuccessUiText?.let { successUiText ->"
                out += "                    $pageVar.waitForSuccessText(successUiText)"
                out += "                }"
                out += "            }"
            }
        }
        if (out.isEmpty() && rawFooter.isNotBlank()) {
            rawFooter.lines().mapTo(out) { "            ${it.trimStart()}" }
        }
        return out
    }

    private fun buildFooterPageMethods(
        footer: String,
        pageClass: String,
    ): List<OptimizerBlockClassifier.Outcome.PageMethod> {
        if (footer.isBlank()) return emptyList()
        val page = pageClass
        val out = mutableListOf<OptimizerBlockClassifier.Outcome.PageMethod>()
        if (footer.contains("expectedMismatchMessage")) {
            val block = buildString {
                appendLine("run {")
                appendLine("    val mismatchEl = WaitUtils.visible(")
                appendLine("        driver,")
                appendLine("        AppiumBy.androidUIAutomator(")
                appendLine(uiAutomatorTextLine("expectedMessage", indent = "            "))
                appendLine("        ),")
                appendLine("        timeoutSeconds = 10,")
                appendLine("    )")
                appendLine("    Assert.assertEquals(expectedMessage, mismatchEl.text.trim(), \"Mismatch message text\")")
                appendLine("}")
            }
            out += OptimizerBlockClassifier.Outcome.PageMethod(
                stepNum = null,
                pageClass = page,
                methodName = "assertMismatchMessage",
                block = block,
                testCallArgs = null,
            )
        }
        if (footer.contains("expectSuccessAfterContinue")) {
            val block = buildString {
                appendLine("run {")
                appendLine("    WaitUtils.visible(")
                appendLine("        driver,")
                appendLine("        AppiumBy.androidUIAutomator(")
                appendLine(uiAutomatorTextLine("successUiText", indent = "            "))
                appendLine("        ),")
                appendLine("        timeoutSeconds = 14,")
                appendLine("    )")
                appendLine("}")
            }
            out += OptimizerBlockClassifier.Outcome.PageMethod(
                stepNum = null,
                pageClass = page,
                methodName = "waitForSuccessText",
                block = block,
                testCallArgs = null,
            )
        }
        return out
    }

    private fun footerImports(footer: List<OptimizerBlockClassifier.Outcome.PageMethod>): Set<String> {
        if (footer.any { it.methodName == "assertMismatchMessage" }) {
            return setOf("org.testng.Assert")
        }
        return emptySet()
    }

    private fun loopCallArg(methodName: String, block: String): String? {
        loopCallArgForMethod(methodName)?.let { return it }
        return when {
            block.contains("validationCase.memberNumber") -> "validationCase.memberNumber"
            block.contains("validationCase.firstName") -> "validationCase.firstName"
            block.contains("validationCase.lastName") -> "validationCase.lastName"
            block.contains("validationCase.passwordInput") -> "validationCase.passwordInput"
            block.contains("validationCase.confirmPasswordInput") -> "validationCase.confirmPasswordInput"
            else -> null
        }
    }

    private fun loopCallArgForMethod(methodName: String): String? = when (methodName) {
        "enterMemberNumber" -> "validationCase.memberNumber"
        "enterFirstName" -> "validationCase.firstName"
        "enterLastName" -> "validationCase.lastName"
        "enterPassword" -> "validationCase.passwordInput"
        "enterConfirmPassword" -> "validationCase.confirmPasswordInput"
        "tapContinue", "tapSubmit" -> null
        else -> null
    }

    internal fun inferDataDrivenStepMethodName(block: String): String {
        when {
            block.contains("validationCase.memberNumber") -> return "enterMemberNumber"
            block.contains("validationCase.firstName") -> return "enterFirstName"
            block.contains("validationCase.lastName") -> return "enterLastName"
            block.contains("validationCase.passwordInput") -> return "enterPassword"
            block.contains("validationCase.confirmPasswordInput") -> return "enterConfirmPassword"
        }
        val hoistBlob = RecordedBlockLift.extractHoistDeclarations(block).values.joinToString("\n")
        val enriched = block + "\n" + hoistBlob
        val blob = enriched.lowercase()
        when {
            block.contains("sendKeys", ignoreCase = true) && blob.contains("member_number") -> return "enterMemberNumber"
            block.contains("sendKeys", ignoreCase = true) && blob.contains("first_name") -> return "enterFirstName"
            block.contains("sendKeys", ignoreCase = true) && blob.contains("last_name") -> return "enterLastName"
            (block.contains("click", ignoreCase = true) || blob.contains("clickable")) &&
                blob.contains("continue") -> return "tapContinue"
            (block.contains("click", ignoreCase = true) || blob.contains("clickable")) &&
                (blob.contains("submit") || blob.contains("step_two_submit")) -> return "tapSubmit"
            block.contains("sendKeys", ignoreCase = true) && blob.contains("password_input") &&
                !blob.contains("confirm") -> return "enterPassword"
            block.contains("sendKeys", ignoreCase = true) && blob.contains("confirm_password") ->
                return "enterConfirmPassword"
        }
        return OptimizerBlockMethodNaming.inferMethodName(enriched)
    }

    private fun classifyPostLoopOutcomes(
        postLoopSelection: String,
        projectIndex: ProjectKotlinIndex,
        defaultPageClass: String,
    ): List<OptimizerBlockClassifier.Outcome> {
        if (postLoopSelection.isBlank()) return emptyList()
        val blocks = OptimizerExecutableSelection.splitExecutableBlocks(postLoopSelection)
        if (blocks.isEmpty()) return emptyList()
        return sortOutcomesByStep(OptimizerBlockClassifier.classify(blocks, projectIndex)).map { outcome ->
            when (outcome) {
                is OptimizerBlockClassifier.Outcome.PageMethod -> {
                    val page = if (outcome.pageClass == "RecordedFlowPage") defaultPageClass else outcome.pageClass
                    outcome.copy(pageClass = page)
                }
                else -> outcome
            }
        }
    }

    private fun sortOutcomesByStep(outcomes: List<OptimizerBlockClassifier.Outcome>): List<OptimizerBlockClassifier.Outcome> =
        outcomes.sortedWith(
            compareBy<OptimizerBlockClassifier.Outcome> { it.stepNum ?: Int.MAX_VALUE }
                .thenBy { it::class.simpleName.orEmpty() },
        )

    private fun resolveActivatePage(index: ProjectKotlinIndex): String {
        val pages = index.classes.filter { it.simpleName.endsWith("Page") }.map { it.simpleName }.toSet()
        return when {
            ACTIVATE_PAGE in pages -> ACTIVATE_PAGE
            "AccountActivationPage" in pages -> "AccountActivationPage"
            else -> ACTIVATE_PAGE
        }
    }

    private fun describeOutcome(o: OptimizerBlockClassifier.Outcome): String = when (o) {
        is OptimizerBlockClassifier.Outcome.PageMethod ->
            "Step ${o.stepNum ?: "?"}: ${o.pageClass}.${o.methodName}()"
        is OptimizerBlockClassifier.Outcome.IndexedReuse ->
            "Step ${o.stepNum ?: "?"}: REUSE ${o.pageClass}.${o.methodName}()"
        is OptimizerBlockClassifier.Outcome.DriverUtility ->
            "Step ${o.stepNum ?: "?"}: utility"
    }

    private fun uiAutomatorTextLine(paramName: String, indent: String): String =
        indent + "\"\"\"new UiSelector().text(\"" + '$' + paramName + "\")\"\"\","

    private fun validateNoValidationCaseInPages(
        pages: List<FlowOptimizerResponseParser.ProposedPage>,
        warnings: MutableList<String>,
    ) {
        for (page in pages) {
            if (page.source.contains("validationCase")) {
                warnings += "${page.className} still references validationCase — fix parameterization"
            }
        }
    }
}