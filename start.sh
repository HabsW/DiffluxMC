#!/usr/bin/env bash
# Example launcher for Confluence (same as for Paper). Adjust MEMORY to your machine.
#   ./start.sh                 # Aikar's G1 flags (the Paper community standard)
#   GC=zgc ./start.sh          # generational ZGC (see docs/BENCHMARKS.md for when it helps)
set -euo pipefail
cd "$(dirname "$0")"
JAR="${JAR:-$(ls confluence-*.jar | sort -V | tail -1)}"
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
