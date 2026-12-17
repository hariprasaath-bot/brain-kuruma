#!/usr/bin/env bash
# Starts the AIDLC software factory POC on macOS/Linux: API :8080 in the background, UI :4200 in the foreground.
# Ctrl+C stops the UI; the API is stopped with it.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
for t in java mvn node npm git; do command -v "$t" >/dev/null || { echo "Missing on PATH: $t"; exit 1; }; done
for d in "$ROOT"/samples/*/; do n="$(basename "$d")"; [ "$n" != remotes ] && { [ -f "$d/pom.xml" ] || [ -f "$d/package.json" ]; } && [ ! -d "$ROOT/samples/remotes/$n.git" ] && { bash "$ROOT/scripts/init-sample-repo.sh"; break; } || true; done
JAR="$ROOT/backend/workflow-manager-api/target/workflow-manager-api.jar"
if [ "${1:-}" = "--rebuild" ] || [ ! -f "$JAR" ] || [ -n "$(find "$ROOT/backend" -path '*/target' -prune -o -newer "$JAR" -type f \( -name '*.java' -o -name pom.xml -o -name '*.properties' \) -print -quit)" ]; then
  (cd "$ROOT/backend" && mvn -q package -DskipTests)
fi
[ -d "$ROOT/workflow-manager-ui/node_modules" ] || (cd "$ROOT/workflow-manager-ui" && npm install)
mkdir -p "$ROOT/data"
(cd "$ROOT" && java -jar "$JAR" > "$ROOT/data/workflow-manager-api.log" 2>&1) &
API_PID=$!
trap 'kill $API_PID 2>/dev/null' EXIT
echo "API log: $ROOT/data/workflow-manager-api.log"
echo "UI: http://localhost:4200"
cd "$ROOT/workflow-manager-ui" && npm start
