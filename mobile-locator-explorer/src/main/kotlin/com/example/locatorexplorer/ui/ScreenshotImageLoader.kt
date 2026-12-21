package com.example.locatorexplorer.ui

import javafx.scene.image.Image
import java.nio.file.Files
import kotlin.io.path.deleteIfExists

object ScreenshotImageLoader {

    fun fromPng(png: ByteArray): Image {
        require(png.isNotEmpty()) { "Screenshot PNG is empty (0 bytes)" }
        val tmp = Files.createTempFile("locator-explorer-capture-", ".png")
        try {
            Files.write(tmp, png)
            val url = tmp.toUri().toString()
            // backgroundLoading=false → dimensions available immediately after constructor returns
            val image = Image(url, false)
            require(image.width > 0 && image.height > 0) {
                "JavaFX could not decode screenshot (${png.size} bytes)"
            }
            return image
        } finally {
            tmp.deleteIfExists()
        }
    }
}
