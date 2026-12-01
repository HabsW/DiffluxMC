#!/usr/bin/env bash
# Difflux build (Diffluence base + island multithreading): pinned Paper commit (gradle.properties: paperRef), pinned paperweight and
# Gradle wrapper, JDK 25, python3. Produces dist/difflux-<mc>-<version>.jar and dist/SHA256SUMS.
#
#   ./build.sh            # full build (apply patches + paperclip)
#   ./build.sh --test     # also run Paper's unit tests on the patched server
#
# Two separate Gradle invocations are required: paperweight's applyAllPatches must not share an invocation
# with compile/paperclip tasks.
set -euo pipefail
cd "$(dirname "$0")"
if [[ -z "${JAVA_HOME:-}" ]]; then # common places (Arch, Debian/Ubuntu), else the java on PATH
  for d in /usr/lib/jvm/java-25-openjdk /usr/lib/jvm/java-25-openjdk-amd64; do [[ -x "$d/bin/javac" ]] && JAVA_HOME="$d" && break; done
  [[ -z "${JAVA_HOME:-}" ]] && JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v javac || echo /usr/bin/javac)")")")"
fi
export JAVA_HOME
"$JAVA_HOME/bin/java" -version 2>&1 | grep -q 'version "25' || { echo "JDK 25 required (JAVA_HOME=$JAVA_HOME)"; exit 2; }
git rev-parse --git-dir >/dev/null 2>&1 || { echo "build from a git clone (paperweight requirement)"; exit 2; }

MC="$(grep '^mcVersion=' gradle.properties | cut -d= -f2)"
VERSION="$(grep '^diffluxVersion=' gradle.properties | cut -d= -f2)"
grep -q "DIFFLUX = \"$VERSION\"" diffluence-server/src/main/java/diffluence/DiffluenceVersion.java || { echo "DiffluenceVersion.DIFFLUX does not match diffluxVersion=$VERSION"; exit 2; }
COMMIT="$(git rev-parse --short=9 HEAD)"
# Reproducible archives: Paper's jar manifest uses BUILD_STARTED_AT (or the epoch) for Build-Time.
export BUILD_STARTED_AT="${BUILD_STARTED_AT:-$(git log -1 --format=%cI HEAD | python3 -c 'import sys,datetime; print(datetime.datetime.fromisoformat(sys.stdin.read().strip()).astimezone(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"))')}"

# The manifest's Git-Branch must not depend on how the commit was checked out (branch vs detached tag).
export DIFFLUENCE_GIT_BRANCH="${DIFFLUENCE_GIT_BRANCH:-main}"

./gradlew applyAllPatches --console=plain
./gradlew :diffluence-server:createPaperclipJar --console=plain
if [[ "${1:-}" == "--test" ]]; then
  ./gradlew :diffluence-server:test --console=plain
fi

mkdir -p dist
OUT="dist/difflux-$MC-$VERSION.jar"
# paperweight writes the paperclip jar with wall-clock entry times: rewrite it with sorted entries, the
# commit time and fixed permissions so the same commit always gives the same bytes.
python3 - diffluence-server/build/libs/diffluence-paperclip-*.jar "$OUT" "$BUILD_STARTED_AT" <<'EOF'
import sys, zipfile, datetime
src, dst, when = sys.argv[1], sys.argv[2], sys.argv[3]
t = datetime.datetime.strptime(when, "%Y-%m-%dT%H:%M:%SZ")
stamp = (max(t.year, 1980), t.month, t.day, t.hour, t.minute, t.second)
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w") as zout:
    for info in sorted(zin.infolist(), key=lambda i: i.filename):
        data = zin.read(info)
        out = zipfile.ZipInfo(info.filename, stamp)
        out.compress_type = info.compress_type
        out.create_system = 3
        out.external_attr = (0o40755 << 16 | 0x10) if info.is_dir() else (0o100644 << 16)
        zout.writestr(out, data, compresslevel=9 if info.compress_type == zipfile.ZIP_DEFLATED else None)
EOF
cp start.sh dist/start.sh
( cd dist && sha256sum "$(basename "$OUT")" start.sh > SHA256SUMS )
echo "built $OUT (commit $COMMIT, Paper $(grep '^paperRef=' gradle.properties | cut -d= -f2 | cut -c1-9))"
cat dist/SHA256SUMS
