package com.example.locatorexplorer.recording

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.FrameworkExportProfile
import com.example.locatorexplorer.project.ProjectKotlinIndex

/** Wraps optimizer output when the model returns only @Test body lines. */
object OptimizerTestAssembler {

    fun ensureCompleteTestFile(
        rawTest: String,
        testClassName: String,
        framework: FrameworkExportProfile,
        index: ProjectKotlinIndex,
        proposedPages: List<FlowOptimizerResponseParser.ProposedPage>,
        recordingLabel: String,
    ): String {
        val trimmed = rawTest.trim()
        if (trimmed.isBlank()) return trimmed
        if (isCompleteTestFile(trimmed, framework)) {
            return KotlinTestFileWriter.addMissingPageImports(trimmed, index, proposedPages)
        }
        val packageName = index.defaultTestPackage ?: framework.testPackage
        return KotlinTestFileWriter.wrapStepsAsTestFile(
            bodyKotlin = trimmed,
            className = testClassName,
            packageName = packageName,
            methodName = KotlinTestFileWriter.defaultMethodNameFor(testClassName, recordingLabel),
            framework = framework,
            label = recordingLabel,
            index = index,
            proposedPages = proposedPages,
        )
    }

    private fun isCompleteTestFile(text: String, framework: FrameworkExportProfile): Boolean =
        text.contains("package ") &&
            text.contains(framework.baseTestSimpleName) &&
            text.contains("@Test") &&
            Regex("""class\s+\w+""").containsMatchIn(text)
}