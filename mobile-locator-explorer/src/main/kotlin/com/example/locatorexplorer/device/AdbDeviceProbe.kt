package com.example.locatorexplorer.device

import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class AdbDevice(
    val serial: String,
    val state: String,
    val model: String? = null,
    val product: String? = null,
)

object AdbDeviceProbe {

    fun listDevices(): List<AdbDevice> {
        val process = ProcessBuilder("adb", "devices", "-l")
            .redirectErrorStream(true)
            .start()
        val finished = process.waitFor(5, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return emptyList()
        }
        val output = process.inputStream.bufferedReader().use(BufferedReader::readText)
        return parseDevicesList(output)
    }

    fun configuredDeviceConnected(configuredUdid: String): Boolean {
        if (configuredUdid.isBlank()) return listDevices().any { it.state == "device" }
        return listDevices().any { it.serial == configuredUdid && it.state == "device" }
    }

    private fun parseDevicesList(output: String): List<AdbDevice> {
        return output.lineSequence()
            .drop(1)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("*") }
            .mapNotNull { line ->
                val parts = line.split(Regex("\\s+"))
                if (parts.size < 2) return@mapNotNull null
                val serial = parts[0]
                val state = parts[1]
                val model = Regex("""model:(\S+)""").find(line)?.groupValues?.getOrNull(1)
                val product = Regex("""product:(\S+)""").find(line)?.groupValues?.getOrNull(1)
                AdbDevice(serial, state, model, product)
            }
            .toList()
    }
}
