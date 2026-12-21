plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(libs.testng)
    testImplementation(libs.appium.java.client)
    testImplementation("org.seleniumhq.selenium:selenium-api:4.19.0")
    testImplementation("org.seleniumhq.selenium:selenium-remote-driver:4.19.0")
    testImplementation("org.seleniumhq.selenium:selenium-support:4.19.0")
    testImplementation("org.slf4j:slf4j-api:2.0.17")
    testImplementation(libs.slf4j.simple)
}

tasks.test {
    useTestNG()
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = true
    }
}
