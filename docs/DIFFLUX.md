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
chains that leave the island, lightning rods and structure searches. Plugin listeners and custom mob goals run one
at a time under a shared lock and pause the world when they reach past their island; plugin code at the Minecraft
(NMS) level always runs paused (see [DIFFLUX-PLUGINS.md](DIFFLUX-PLUGINS.md)).

A block, fluid, block entity or heightmap read, a block written or an entity added past the limit runs with the
other islands paused too, and that pause lasts until the end of the current unit of work (one entity, one block
tick), so what the code does with the far read also runs paused. The place is logged once ("read past the island's
limit" or "write past ..."): that means a long reach that isn't guarded where it starts. Light (Starlight keeps it
safe to read from any thread), biomes (they only change through commands and plugins, which run paused) and points of
interest (vanilla searches stay inside the limit, portal searches pause) are not checked. Difflux's own waits
(pauses, the spawn lock, helper threads) let a pause through while they wait. The same goes for an entity whose target, owner, leash holder, last attacker or an entity
in its brain's memory is past the limit (or in another world), and for TNT, evoker fangs, effect clouds, vexes and
projectiles whose owner is: it ticks with the other islands paused, because its tick reads that entity (an ender
pearl even moves its thrower). If a thread that waits for a lock held by the pausing thread had to be counted as
paused, a kept pause ends right after the read or write instead (that thread may start running once the lock is free). `-Ddifflux.checkReach=true` also logs entity moves and other accesses past the limits; it is
slow and meant for testing.

A pause can't deadlock on a lock: a thread waiting for a lock (a `synchronized` monitor or a
`java.util.concurrent` lock) held by the pausing thread, by a thread waiting for its own pause, by a parked thread or
by another thread stuck that way counts as paused. If the running pause itself waits for a lock held by a thread
that is waiting to pause (code that fires an event while holding a lock), that thread's work runs inside the running
pause, and the place is logged once. A thread that runs on while another thread holds the pause (after such a
handoff, or when a thread waiting in the middle of its work holds a lock the pause needs) parks again at its next
block or entity access, so the two don't keep running side by side. A pause that still waits 5 seconds logs what
the other island threads are doing, and again every minute.

What Difflux can't trace: a wait on something without an owner (a semaphore, a latch, a future, a shared read lock,
a plain `wait()`) in vanilla or plugin code on an island thread. A thread that is still running (slow plugin code, a
database call) is waited for as long as it takes, as Paper's tick would wait for it. If every thread left has been
waiting on something untraceable for 10 seconds, the pause goes on anyway and the server ticks single-threaded
until restart, so it can't freeze; those threads park at their next block or entity access once they wake up.
Making every such wait pause-aware would mean changing the JDK's own classes and every plugin. None has shown up in
the tests.

## Falling back to one thread

- An exception in island code doesn't crash the server: it is logged, the island's scheduled ticks that didn't run
  yet run next tick, and that world ticks single-threaded until restart (the other worlds keep their islands).
  `-Ddifflux.onFailure=crash` crashes as Paper does.
- A pause stuck for 10 seconds (see above): the whole server single-threaded until restart.
- A pause handoff (code that fires an event while holding a lock a running pause waits for), or pauses taking more
  than 85% of the multicore part of the tick for 600 ticks: single-threaded for 10 minutes.
  `-Ddifflux.autoFallback=false` turns these spells off.

While anything ticks single-threaded until restart, the console says so every 5 minutes, and `/difflux` shows it
in red on its first line with the time and the reason. `/difflux` also shows how much of the tick runs on one
thread: `tickMs` (average tick), `multicoreMs` (the part ticked on several cores, without pauses), `pausedMs` and
`singleThreaded` (the rest, in percent of the tick).

Why staying up is the default: the failed unit of work can't be rolled back (that would mean recording every block
and entity change of every island), and crashing doesn't protect the world either. Paper saves all worlds while it
shuts down after a crash, so the half-finished unit is saved there too. Paper itself already logs and goes on
after an exception in an entity or block entity tick. Island code never waits for the main thread or another island; plugin code
that blocks on a main-thread task deadlocks as it would on Paper's main thread.

