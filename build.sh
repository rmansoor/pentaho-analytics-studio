#!/usr/bin/env bash
# Builds backend jar + web app and assembles dist/analytics-studio (+ zip).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
PENTAHO_LIB="${PENTAHO_LIB:-/Applications/Pentaho/server/pentaho-server/tomcat/webapps/pentaho/WEB-INF/lib}"
JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21 2>/dev/null || true)}"
export JAVA_HOME

if [[ "${SKIP_BACKEND:-0}" != "1" ]]; then
  (cd "$ROOT/backend" && mvn -q -B -Dpentaho.lib="$PENTAHO_LIB" package)
fi
if [[ "${SKIP_WEB:-0}" != "1" ]]; then
  (cd "$ROOT/frontend" && npm run -s build)
fi

OUT="$ROOT/dist/analytics-studio"
rm -rf "$OUT" && mkdir -p "$OUT/lib" "$OUT/resources/web"
cp "$ROOT/plugin/plugin.xml" "$ROOT/plugin/plugin.spring.xml" "$OUT/"
cp "$ROOT/backend/target/analytics-studio-backend.jar" "$OUT/lib/"
cp -R "$ROOT/frontend/dist/." "$OUT/resources/web/"
(cd "$ROOT/dist" && rm -f analytics-studio.zip && zip -qr analytics-studio.zip analytics-studio)
echo "Assembled $OUT and dist/analytics-studio.zip"
