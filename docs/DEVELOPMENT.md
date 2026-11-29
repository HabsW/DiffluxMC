# Developing Difflux

## Layout

| Path | Content |
|---|---|
| `gradle.properties` | pinned Paper commit (`paperRef`), MC version, Diffluence version |
| `diffluence-server/minecraft-patches/features/` | feature patches against Minecraft sources (one per feature) |
| `diffluence-server/paper-patches/features/` | patches against Paper's own server sources (branding) |
| `diffluence-server/src/main/java/diffluence/` | Diffluence classes (index, worker pool, verify helpers) |
| `diffluence-server/src/main/java/difflux/` | Difflux island scheduler (`Islands`), island threads, plugin safety check |
| `diffluence-server/build.gradle.kts.patch` | build wiring (fork registration, manifest) |
| `benchkit/` | benchmark kit: bot load generator, bench plugin, run/campaign scripts, specs |
| `docs/` | how Difflux works, plugin notes, benchmarks |

Generated (never edit by hand, not committed): `paper-api/`, `paper-server/`, `diffluence-server/src/minecraft/`.

## Patch workflow (paperweight)

```bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk
./gradlew applyAllPatches                       # regenerate sources from Paper + our patches
# edit diffluence-server/src/minecraft/java/... then commit inside that nested repo:
git -C diffluence-server/src/minecraft/java commit -am "My feature"
./gradlew :diffluence-server:rebuildMinecraftFeaturePatches
# Paper-layer changes: edit paper-server/..., commit inside paper-server, then
./gradlew :diffluence-server:rebuildPaperServerFeaturePatches
./gradlew :diffluence-server:createPaperclipJar  # separate invocation, never together with applyAllPatches
```

## Rules for a change

1. **Farms keep working.** `specs/redstone-parity.sh` must stay identical to Paper (every counter), and
   `specs/farm-parity.sh` must match Paper's farm output within run-to-run noise.
2. **Plugins keep working.** Anything that can reach outside its island stops the other islands first.
   Plugin listeners run with the world stopped unless the plugin is island-safe.
3. **No errors in long runs.** busy-100 and spread-30 for thousands of ticks without exceptions, duplicate
   entities or lost entities.
4. **Measured.** Faster than Paper in paired runs (`benchkit/scripts/campaign.sh`).

## Benchmark kit

```bash
cd benchkit && scripts/build.sh                         # bots + plugin against the stock Paper extraction
scripts/run-busy.sh mylabel stock                       # one busy-100 run on stock Paper
DIFFLUENCE_JAR=../dist/diffluence-26.3-1.0.0.jar scripts/run-busy.sh mylabel diffluence
scripts/campaign.sh specs/busy100.spec 3               # interleaved repeats of a spec
python3 scripts/paired.py runs/busy <campaign tag>      # paired comparison
specs/redstone-parity.sh rp1 stock difflux=../dist/difflux-26.3-0.1.0.jar   # exact redstone/hopper counters
specs/farm-parity.sh fp1 ../dist/difflux-26.3-0.1.0.jar 2                  # farm output vs Paper
```

Data (jars, extraction caches, world templates, plugin jars) lives in `$BENCH_DATA` (default `benchkit/data`,
not committed); runs go to `benchkit/runs`. Put the official `paper-26.3-263.jar` into `$BENCH_DATA/jars/`. The server is pinned to the V-cache CCD (`SERVER_CPUS`) and the
bots to the other CCD (`BOT_CPUS`). `hostnoise.py` records foreign CPU load and clock per run.
See [DIFFLUX-BENCHMARKS.md](DIFFLUX-BENCHMARKS.md) for the method.
