# Difflux

Difflux is a multicore Minecraft server: Paper 26.3 plus Diffluence's optimisations, with each world ticked in
parallel "islands". Unlike Folia it keeps Paper's main thread and plugin model, so ordinary Bukkit/Paper plugins
keep working without changes.

## How it works (short)

Every tick, Difflux groups everything a world ticks per position (redstone and other scheduled block ticks,
water and lava, crop and random ticks, mob spawning, pistons and note blocks, mobs and items, hoppers and other
block entities) into islands: areas at least 128 blocks apart from each other. Islands of all worlds (Overworld,
Nether, End) tick at the same time on separate cores. Inside one island everything runs in vanilla order.

Inside a big, busy island (a crowded town, a big farm area), random ticks, entities and block entities are
further split into a checkerboard of sub-areas (32 or 64 blocks) that tick in parallel, one colour at a time.
Natural spawning there searches for spawn spots on several cores, then spawns the mobs in Paper's order,
because nearby chunks share the mob cap.

Each island may read and change the world up to 64 blocks past its own area, so two islands never touch the
same chunk. Inside a checkerboard the limits are smaller (a sub-area reads up to 48 or 16 blocks past itself and
changes things up to 16 blocks past it). Whatever reaches further briefly pauses all other islands and then runs
alone, as on Paper: teleports, portals, command blocks, chunk loads, the Locator Bar, raid bells, beacons and
conduits, long entity searches and paths (for example a mob with a raised follow range), big explosions, piston
chains that leave the island, lightning rods and structure searches. So does every plugin event listener and
custom mob goal, unless the plugin is marked island-safe (see [DIFFLUX-PLUGINS.md](DIFFLUX-PLUGINS.md)).

`-Ddifflux.checkReach=true` logs every block, entity or chunk access that leaves these limits without a pause.
It is slow and meant for testing.

The main thread still runs player actions, commands, scheduler tasks, chunk loading, entity tracking, weather
and time, between island phases.

## Settings (`-D` JVM flags)

| Flag | Default | Meaning |
|---|---|---|
| `difflux.islands` | `true` | `false` = plain Diffluence behaviour (one thread) |
| `difflux.islandThreads` | cores/2 − 1 (max 15) | island threads besides the main thread |
| `difflux.helperThreads` | = islandThreads | threads for checkerboard sub-areas |
| `difflux.jointWorlds` | `true` | tick the islands of all worlds together |
| `difflux.islandCellShift` | `3` | island grid cell = 2^n chunks (8 chunks = 128 blocks) |
| `difflux.checkerMinChunks` / `MinEntities` / `MinBlockEntities` | 64 / 256 / 512 | when an island is big enough to split |
| `difflux.islandSafePlugins` / `islandUnsafePlugins` | – | override a plugin's island-safe flag |
| `difflux.trustFoliaPlugins` | `false` | `true` = plugins with `folia-supported: true` count as island-safe |
| `difflux.checkReach` | `false` | log island code that reaches past its limits without a pause (testing, slow) |
| `difflux.profileStw` | `false` | print the top sources of world pauses at shutdown |

Islands need Paper's default redstone implementation (`redstone-implementation: VANILLA`); with Eigencraft or
Alternate Current a world ticks on one thread.

## Differences from Paper

Difflux is not 1:1 Paper. What can differ:

- Order of things between far-apart places in the same tick.
- Entities spawned during a tick start ticking the next tick; tracker registration and Paper's
  `EntityAdd/RemoveFromWorldEvent` happen at the end of the tick's island phase.
- Natural spawning counts the mob caps once at the start of the tick (before redstone and fluid ticks).
- Several mobs spawned at the same moment in different islands can overshoot the world mob cap by a few for
  one tick.

## Verification so far

- **Exact redstone, hopper and fluid parity:** clocks, hopper loops with comparators, observer/piston clocks,
  dropper lines and a water channel at six sites, 2,822 ticks: all 190 counters (every redstone power change by
  block type and level, hopper item moves, piston pushes, water flow events, chest contents) are identical to
  Paper, with the world split into 7 islands.
- **Farm/mechanics parity** on a busy test world (50 players: 20 far-apart bases, a town with a trading hall,
  iron and mob farms, crops, hopper storage), 2 runs each vs Paper, 7,400 ticks per run: natural spawns within
  ±4%, despawns ±2.5%, live mobs −1.4%, hopper item moves −0.0%, crop growth and chunk loads within noise.
  Explosion, water-flow and sculk counts vary from run to run on both servers; a per-chunk breakdown shows they
  come from single one-off events (a creeper crater next to water), not from different mechanics.
- **Stress:** 7,400+ ticks each with 55 players on spread bases (23 islands on average) and with 100 players around
  one town (checkerboard sub-areas every tick): no errors, no duplicate entities.
- **Farm test** (superflat, six far-apart sites = 7 islands, 2 runs each vs Paper): chicken spawner farms
  (12 spawners) produced 92/97 mobs on Paper and 91/96 on Difflux; an iron-farm trigger (three villagers in boats
  that slept recently, a zombie in a boat in view) spawned its first golem at the same tick on both (tick 101 or 201,
  the villagers' 100-tick panic check), 2–4 golems per run, and the golems killed 50–71 mobs per run on both.
- **Mob farm in a busy area** (0.2.1, superflat, a player next to a mob farm): 244 and 223 (223 in performance mode) natural spawns at the
  farm vs Paper 222-244. 0.2.0 gave 102 (spawns were tried in checkerboard order).
- **Memory** (0.2.1, 100 players exploring, live heap after full GC 3 and 12 minutes in): +96 MB, Paper +108 MB.
  0.2.0 grew by 619 MB.
- **Reach** (0.2.2, `-Ddifflux.checkReach=true`): 100 players around one town, 200 players on bases 2,048 blocks
  apart, 100 players on bases only 256 blocks apart, a natural world, the 12-plugin set, the redstone test and the
  mob farm: no access past the limits and no errors. With every mob's follow range set to 2,048 the long searches
  and paths paused the other islands (about 2,700 and 800 times) and nothing reached past the limits. Redstone:
  217 counters equal to Paper except loose items; mob farm 223 natural spawns, Paper 232 in the same session.
- Benchmarks ([DIFFLUX-BENCHMARKS.md](DIFFLUX-BENCHMARKS.md), 16 hardware threads, 3 paired reps): 100 players
  around one town −69 % mean / −65 % p99 tick vs Paper; 30 players on far-apart bases −75 % / −75 %; no tick
  over 50 ms in either. Paper's tick stays flat from 1 to 8 cores, Difflux's falls from 34.6 to 8.6 ms.
