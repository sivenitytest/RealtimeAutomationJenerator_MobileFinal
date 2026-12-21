package com.example.testflowexplorer.model

enum class FlowNodeKind(val label: String) {
    TEST("Test"),
    LIFECYCLE("Lifecycle"),
    MAIN_STEP("Main step"),
    PAGE("Page object"),
    METHOD("Method"),
    LOG_STEP("Logged step"),
    WAIT("Wait"),
    ACTION("Action"),
    ASSERTION("Assertion"),
    VALIDATION("Validation"),
    DATA("Test data"),
    NESTED("Nested call"),
    NOTE("Note"),
}
