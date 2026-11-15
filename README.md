# Titanium

## Standard Gradle commands

Run from the repo root (`gradlew` on Windows, `./gradlew` elsewhere). Every port uses the same four commands.

| Command | What it does |
|---|---|
| `gradlew uiTest` | UI tests: opens the game window and runs the Fabric client game tests (screenshots in `fabric/runs/clientGametest/screenshots`). The test mod turns sound off, never lets the window capture or confine the cursor or take the focus when it opens, and ignores real keyboard/mouse input, so the PC stays usable meanwhile. |
| `gradlew nonUiTest` | Everything that needs no window: `check` of every module (incl. the Fabric jar isolation check) and the headless Fabric and NeoForge game test servers. JUnit XML of the Fabric game tests: `fabric/build/test-results/gametest/`. |
| `gradlew buildFabric` | Builds the release Fabric jar into `build/dist/fabric/`. |
| `gradlew buildForge` | Builds the release NeoForge jar into `build/dist/neoforge/`. |
