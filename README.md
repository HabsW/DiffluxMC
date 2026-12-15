# Difflux

A multicore Paper fork for Minecraft 26.3. Areas of the world that are far apart tick on different CPU cores
at the same time, so the server uses more of your CPU instead of one core. Paper's plugin API and main thread
stay, so normal plugins keep working, and farms and redstone timing were tested against Paper.

- Minecraft: Java Edition 26.3
- Based on: Paper 26.3 build 273 + [Diffluence](https://github.com/HabsW/DiffluenceMC)
- Java: 25
- Plugins: Bukkit, Spigot and Paper plugins (it's server software, no mod loader needed)
- Best on CPUs with 4 or more cores

## Numbers

Mean tick on the same PC (Ryzen 9 9950X3D, 8 cores / 16 threads for the server), bots as players, 2 runs each,
Paper 26.3 build 273 vs Difflux 0.2.8, 2026-12-03:

| | Paper | Difflux |
|---|---|---|
| 100 players around one town | 61.9 ms (16.1 TPS) | 18.5 ms (-70%) |
| Same with 40 plugins | 111.1 ms (9.0 TPS) | 47.3 ms (-57%) |
| 10 players on 2 slow cores, 2 GB heap | 21.7 ms | 17.1 ms (-21%) |
| 30 players on far-apart bases (0.1.0, 3 runs) | 34.1 ms | 8.5 ms (-75%) |

The 40-plugin row uses the shared plugin lock, the default since 0.2.9 (without it 49.9 ms). Paper's tick stays the
same from 1 to 8 cores, Difflux's goes from 34.6 ms to 8.6 ms. On an emulated weak 8-core CPU, Paper ran the
30-player world at 6 TPS and Difflux at 20 TPS.

All benchmarks: [docs/DIFFLUX-BENCHMARKS.md](docs/DIFFLUX-BENCHMARKS.md).

## Download

**[Download difflux-26.3-0.2.11.jar](https://github.com/HabsW/DiffluxMC/releases/download/v0.2.11/difflux-26.3-0.2.11.jar)**

Older and newer versions are on the [releases page](https://github.com/HabsW/DiffluxMC/releases).

This is an early version. Back up your worlds and try it on a test copy first.

Update from any older version. Before 0.2.11 the server could crash when a mob walked back from the Nether through a
portal with no overworld player near it. Before 0.2.5 island code could read blocks or entities in an area ticking on
another core, and plugin code inside mob AI could run on several threads. Before 0.2.4 a plugin listening to
statistic changes could freeze the server.
Before 0.2.3 pistons, TNT and falling blocks were one tick late compared to Paper
(short pulses into sticky pistons could end differently). Before 0.2.2 code could reach into an area that was
ticking on another core. Before 0.2.1 memory grew while players explored and mob farms in busy areas were halved.

## Install

1. Stop your server and back up your worlds.
2. Replace your Paper jar with the Difflux jar.
3. Start it the same way as Paper:

```
java -Xms8G -Xmx8G -jar difflux-26.3-0.2.11.jar --nogui
```

Configs, worlds and plugins work as they are.

Going back to Paper: stop the server and start the Paper jar again. Worlds, configs and plugin data are the same
format, nothing needs converting.

## How it works

Every tick, everything that ticks (redstone, water, crops, spawning, mobs, hoppers and other block entities)
is grouped into islands: areas at least 128 blocks apart. Islands from all worlds tick at the same time, one
core each, and inside an island everything runs in vanilla order. A big crowd in one place gets split further
into a checkerboard of smaller areas.

Anything that reaches further (teleports, portals, command blocks, chunk loads, beacons) pauses the other islands
for a moment and runs alone, like on Paper. Plugin code runs one call at a time, like on Paper. More in [docs/DIFFLUX.md](docs/DIFFLUX.md).

## Modes

Pick one in `difflux.yml` (created on first start). Plugins work in all three.

- **normal**: Paper behaviour plus multicore ticking (the default)
- **balanced**: entity activation checked every 4 ticks, mobs 48+ blocks from every player run their AI less often
- **performance**: for survival servers, mob AI slows down from 12 blocks out; farms that need far-away mob AI
  run slower

Every setting of a mode can be overridden on its own. With 100 players on 16 threads: normal 16.7 ms mean tick,
balanced 15.1 ms, performance 14.7 ms (Leaf: 38.6 ms). Details and the weak-CPU numbers:
[docs/DIFFLUX-MODES.md](docs/DIFFLUX-MODES.md).

## Plugins

Plugins work without changes. Plugin code runs one call at a time like on Paper, and when it reaches past its
island the other islands pause, so it sees the world like on Paper. A plugin that listens to very frequent events
(block physics, entity moves, hopper moves) makes Difflux slower while it's installed, but still correct.

With 100 players and 40 common plugins (LuckPerms, EssentialsX, WorldEdit, WorldGuard, Geyser, Skript and others),
Difflux ran 47.3 ms per tick and Paper 111.1 ms (9 TPS). Tested plugins:
[docs/DIFFLUX-PLUGINS.md](docs/DIFFLUX-PLUGINS.md#tested-plugins).

Plugin authors can get full speed by adding `difflux-island-safe: true` to `plugin.yml`. See
[docs/DIFFLUX-PLUGINS.md](docs/DIFFLUX-PLUGINS.md).

Custom entities, goals and brain behaviours that plugins add through Minecraft's internals (NMS) run with the other
islands paused. A plugin that adds such code to every mob pauses the world so often that Difflux switches to one
thread for 10 minutes at a time (it's faster then). Not supported: plugins that replace how the world ticks (their
own tick loops through NMS).

## Differences from Paper

- Things happening at far-apart places in the same tick can happen in a different order.
- Loot tables draw from their random sequences in the order islands get there.
- The whole-world mob cap is counted before redstone and fluid ticks (per-player caps are exact).
- Phantoms, patrols, cats and wandering traders spawn at the end of the tick, so they start ticking the next tick.
- Raids and the dragon fight run at the start of the tick, before redstone.
- Needs Paper's default redstone implementation. With Eigencraft or Alternate Current a world ticks on one
  thread.

## Don't use this if

- You need exactly Paper's behaviour (use [Diffluence](https://github.com/HabsW/DiffluenceMC) or Paper)
- Your server runs on 1 or 2 cores (Difflux has little to split; Diffract's low edition is made for that)
- A plugin replaces how the world ticks through Minecraft's internals, or you use Eigencraft / Alternate Current
  redstone (that world ticks on one thread)
- You can't keep a backup and try it on a test copy first

## Difflux or Diffluence?

**Difflux** (this one)
- Uses many cores: 57-75% shorter ticks than Paper on 8 cores in the tests above
- Tested against Paper: piston, TNT, falling block and dispenser timing identical tick by tick (since 0.2.3),
  redstone, hopper and water counts identical, mob farms (since 0.2.1) and iron farms within run-to-run noise
- Plugins keep working, island-safe plugins run in parallel
- Newer and less tested, not exactly Paper

**[Diffluence](https://github.com/HabsW/DiffluenceMC)**
- Behaves exactly like Paper, checked at run time
- About 15-25% shorter ticks on busy servers
- The safe choice if you need exact Paper behaviour

## Settings

JVM flags, all optional:

| Flag | Default | |
|---|---|---|
| `-Ddifflux.mode=balanced` | normal | mode (or set it in `difflux.yml`) |
| `-Ddifflux.islands=false` | on | no island threads (Diffluence; a mode still applies) |
| `-Ddifflux.islandThreads=N` | CPU cores - 1, max 15 | island threads besides the main thread |
| `-Ddifflux.islandSafePlugins=A,B` | | treat these plugins as island-safe |
| `-Ddifflux.islandUnsafePlugins=C` | | treat these plugins as not island-safe |
| `-Ddifflux.trustFoliaPlugins=true` | off | treat plugins with `folia-supported: true` as island-safe |
| `-Ddifflux.pluginLock=false` | on | plugin listeners pause the world instead of sharing one lock (0.2.8 behaviour) |

The other flags are in [docs/DIFFLUX.md](docs/DIFFLUX.md).

## Building

Needs JDK 25, git and python3 (Linux).

```
./build.sh
```

The jar ends up in `dist/`. Patch workflow, parity tests and the benchmark kit:
[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## What to test next

- Real players and long uptimes (days, not hours; the longest test so far was 2 hours with 40 plugins)
- More farm designs: raid farms, gold farms through portals, item sorters, chunk loaders
- Real players with big plugin setups (40 plugins tested with bots so far)
- Player handling on several cores (about 14% of the tick is still single-threaded)
- 16+ core CPUs and real low-end hardware instead of the emulated weak CPU

## License

GPLv3, same as Paper. See [LICENSE](LICENSE). Not affiliated with PaperMC, so please report problems here
and not to the Paper team.

Parts of the code were written with help from AI tools.
