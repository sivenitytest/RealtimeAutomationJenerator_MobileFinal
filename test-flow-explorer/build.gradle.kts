plugins {
    alias(libs.plugins.kotlin.jvm)
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("com.example.testflowexplorer.TestFlowExplorerApp")
}

javafx {
    version = "21.0.6"
    modules = listOf("javafx.controls", "javafx.graphics")
}

dependencies {
    testImplementation(libs.junit)
    implementation("org.jetbrains.kotlin:kotlin-compiler-embeddable:2.0.21")
    implementation("org.slf4j:slf4j-api:2.0.17")
    runtimeOnly(libs.slf4j.simple)
}

tasks.test {
    useJUnit()
}

tasks.register<JavaExec>("flowCli") {
    group = "test flow explorer"
    description = "Print test flow tree for a test name (no UI)"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.example.testflowexplorer.FlowCliKt")
}
