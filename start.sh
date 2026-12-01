#!/usr/bin/env bash
# Example launcher for Difflux (same as for Paper). Adjust MEMORY to your machine.
#   ./start.sh                 # Aikar's G1 flags (the Paper community standard)
#   GC=zgc ./start.sh          # generational ZGC (shorter pauses, more CPU)
set -euo pipefail
cd "$(dirname "$0")"
JAR="${JAR:-$(ls difflux-*.jar dist/difflux-*.jar 2>/dev/null | sort -V | tail -1 || true)}"
if [[ -z "$JAR" ]]; then echo "no difflux-*.jar here: put start.sh next to the jar or set JAR=path" >&2; exit 1; fi
MEMORY="${MEMORY:-8G}"
if [[ "${GC:-g1}" == zgc ]]; then
  GCFLAGS=(-XX:+UseZGC -XX:+AlwaysPreTouch -XX:+DisableExplicitGC -XX:+PerfDisableSharedMem)
else
  GCFLAGS=(-XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UnlockExperimentalVMOptions
    -XX:+DisableExplicitGC -XX:+AlwaysPreTouch -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40
    -XX:G1HeapRegionSize=8M -XX:G1ReservePercent=20 -XX:G1HeapWastePercent=5 -XX:G1MixedGCCountTarget=4
    -XX:InitiatingHeapOccupancyPercent=15 -XX:G1MixedGCLiveThresholdPercent=90 -XX:G1RSetUpdatingPauseTimePercent=5
    -XX:SurvivorRatio=32 -XX:+PerfDisableSharedMem -XX:MaxTenuringThreshold=1)
fi
exec java -Xms"$MEMORY" -Xmx"$MEMORY" "${GCFLAGS[@]}" -jar "$JAR" --nogui "$@"
