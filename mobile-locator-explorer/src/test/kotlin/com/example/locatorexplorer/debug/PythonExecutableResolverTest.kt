package com.example.locatorexplorer.debug

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PythonExecutableResolverTest {

    @Test
    fun resolvesPython310OrSkips() {
        val exe = PythonExecutableResolver.forCursorSdk()
        assumeTrue("No Python 3.10+ on this machine", exe != null)
        assertNotNull(exe)
        assertTrue(exe!!.contains("python"))
    }

    @Test
    fun augmentedPathPrefersUsrLocalBin() {
        val path = PythonExecutableResolver.augmentedPathForSubprocess()
        assertTrue(path.startsWith("/usr/local/bin") || path.contains(":/usr/local/bin"))
    }
}