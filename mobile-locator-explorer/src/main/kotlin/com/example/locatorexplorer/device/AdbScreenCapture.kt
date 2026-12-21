package com.example.locatorexplorer.device

import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

object AdbScreenCapture {
    private val log = LoggerFactory.getLogger(AdbScreenCapture::class.java)

    fun capturePng(udid: String): ByteArray? {
        if (udid.isBlank()) return null
        return try {
            val process = ProcessBuilder("adb", "-s", udid, "exec-out", "screencap", "-p")
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(30, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                log.warn("adb screencap timed out for {}", udid)
                return null
            }
            if (process.exitValue() != 0) {
                val err = process.inputStream.bufferedReader().readText()
                log.warn("adb screencap exit {}: {}", process.exitValue(), err.take(200))
                return null
            }
            val bytes = process.inputStream.use { it.readBytes() }
            if (bytes.size < 1_000) {
                log.warn("adb screencap returned only {} bytes", bytes.size)
                null
            } else {
                bytes
            }
        } catch (e: Exception) {
            log.warn("adb screencap failed: {}", e.message)
            null
        }
    }
}
