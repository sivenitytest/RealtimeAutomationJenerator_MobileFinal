package com.example.locatorexplorer.config

/**
 * Central feature flags (expand over time; migrate flags from *Settings objects here).
 *
 * Rebuild after changing values.
 */
object FeatureFlags {

    /**
     * When `true`, honor `// Pagestart: …` / `// Pageend` regions in optimizer selections.
     * When `false`, optimizer behavior is unchanged.
     */
    const val OPTIMIZER_PAGE_REGION_MARKERS_ENABLED: Boolean = true

    /**
     * When `true`, show **Verify compile** in Kotlin editors and run Gradle
     * `:automation:compileTestKotlin` (or detected module) against the configured project root.
     * When `false`, no compile UI or Gradle subprocess — behavior unchanged.
     */
    const val IN_TOOL_GRADLE_COMPILE_VERIFY_ENABLED: Boolean = true
}