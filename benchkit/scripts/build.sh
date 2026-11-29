#!/usr/bin/env bash
# Build benchkit: loadgen (bot swarm) + bench plugin + JFR summarizer. Compiles against the stock
# Paper extraction in $BENCH_DATA/cache/stock (only vanilla protocol classes / Paper API are used).
set -euo pipefail
KIT="$(cd "$(dirname "$0")/.." && pwd)"
JDK=/usr/lib/jvm/java-25-openjdk/bin
BENCH_DATA="${BENCH_DATA:-$KIT/data}"
MC="${MC:-26.3}"
STOCK="$BENCH_DATA/cache/stock"
LIBCP="$(find "$STOCK/libraries" -name '*.jar' | sort | tr '\n' ':')"
SERVER_JAR="$STOCK/versions/$MC/paper-$MC.jar"
BUILD="$KIT/build"
rm -rf "$BUILD"; mkdir -p "$BUILD"/{loadgen,plugin,tools}
"$JDK/javac" --release 25 -nowarn -d "$BUILD/loadgen" -cp "$SERVER_JAR:$LIBCP" $(find "$KIT/loadgen/src" -name '*.java')
"$JDK/jar" cf "$KIT/build/loadgen.jar" -C "$BUILD/loadgen" .
"$JDK/javac" --release 25 -nowarn -d "$BUILD/plugin" -cp "$LIBCP" $(find "$KIT/plugin/src" -name '*.java')
cp "$KIT/plugin/resources/plugin.yml" "$BUILD/plugin/"
"$JDK/jar" cf "$KIT/build/confluence-bench-plugin.jar" -C "$BUILD/plugin" .
if compgen -G "$KIT/tools/src/*.java" >/dev/null; then
  "$JDK/javac" --release 25 -nowarn -d "$BUILD/tools" $(find "$KIT/tools/src" -name '*.java')
fi
if [[ -d "$KIT/parity/src" ]]; then  # Conflux parity counters (redstone-parity.sh, farm-parity.sh)
  mkdir -p "$BUILD/parity" "$KIT/build/parity-plugins"
  "$JDK/javac" --release 25 -nowarn -d "$BUILD/parity" -cp "$LIBCP" $(find "$KIT/parity/src" -name '*.java')
  cp "$KIT/parity/resources/plugin.yml" "$BUILD/parity/"
  "$JDK/jar" cf "$KIT/build/parity-plugins/conflux-parity.jar" -C "$BUILD/parity" .
fi
echo "built: $KIT/build/loadgen.jar $KIT/build/confluence-bench-plugin.jar"