`/difflux` (ops) shows the island and pause counters since the start, including the plugins and events that paused
the world most (`pausesByPlugin=`, `pausesByEvent=`). The server log prints the same line at shutdown.

The main thread still runs player actions, commands, scheduler tasks, chunk loading, entity tracking, weather
and time, between island phases.

## Settings (`-D` JVM flags)

| Flag | Default | Meaning |
|---|---|---|
| `difflux.mode` | `normal` | mode, see [DIFFLUX-MODES.md](DIFFLUX-MODES.md); every mode setting can be set as `difflux.<setting>` |
| `difflux.islands` | `true` | `false` = no island threads (Diffluence behaviour; a mode still applies) |
| `difflux.islandThreads` | CPU cores - 1 (max 15) | island threads besides the main thread. Cores are counted on Linux; elsewhere half the CPU threads |
| `difflux.helperThreads` | = islandThreads | threads for checkerboard sub-areas. Island and helper threads together never use more than CPU threads - 1 (and at least islandThreads + 1) at once |
| `difflux.jointWorlds` | `true` | tick the islands of all worlds together |
| `difflux.islandCellShift` | `3` | island grid cell = 2^n chunks (8 chunks = 128 blocks), 3 to 8 |
| `difflux.checkerMinChunks` / `MinEntities` / `MinBlockEntities` | 64 / 256 / 512 | when an island is big enough to split |
| `difflux.islandSafePlugins` / `islandUnsafePlugins` | – | override a plugin's island-safe flag |
| `difflux.islandSafeListeners` | – | `Plugin:Event,...`: trust one plugin's listeners for one event, see [DIFFLUX-PLUGINS.md](DIFFLUX-PLUGINS.md) |
| `difflux.trustFoliaPlugins` | `false` | `true` = plugins with `folia-supported: true` count as island-safe |
| `difflux.checkReads` | `true` | `false` = block, fluid, block entity and heightmap reads past the limit are not checked |
| `difflux.pluginLock` | `true` | `false` = plugin listeners of plugins that aren't island-safe pause the world instead of running under one shared lock on the island threads; see [DIFFLUX-PLUGINS.md](DIFFLUX-PLUGINS.md) |
| `difflux.onFailure` | `serial` | `crash` = an exception in island code crashes the server as on Paper |
| `difflux.autoFallback` | `true` | `false` = no single-threaded spells after handoffs or pause-heavy ticks |
| `difflux.keepPauses` | `true` | `false` = a pause for a far read or write ends right after it, not at the end of the unit of work |
| `difflux.checkReach` | `false` | log island code that reaches past its limits without a pause (testing, slow) |
| `difflux.slowStopMillis` | 5000 | a pause that waits this long logs the other island threads' stacks (then once a minute) |
| `difflux.slowPluginCallMillis` | 100 | a plugin listener that runs longer during the island phase is logged with its plugin |
| `difflux.fuzz` | `false` | island threads wait for random short moments (testing races; results must not change) |
| `difflux.profileStw` | `false` | print the top sources of world pauses at shutdown |
| `difflux.splitSpawn` | `true` | search spawn spots of a crowded island on several cores |
| `difflux.stwSpinNanos` | 50000 | longest spin of a thread waiting for a pause; parked threads spin about as long as recent pauses lasted. `0` = never spin (CPU-limited hosts) |
| `diffluence.disable` | `false` | `true` = all Diffluence and Difflux changes off |
| `diffluence.verify` | `false` | check Diffluence's shortcuts against the vanilla code at run time (slow) |
| `diffluence.workers` | min(8, threads/2) | Diffluence worker threads |

Islands need Paper's default redstone implementation (`redstone-implementation: VANILLA`); with Eigencraft or
Alternate Current a world ticks on one thread. Both keep one wire network per world and update it in an order
that spans the world, so they can't be split into islands without rewriting them. Not planned.

