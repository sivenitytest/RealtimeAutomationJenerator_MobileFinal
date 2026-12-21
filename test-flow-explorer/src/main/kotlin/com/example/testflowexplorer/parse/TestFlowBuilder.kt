package com.example.testflowexplorer.parse

import com.example.testflowexplorer.model.DiscoveredTest
import com.example.testflowexplorer.model.FlowNode
import com.example.testflowexplorer.model.FlowNodeKind
import com.example.testflowexplorer.model.TestFlowResult
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtStringTemplateExpression
import org.jetbrains.kotlin.psi.psiUtil.getCallNameExpression
import org.jetbrains.kotlin.psi.psiUtil.startOffset
import java.nio.file.Path

class TestFlowBuilder(
    private val index: KotlinSourceIndex,
) {

  private val expandStack = mutableSetOf<String>()

  fun buildForQuery(query: String, discovered: List<DiscoveredTest>): TestFlowResult {
    val match = resolveTest(query, discovered)
        ?: error(
            "No test matched '$query'. Use method name, class.method, or part of @Test description.",
        )
    val file = index.ktFile(match.sourceFile)
    val testClass = file.declarations.filterIsInstance<KtClass>()
        .firstOrNull { it.name == match.className }
        ?: error("Class ${match.className} not found in ${match.sourceFile}")
    val testFn = testClass.declarations.filterIsInstance<KtNamedFunction>()
        .firstOrNull { it.name == match.methodName }
        ?: error("Method ${match.methodName} not found")

    val lifecycle = buildLifecycleNodes(testClass)
    val mainSteps = analyzeBlock(testFn.bodyExpression as? KtBlockExpression, match.sourceFile, depth = 0)

    val root = FlowNode(
        kind = FlowNodeKind.TEST,
        title = "${match.className}.${match.methodName}",
        detail = buildString {
            if (match.description.isNotBlank()) appendLine(match.description.trim())
            append("Source: ${match.sourceFile.fileName}")
        }.trim(),
        sourceFile = match.sourceFile,
        sourceLine = testFn.lineNumber(),
        children = lifecycle + mainSteps,
    )
    return TestFlowResult(
        testClass = match.className,
        testMethod = match.methodName,
        testDescription = match.description,
        sourceFile = match.sourceFile,
        root = root,
    )
  }

  private fun resolveTest(query: String, discovered: List<DiscoveredTest>): DiscoveredTest? {
    val q = normalizeTestQuery(query)
    if (q.isEmpty()) return null
    discovered.firstOrNull { displayLabel(it).equals(query.trim(), ignoreCase = true) }?.let { return it }
    discovered.firstOrNull { it.methodName.equals(q, ignoreCase = true) }?.let { return it }
    discovered.firstOrNull { "${it.className}.${it.methodName}".equals(q, ignoreCase = true) }?.let { return it }
    discovered.firstOrNull { it.className.equals(q, ignoreCase = true) }?.let { return it }
    discovered.filter { it.className.equals(q, ignoreCase = true) }.let { sameClass ->
      if (sameClass.size == 1) return sameClass.single()
      if (sameClass.isNotEmpty()) return sameClass.first()
    }
    return discovered.firstOrNull {
        it.methodName.contains(q, ignoreCase = true) ||
            it.className.contains(q, ignoreCase = true) ||
            it.description.contains(q, ignoreCase = true) ||
            displayLabel(it).contains(q, ignoreCase = true)
    }
  }

  companion object {
    fun normalizeTestQuery(query: String): String =
        query.trim().substringBefore(" — ").trim().ifEmpty { query.trim() }

    fun displayLabel(test: DiscoveredTest): String =
        if (test.description.isNotBlank()) {
            "${test.methodName} — ${test.description}"
        } else {
            "${test.className}.${test.methodName}"
        }
  }

  private fun buildLifecycleNodes(testClass: KtClass): List<FlowNode> {
    val bases = testClass.superTypeListEntries.mapNotNull { it.typeReference?.text }
    val baseName = bases.firstOrNull()?.substringAfterLast('.') ?: return emptyList()
    val base = index.findClass(baseName) ?: return emptyList()
    val (_, baseClass) = base
    val nodes = mutableListOf<FlowNode>()
    baseClass.declarations.filterIsInstance<KtNamedFunction>().forEach { fn ->
      val ann = fn.annotationEntries.map { it.shortName?.asString().orEmpty() }
      val kind = when {
        ann.any { it.contains("BeforeMethod") } -> "Setup (@BeforeMethod)"
        ann.any { it.contains("AfterMethod") } -> "Teardown (@AfterMethod)"
        else -> null
      } ?: return@forEach
      val children = analyzeBlock(fn.bodyExpression as? KtBlockExpression, base.first, depth = 1)
      nodes += FlowNode(
          kind = FlowNodeKind.LIFECYCLE,
          title = "$kind — ${fn.name}",
          detail = "From $baseName",
          sourceFile = base.first,
          sourceLine = fn.lineNumber(),
          children = children,
      )
    }
    return nodes
  }

  private fun analyzeBlock(
      block: KtBlockExpression?,
      file: Path,
      depth: Int,
  ): List<FlowNode> {
    if (block == null) return emptyList()
    val nodes = mutableListOf<FlowNode>()
  var pendingStepChildren = mutableListOf<FlowNode>()

    fun flushStep(stepNode: FlowNode?) {
      if (stepNode != null) {
        nodes += stepNode.copy(children = pendingStepChildren.toList())
        pendingStepChildren = mutableListOf()
      }
    }

    var currentStep: FlowNode? = null

    for (stmt in block.statements) {
      val stepLog = findAutomationLogStep(stmt)
      if (stepLog != null && depth == 0) {
        flushStep(currentStep)
        currentStep = FlowNode(
            kind = FlowNodeKind.MAIN_STEP,
            title = stepLog,
            detail = "Primary flow milestone from test method",
            sourceFile = file,
            sourceLine = stmt.lineNumber(),
        )
        continue
      }

      val pageNodes = extractPageInteractions(stmt, file)
      val target = if (currentStep != null) pendingStepChildren else nodes
      if (pageNodes.isNotEmpty()) {
        target.addAll(pageNodes)
      } else {
        val misc = extractMiscStatement(stmt, file)
        if (misc != null) target.add(misc)
      }
    }
    flushStep(currentStep)
    return nodes
  }

  private fun extractPageInteractions(stmt: org.jetbrains.kotlin.psi.KtElement, file: Path): List<FlowNode> {
    val text = stmt.text
    val pageCallRegex = Regex("""(\w+Page)\s*\(\s*driver\s*\)""")
    val pageMatch = pageCallRegex.find(text) ?: return emptyList()
    val pageClass = pageMatch.groupValues[1]

    val methodNames = mutableListOf<String>()
    if (stmt is KtDotQualifiedExpression) {
      val applyCall = stmt.selectorExpression as? KtCallExpression
      if (applyCall?.getCallNameExpression()?.text == "apply") {
        val block = applyCall.lambdaArguments.firstOrNull()
            ?.getLambdaExpression()
            ?.bodyExpression as? KtBlockExpression
        block?.statements?.forEach { inner ->
          (inner as? KtDotQualifiedExpression)?.selectorExpression?.text?.let { methodNames += it }
          (inner as? KtCallExpression)?.getCallNameExpression()?.text?.let { methodNames += it }
        }
      }
    }
    if (methodNames.isEmpty()) {
      val methodRegex = Regex("""\.(\w+)\s*\(""")
      methodRegex.findAll(text).forEach { methodNames += it.groupValues[1] }
      if (methodNames.isEmpty()) {
        (stmt as? KtCallExpression)?.getCallNameExpression()?.text?.let { methodNames += it }
      }
    }

    if (methodNames.isEmpty()) return emptyList()

    val pageNode = FlowNode(
        kind = FlowNodeKind.PAGE,
        title = pageClass,
        detail = "Page object block in test",
        sourceFile = file,
        sourceLine = stmt.lineNumber(),
        children = methodNames.distinct().flatMap { method ->
          expandPageMethod(pageClass, method, callSiteFile = file)
        },
    )
    return listOf(pageNode)
  }

  private fun expandPageMethod(
      pageClass: String,
      methodName: String,
      callSiteFile: Path,
  ): List<FlowNode> {
    val key = "$pageClass#$methodName"
    if (!expandStack.add(key)) {
      return listOf(
          FlowNode(
              kind = FlowNodeKind.NESTED,
              title = "$methodName()",
              detail = "Recursive reference (already expanded)",
          ),
      )
    }
    try {
      val found = index.findClass(pageClass) ?: return listOf(methodStub(pageClass, methodName, "Class not found in index"))
      val (path, ktClass) = found
      val fn = ktClass.declarations.filterIsInstance<KtNamedFunction>()
          .firstOrNull { it.name == methodName }
          ?: return listOf(methodStub(pageClass, methodName, "Method not found on page object"))

      val locators = extractLocators(fn.text)
      val bodyChildren = analyzeMethodBody(fn, path)
      return listOf(
          FlowNode(
              kind = classifyMethod(fn.name ?: methodName, fn.text),
              title = "${pageClass}.${methodName}()",
              detail = fn.docComment?.text?.trim()?.take(400).orEmpty(),
              sourceFile = path,
              sourceLine = fn.lineNumber(),
              locators = locators,
              children = bodyChildren,
          ),
      )
    } finally {
      expandStack.remove(key)
    }
  }

  private fun analyzeMethodBody(fn: KtNamedFunction, file: Path): List<FlowNode> {
    val block = fn.bodyExpression as? KtBlockExpression ?: return emptyList()
    val nodes = mutableListOf<FlowNode>()
    for (stmt in block.statements) {
      val logStep = findAutomationLogStep(stmt)
      if (logStep != null) {
        nodes += FlowNode(
            kind = FlowNodeKind.LOG_STEP,
            title = logStep,
            sourceFile = file,
            sourceLine = stmt.lineNumber(),
        )
      } else {
        val nestedPage = extractNestedPageCall(stmt, file)
        if (nestedPage != null) {
          nodes += nestedPage
        } else {
          classifyStatement(stmt)?.let { nodes += it }
        }
      }
    }
    return nodes
  }

  private fun extractNestedPageCall(stmt: org.jetbrains.kotlin.psi.KtElement, file: Path): FlowNode? {
    val text = stmt.text
    val m = Regex("""(\w+Page)\s*\(\s*driver\s*\)\.(\w+)\s*\(""").find(text) ?: return null
    val page = m.groupValues[1]
    val method = m.groupValues[2]
    val expanded = expandPageMethod(page, method, file)
    return FlowNode(
        kind = FlowNodeKind.NESTED,
        title = "Delegate → $page.$method()",
        sourceFile = file,
        sourceLine = stmt.lineNumber(),
        children = expanded,
    )
  }

  private fun classifyStatement(stmt: org.jetbrains.kotlin.psi.KtElement): FlowNode? {
    val text = stmt.text.trim()
    if (text.isEmpty()) return null
    val line = stmt.lineNumber()
    val file = (stmt.containingFile?.virtualFile?.path)?.let { Path.of(it) }

    when {
      text.contains("Assert.assert") -> {
        val msg = Regex("""Assert\.assert\w+\([^,]+,\s*"([^"]+)""").find(text)?.groupValues?.get(1)
        return FlowNode(
            kind = FlowNodeKind.ASSERTION,
            title = "Assert: ${msg ?: summarize(text)}",
            detail = text.lines().first().take(200),
            sourceLine = line,
        )
      }
      text.contains("WaitUtils.") -> {
        val what = Regex("""WaitUtils\.(\w+)""").find(text)?.groupValues?.get(1) ?: "wait"
        val loc = extractLocators(text)
        return FlowNode(
            kind = FlowNodeKind.WAIT,
            title = "Wait: $what",
            detail = text.lines().first().take(200),
            sourceLine = line,
            locators = loc,
        )
      }
      text.contains(".click()") || text.contains("sendKeys") || text.contains("TapUtils.") -> {
        return FlowNode(
            kind = FlowNodeKind.ACTION,
            title = summarize(text),
            detail = text.take(240),
            sourceLine = line,
            locators = extractLocators(text),
        )
      }
      text.contains("JoinTestData.") || text.contains("Config.get") -> {
        return FlowNode(
            kind = FlowNodeKind.DATA,
            title = summarize(text),
            detail = text.take(200),
            sourceLine = line,
        )
      }
      text.startsWith("check(") || text.startsWith("require(") || text.contains("error(") -> {
        return FlowNode(
            kind = FlowNodeKind.VALIDATION,
            title = summarize(text),
            detail = text.take(200),
            sourceLine = line,
        )
      }
      text.contains("log.info") -> return null
    }
    if (stmt is KtCallExpression && stmt.getCallNameExpression()?.text?.endsWith("Page") == true) {
      return null
    }
    return FlowNode(
        kind = FlowNodeKind.NOTE,
        title = summarize(text),
        detail = text.take(300),
        sourceFile = file,
        sourceLine = line,
    )
  }

  private fun extractMiscStatement(stmt: org.jetbrains.kotlin.psi.KtElement, file: Path): FlowNode? =
      classifyStatement(stmt)?.copy(sourceFile = file, sourceLine = stmt.lineNumber())

  private fun findAutomationLogStep(stmt: org.jetbrains.kotlin.psi.KtElement): String? {
    val call = when (stmt) {
      is KtCallExpression -> stmt
      is KtDotQualifiedExpression -> stmt.selectorExpression as? KtCallExpression
      else -> null
    } ?: return null
    if (call.getCallNameExpression()?.text != "step") return null
    val isAutomationLog = when (stmt) {
      is KtDotQualifiedExpression -> stmt.receiverExpression.text == "AutomationLog"
      else -> stmt.text.startsWith("AutomationLog")
    }
    if (!isAutomationLog) return null
    val arg = call.valueArguments.firstOrNull()?.getArgumentExpression()
    val str = (arg as? KtStringTemplateExpression)?.entries?.joinToString("") { it.text } ?: arg?.text
    return str?.trim('"')
  }

  private fun classifyMethod(name: String, body: String): FlowNodeKind = when {
    name.startsWith("assert", ignoreCase = true) -> FlowNodeKind.ASSERTION
    name.startsWith("wait", ignoreCase = true) -> FlowNodeKind.WAIT
    name.startsWith("tap", ignoreCase = true) || name.startsWith("fill", ignoreCase = true) -> FlowNodeKind.ACTION
    body.contains("Assert.assert") -> FlowNodeKind.ASSERTION
    else -> FlowNodeKind.METHOD
  }

  private fun methodStub(page: String, method: String, reason: String) =
      FlowNode(kind = FlowNodeKind.METHOD, title = "$page.$method()", detail = reason)

  private fun extractLocators(text: String): List<String> {
    val ids = mutableListOf<String>()
    Regex("""Config\.resourceId\(\s*"([^"]+)"\s*\)""").findAll(text).forEach { ids += it.groupValues[1] }
    Regex("""resourceId\(\s*"([^"]+)"\s*\)""").findAll(text).forEach {
      val v = it.groupValues[1]
      if (!ids.contains(v)) ids += v
    }
    Regex("""resourceId\("([^"]+)"\)""").findAll(text).forEach {
      val v = it.groupValues[1]
      if (!ids.contains(v)) ids += v
    }
  return ids.distinct()
  }

  private fun summarize(text: String): String =
      text.replace(Regex("""\s+"""), " ").take(80)

  private fun org.jetbrains.kotlin.psi.KtElement.lineNumber(): Int {
    val doc = containingFile?.viewProvider?.document ?: return 0
    return doc.getLineNumber(startOffset) + 1
  }
}
