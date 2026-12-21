# Test Flow Explorer

Interactive **test implementation flow diagram** for Kotlin TestNG + Page Object automation (same repo pattern as `automation/`).

- **Input:** test method name, `Class.method`, or a fragment of the `@Test(description=…)`
- **Repository:** configurable root (default: current project / parent of this module when run from Gradle)
- **Tree:** main steps (`AutomationLog.step` in the test) → page objects → methods → waits, actions, assertions, locators

## Run (UI)

From the project root:

```bash
./gradlew :test-flow-explorer:run
```

1. Confirm **Repository root** (defaults to this Android project).
2. **Scan repository** — loads all `@Test` methods under `automation/src/test/kotlin`.
3. Pick a test (e.g. `join_signedOutUser_completesRegistrationAndSeesHome`) → **Build flow diagram**.
4. Expand nodes in the tree; select a node for summary, locators, and source hints.
5. **Mermaid** / **Full outline** tabs for reviews and documentation.

Settings persist to `~/.test-flow-explorer/settings.properties`.

## Run (CLI)

```bash
./gradlew :test-flow-explorer:flowCli --args="join_signedOutUser_completesRegistrationAndSeesHome"
```

Optional: `--repo=/path/to/project` `--glob=automation/src/test/kotlin`

## Environment

- `TEST_FLOW_REPO_ROOT` or `-Dtest.flow.repo.root=…` overrides default repository root for CLI/ first launch.
