package com.example.locatorexplorer.config

data class SessionSettings(
    val appiumUrl: String,
    val udid: String,
    val deviceName: String,
    val appPackage: String,
    val appActivity: String,
    val appIdPrefix: String,
    val attachOnly: Boolean,
) {
    companion object {
        fun fromClasspath(): SessionSettings = SessionSettings(
            appiumUrl = ExplorerConfig.appiumUrl(),
            udid = ExplorerConfig.udid(),
            deviceName = ExplorerConfig.get("device.name", "Android"),
            appPackage = ExplorerConfig.appPackage(),
            appActivity = ExplorerConfig.appActivity(),
            appIdPrefix = ExplorerConfig.get("app.id.prefix").ifBlank { ExplorerConfig.appPackage() },
            attachOnly = ExplorerConfig.attachOnly(),
        )
    }
}
