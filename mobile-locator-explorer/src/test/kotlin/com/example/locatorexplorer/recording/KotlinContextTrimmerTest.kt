package com.example.locatorexplorer.recording

import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinContextTrimmerTest {

  @Test
  fun `trims large file around selection`() {
    val selection = "        WaitUtils.clickable(driver, hotelTab)"
    val full = buildString {
      repeat(200) { i ->
        appendLine("// filler line $i padding text to exceed default max chars quickly")
      }
      appendLine("@Test")
      appendLine("fun test_booking() {")
      appendLine("    val hotelTab = AppiumBy.id(\"book_tab\")")
      appendLine(selection)
      appendLine("}")
    }
    val trimmed = KotlinContextTrimmer.fileContextForRewrite(full, selection)
    assertTrue(trimmed.length <= KotlinContextTrimmer.DEFAULT_MAX_FILE_CHARS + 80)
    assertTrue(trimmed.contains("test_booking"))
    assertTrue(trimmed.contains("book_tab") || trimmed.contains("hotelTab"))
  }

  @Test
  fun `returns full file when under cap`() {
    val small = "package com.demo\n\nclass T { fun test_x() { driver.findElement(By.id(\"a\")) } }"
    assertTrue(
      KotlinContextTrimmer.fileContextForRewrite(small, "driver.findElement") == small,
    )
  }
}