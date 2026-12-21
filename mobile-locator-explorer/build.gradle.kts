plugins {
    alias(libs.plugins.kotlin.jvm)
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("com.example.locatorexplorer.LocatorExplorerApp")
}

javafx {
    version = "21.0.6"
    modules = listOf("javafx.controls", "javafx.graphics")
}

dependencies {
    testImplementation(libs.junit)
    val richtextfx = "0.11.2"
    implementation("org.fxmisc.richtext:richtextfx:$richtextfx")
    implementation("org.fxmisc.flowless:flowless:0.7.2")
    implementation("org.fxmisc.undo:undofx:2.1.1")
    implementation(libs.appium.java.client)
    implementation("org.seleniumhq.selenium:selenium-api:4.19.0")
    implementation("org.seleniumhq.selenium:selenium-remote-driver:4.19.0")
    implementation("org.seleniumhq.selenium:selenium-support:4.19.0")
    implementation("org.slf4j:slf4j-api:2.0.17")
    runtimeOnly(libs.slf4j.simple)
}

tasks.test {
    useJUnit()
}

tasks.register<JavaExec>("captureCli") {
    group = "locator explorer"
    description = "Connect, capture page source, print element summary (no UI)"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.example.locatorexplorer.CaptureCliKt")
}
