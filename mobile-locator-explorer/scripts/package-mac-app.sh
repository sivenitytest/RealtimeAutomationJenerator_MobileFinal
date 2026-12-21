#!/usr/bin/env bash
set -euo pipefail

# Run from anywhere: resolves repo root as parent of mobile-locator-explorer/
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MODULE_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
REPO_ROOT="$(cd "$MODULE_DIR/.." && pwd)"

LIB="$MODULE_DIR/build/install/mobile-locator-explorer/lib"
MAIN_JAR="mobile-locator-explorer.jar"
MAIN_CLASS="com.example.locatorexplorer.LocatorExplorerApp"
DEST="$MODULE_DIR/build/jpackage"
APP_NAME="${APP_NAME:-RealtimeAutomationJenerator}"
APP_VERSION="${APP_VERSION:-1.0.0}"
PACKAGE_TYPE="${PACKAGE_TYPE:-app-image}"

if ! command -v jpackage >/dev/null 2>&1; then
  echo "ERROR: jpackage not found. Use JDK 21+ and ensure JAVA_HOME points at it." >&2
  exit 1
fi

if [[ ! -f "$LIB/$MAIN_JAR" ]]; then
  echo "Install layout missing. Building installDist…" >&2
  (cd "$REPO_ROOT" && ./gradlew :mobile-locator-explorer:installDist)
fi

if [[ ! -f "$LIB/$MAIN_JAR" ]]; then
  echo "ERROR: Still no $LIB/$MAIN_JAR — run from repo: ./gradlew :mobile-locator-explorer:installDist" >&2
  exit 1
fi

FX_BASE="$(find "$LIB" -maxdepth 1 -name 'javafx-base-*.jar' | head -1)"
FX_CTL="$(find "$LIB" -maxdepth 1 -name 'javafx-controls-*.jar' | head -1)"
FX_GFX="$(find "$LIB" -maxdepth 1 -name 'javafx-graphics-*.jar' | head -1)"

if [[ -z "$FX_BASE" || -z "$FX_CTL" || -z "$FX_GFX" ]]; then
  echo "ERROR: JavaFX jars not found under $LIB" >&2
  ls -la "$LIB"/javafx-*.jar 2>/dev/null || true
  exit 1
fi

MODULE_PATH="$FX_BASE:$FX_CTL:$FX_GFX"
mkdir -p "$DEST"

echo "Repo:    $REPO_ROOT"
echo "Input:   $LIB"
echo "Output:  $DEST"
echo "Type:    $PACKAGE_TYPE"
echo

jpackage \
  --type "$PACKAGE_TYPE" \
  --name "$APP_NAME" \
  --app-version "$APP_VERSION" \
  --vendor "${VENDOR:-YourCompany}" \
  --description "Mobile Locator Explorer (RAJ)" \
  --dest "$DEST" \
  --input "$LIB" \
  --main-jar "$MAIN_JAR" \
  --main-class "$MAIN_CLASS" \
  --module-path "$MODULE_PATH" \
  --add-modules javafx.controls,javafx.graphics

echo
if [[ "$PACKAGE_TYPE" == "app-image" ]]; then
  echo "Done: $DEST/$APP_NAME.app"
  echo "Open: open \"$DEST/$APP_NAME.app\""
else
  echo "Done: see $DEST/"
fi