## Differences from Paper

Difflux is not 1:1 Paper. What can differ:

- Order of things between far-apart places in the same tick.
- Tracker registration and Paper's `EntityAdd/RemoveFromWorldEvent` of entities spawned or removed during the
  island phase happen at its end, in the order they happened. The entities themselves tick when they would on Paper.
- Raids, the dragon fight and the custom spawners (phantoms, patrols, cats, wandering traders, sieges) run before
  block ticks instead of between them and the entities. What they spawn ticks the same tick, as in vanilla.
- Scheduled block ticks are collected after the chunk loading updates of the tick.
- The whole-world mob cap is counted before redstone and fluid ticks (per-player caps are exact).
- The order in which loot tables draw from their random sequences depends on which island gets there first.

Why these stay: making the mob cap count, raids and the custom spawners land exactly where Paper has them needs
every island to wait for all others between block ticks and the rest of the tick, every tick (a barrier). Only
mobs added or removed by redstone or water in that same tick change the count, so the barrier would cost more than
it fixes. Loot sequences can't match Paper either: Paper draws in the order of one thread, and seeding per island
isn't stable because islands are formed anew every tick.

## Verification so far

- **Exact timing** (0.2.3, `benchkit/specs/timing-parity.sh`): pistons from repeaters with every delay, sticky
  pistons with pulses of 1 to 5 ticks, observers, dust cut by a landing block at six offsets, TNT, falling sand and
  dispensers at five sites, every block and entity written down each tick for 120 ticks: 11,590 lines, all equal to
  Paper. 0.2.2 and older differ in 2,320 of them (pistons, TNT and falling blocks one tick late). 0.2.4 vs Paper
  build 273: all equal.
- **Plugins that are not island-safe** (0.2.4, `benchkit/probe`): 100 players, one island-safe plugin that fires its
  own event while holding a lock, one normal plugin that listens to it and to statistic changes and adds an NMS goal
  to every mob. 88,011 events and 573 statistic events in 1,800 ticks, the plugin's goal never ran on two threads at
  once, no hang. 0.2.3 froze on the same test.
- **Locks across pauses** (0.2.5, `benchkit/probe`, 100 players on bases 2,048 blocks apart): the island-safe plugin
  also fires its event while holding a `ReentrantLock` and a chain of two locks. About 195,000 events per run, about
  2,000 of them found the lock taken by another island, no hang, also with `-Ddifflux.fuzz=true`. 0.2.4 hung after a
  few seconds; the first 0.2.5 build too (a pause waiting for a lock held by a thread waiting for that pause).
- **Chaos plugin** (0.2.5, `benchkit/probe/chaos`, busy town, 3,000 ticks, also with fuzz): random far teleports,
  block changes, spawns, removals, explosions, team changes and far targets and leashes from events, plus plugin code
  in vanilla goals, look controls and a map renderer. No errors, every part of the plugin ran on one thread at a time
  (as on Paper). About 7 reads per tick went past a limit (mobs the plugin moved mid-tick) and ran paused.
- **Timing with fuzz** (0.2.5): 11,590 lines equal to Paper with `-Ddifflux.fuzz=true` too.
- **Redstone, hopper and fluid counts:** clocks, hopper loops with comparators, observer/piston clocks,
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
  0.2.4: the same set with no access past the limits, no write that needed a pause, no errors.
- **Mob farm** (0.2.4 vs Paper build 273, 4 runs each): 170-201 natural spawns, Paper 165-212. Paper 273 gives
  fewer than 263 on this farm on its own.
- Benchmarks ([DIFFLUX-BENCHMARKS.md](DIFFLUX-BENCHMARKS.md), 16 hardware threads, 3 paired reps): 100 players
  around one town −69 % mean / −65 % p99 tick vs Paper; 30 players on far-apart bases −75 % / −75 %; no tick
  over 50 ms in either. Paper's tick stays flat from 1 to 8 cores, Difflux's falls from 34.6 to 8.6 ms.
