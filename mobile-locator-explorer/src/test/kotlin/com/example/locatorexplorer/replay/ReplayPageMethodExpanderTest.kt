package com.example.locatorexplorer.replay

import com.example.locatorexplorer.project.ClassKind
import com.example.locatorexplorer.project.IndexedClass
import com.example.locatorexplorer.project.IndexedLocatorField
import com.example.locatorexplorer.project.IndexedMethod
import com.example.locatorexplorer.project.ProjectKotlinIndex
import com.example.locatorexplorer.project.ProjectLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path
import java.nio.file.Paths

class ReplayPageMethodExpanderTest {

    @Test
    fun parsePrimary_findsLandingPageCall() {
        val call = PageMethodCallParser.parsePrimary("""LandingPage(driver).tapJoinMarriottBonvoy()""")
        requireNotNull(call)
        assertEquals("LandingPage", call.pageClass)
        assertEquals("tapJoinMarriottBonvoy", call.methodName)
    }

    @Test
    fun expandTapJoin_inlinesLocatorAndKeepsWaitUtils() {
        val index = sampleLandingIndex()
        val call = ParsedPageMethodCall("LandingPage", "tapJoinMarriottBonvoy", "")
        val lines = ReplayPageMethodExpander.plannedActionLines(
            index,
            call,
            appIdPrefix = "com.example.app",
            appPackage = "com.example.app",
        )
        assertEquals(1, lines.size)
        assertTrue(lines[0].contains("WaitUtils.clickable"))
        assertTrue(lines[0].contains("""AppiumBy.id("com.example.app:id/home_signed_out_secondary_button")"""))
        assertTrue(!lines[0].contains("joinButton"))
        assertTrue(!lines[0].contains("Config.resourceId"))
        val by = GeneratedKotlinLocatorParser.toBy(
            GeneratedKotlinLocatorParser.extractInlineLocatorExpressions(lines[0]).single(),
            "com.example.app",
            "com.example.app",
        )
        assertTrue(by != null)
    }

    @Test
    fun stepKind_pageMethodWhenIndexPresent() {
        val index = sampleLandingIndex()
        val kind = KotlinStepReplayer.stepKindForTests(
            """LandingPage(driver).tapJoinMarriottBonvoy()""",
            index,
        )
        assertEquals("PAGE_METHOD", kind)
    }

    private fun sampleLandingIndex(): ProjectKotlinIndex {
        val root = Paths.get("").toAbsolutePath().normalize()
        val landing = findLandingPageFile(root)
        val pkg = "com.example.myapplication.automation.pages"
        return ProjectKotlinIndex(
            layout = ProjectLayout(
                projectRoot = landing.parent.parent.parent.parent.parent,
                automationModule = null,
                kotlinSourceRoots = listOf(landing.parent),
                hint = "test",
            ),
            kotlinFileCount = 1,
            classes = listOf(
                IndexedClass(pkg, "LandingPage", ClassKind.PAGE, landing, isPublic = true),
            ),
            locatorFields = listOf(
                IndexedLocatorField(
                    packageName = pkg,
                    className = "LandingPage",
                    fieldName = "joinButton",
                    locatorExpression = """AppiumBy.id(Config.resourceId("home_signed_out_secondary_button"))""",
                    resourceIds = setOf("home_signed_out_secondary_button"),
                    isPrivate = true,
                    file = landing,
                ),
            ),
            methods = listOf(
                IndexedMethod(
                    packageName = pkg,
                    className = "LandingPage",
                    methodName = "tapJoinMarriottBonvoy",
                    isPublic = true,
                    parameterNames = emptyList(),
                    resourceIds = emptySet(),
                    callsClick = true,
                    callsSendKeys = false,
                    callsScroll = false,
                    callsWaitUtils = true,
                    file = landing,
                ),
            ),
            utilities = emptyList(),
            testData = emptyList(),
            defaultTestPackage = null,
            baseTestFqn = null,
            analyzedAtEpochMs = 0L,
        )
    }

    private fun findLandingPageFile(from: Path): Path {
        val candidates = listOf(
            from.resolve("automation/src/test/kotlin/com/example/myapplication/automation/pages/LandingPage.kt"),
            from.resolve("../automation/src/test/kotlin/com/example/myapplication/automation/pages/LandingPage.kt"),
            from.resolve("../../automation/src/test/kotlin/com/example/myapplication/automation/pages/LandingPage.kt"),
        )
        return candidates.firstOrNull { it.normalize().toFile().isFile }
            ?: error("LandingPage.kt not found from $from")
    }
}