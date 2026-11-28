#!/usr/bin/env bash
# Copies dist/analytics-studio into a Pentaho Server's system folder.
# Static web changes are picked up live; plugin.xml / spring / jar changes need a server restart.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
SYSTEM="${PENTAHO_SYSTEM:-/Applications/Pentaho/server/pentaho-server/pentaho-solutions/system}"
TARGET="$SYSTEM/analytics-studio"
if [[ "${WEB_ONLY:-0}" == "1" ]]; then
  rm -rf "$TARGET/resources/web" && mkdir -p "$TARGET/resources" && cp -R "$ROOT/dist/analytics-studio/resources/web" "$TARGET/resources/"
  echo "Web resources refreshed in $TARGET"
else
  rm -rf "$TARGET" && cp -R "$ROOT/dist/analytics-studio" "$TARGET"
  echo "Plugin deployed to $TARGET (restart Pentaho Server to load server-side changes)"
fi
