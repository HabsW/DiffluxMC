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

1. **Same timing as Paper.** `specs/timing-parity.sh` must give the same file as Paper, `specs/redstone-parity.sh`
   the same counters (except loose items), and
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
DIFFLUENCE_JAR=../dist/difflux-26.3-0.2.10.jar scripts/run-busy.sh mylabel diffluence
scripts/campaign.sh specs/busy100.spec 3               # interleaved repeats of a spec
python3 scripts/paired.py runs/busy <campaign tag>      # paired comparison
specs/redstone-parity.sh rp1 stock difflux=../dist/difflux-26.3-0.2.10.jar   # exact redstone/hopper counters
specs/timing-parity.sh t1 stock new=../dist/difflux-26.3-0.2.10.jar         # piston/TNT/falling block timing, then: diff runs/timing-t1-stock.tsv runs/timing-t1-new.tsv
specs/farm-parity.sh fp1 ../dist/difflux-26.3-0.2.10.jar 2                  # farm output vs Paper
```

Plugin tests in `benchkit/probe` (build each folder into a jar with `javac` against the server jar, as the bench
plugin): `safe` is an island-safe plugin that fires its own event while holding a monitor, a `ReentrantLock` and a
chain of two locks; `unsafe` is a normal plugin that listens to it and to statistic changes and adds an NMS goal to
every mob; `chaos` is a normal plugin that does random world-wide actions from events and puts its code into vanilla
goals, look controls and a map renderer. Run them with `PLUGINS_DIR` on a world with far-apart bases
(`-Dbench.spread=2048`); the files they write (`-Dprobe.out`, `-Dchaos.out`) must show no counter above 1 for
"MaxConcurrent", and the server must not hang. `-Ddifflux.fuzz=true` adds random short waits on the island threads;
the timing and redstone tests must still match Paper with it.

Data (jars, extraction caches, world templates, plugin jars) lives in `$BENCH_DATA` (default `benchkit/data`,
not committed); runs go to `benchkit/runs`. Put the official `paper-26.3-263.jar` into `$BENCH_DATA/jars/`;
`scripts/build.sh` unpacks it on the first run. The busy-100 world is built once with
`TEMPLATE=fresh BUILD=1 KEEP_WORLD=1 scripts/run-busy.sh make-world stock`; copy the kept `world` folder to
`$BENCH_DATA/templates/busy263`. The published numbers use `WARMUP=1800 MEASURE=4000`.

The default CPU lists are for a Ryzen 9 9950X3D: server on the V-cache CCD (`SERVER_CPUS=0-7,16-23`), bots on the
other one (`BOT_CPUS=8-15,24-31`). Change both for your CPU. `hostnoise.py` records foreign CPU load per run.
See [DIFFLUX-BENCHMARKS.md](DIFFLUX-BENCHMARKS.md) for the method.
