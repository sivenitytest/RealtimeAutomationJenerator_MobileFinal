package com.example.testflowexplorer

import com.example.testflowexplorer.ui.MainView
import javafx.application.Application
import javafx.scene.Scene
import javafx.stage.Stage

class TestFlowExplorerApp : Application() {
  override fun start(primaryStage: Stage) {
    val view = MainView(primaryStage)
    primaryStage.title = "Test Flow Explorer"
    primaryStage.scene = Scene(view, 1280.0, 860.0)
    primaryStage.setOnCloseRequest { view.shutdown() }
    primaryStage.show()
  }
}

fun main() {
  Application.launch(TestFlowExplorerApp::class.java)
}
