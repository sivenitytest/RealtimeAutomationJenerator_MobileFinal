package com.example.locatorexplorer

import com.example.locatorexplorer.ui.MainView
import javafx.application.Application
import javafx.scene.Scene
import javafx.stage.Stage

class LocatorExplorerApp : Application() {
    override fun start(primaryStage: Stage) {
        val view = MainView(primaryStage)
        primaryStage.title = "Realtime Automation Jenerator (RAJ)"
        primaryStage.scene = Scene(view, 1280.0, 840.0)
        primaryStage.setOnCloseRequest {
            view.shutdown()
        }
        primaryStage.show()
    }
}

fun main() {
    Application.launch(LocatorExplorerApp::class.java)
}
