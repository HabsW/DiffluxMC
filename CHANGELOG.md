# Changelog

## 0.2.11 (Paper 26.3 build 273)

- Fixed a crash (`Cannot read field "nearbyPlayers"`, `ChunkMap.diffluenceParallelTrackerTick`): a mob walked from the
  Nether to the overworld through a portal and despawned in the same tick because no overworld player was near. All
  earlier versions that tick worlds together have this bug. Bookkeeping that waits for the end of the multicore part now
  runs in the order it happened across all worlds, before any world goes on
- A removed entity that is still listed for tracking is dropped with a warning instead of crashing the server
- Block events, scheduled-tick checks and path updates caused in another world (a portal built there by an arriving mob)
  go to that world; before, they were filed under the world the mob came from

## 0.2.10 (Paper 26.3 build 273)

- An exception in island code makes only that world tick single-threaded; the other worlds keep their islands
- While anything ticks single-threaded until restart, the console says so every 5 minutes and `/difflux` shows it
  first, with the time and the reason
- A pause waits for threads that are still running (slow plugin code, a database call), as Paper's tick would; it
  only goes on without threads that have waited 10 seconds on something it can't trace
- A thread that ran on during another thread's pause (a handoff, or a wait holding a lock the pause needs) parks
  again at its next block or entity access
- Plugin listeners slower than 100 ms while islands tick are logged with the plugin (`/difflux`: `slowPluginCalls`)
- `/difflux` shows how long plugin code held the plugin lock and how long threads waited for it
- Plugin code looking up an entity by id or UUID through Minecraft's methods pauses first if it is far away
- Docs: why errors don't crash, why one plugin lock, why loot, mob cap and raid order can't be exact, Eigencraft
  and Alternate Current not planned

## 0.2.9 (Paper 26.3 build 273)

- The shared plugin lock is on by default (`-Ddifflux.pluginLock=false` turns it off): with 100 players and 40
  plugins 5% faster than pausing the world for every listener, with half as many ticks over 50 ms
- An exception in island code no longer crashes the server: it is logged and the server ticks single-threaded
  (`-Ddifflux.onFailure=crash` keeps Paper's behaviour); the island's remaining scheduled ticks run next tick
- A pause that waits 10 seconds for something it can't trace goes on and the server ticks single-threaded, instead
  of freezing; pause handoffs and pause-heavy ticks switch to single-threaded for 10 minutes
- `/difflux` shows the average tick, the multicore part, the paused part, the single-threaded share and why the
  server fell back to one thread
- Plugin code at the Minecraft (NMS) level (custom entities, NMS goals, brains, replaced controls) runs paused again,
  also with the plugin lock; Bukkit-level plugin code (listeners, MobGoals, statistics) keeps the lock
- Plugin code changing a far entity through Minecraft's methods (health, damage, target, riding) pauses first; a far
  target set by a listener makes the rest of the unit run paused
- README: current numbers, "Don't use this if", going back to Paper; plugin compatibility table

## 0.2.8 (Paper 26.3 build 273)

- Shared plugin lock (`-Ddifflux.pluginLock=true`): also covers plugin mob goals (NMS and Paper's MobGoals), brain
  behaviours, custom entities, replaced mob controls and statistic listeners, not only events
- A pause started by plugin code ends when that plugin code returns, so a lock held around the event is released
  after the pause and the island waiting for it can't run inside it
- Plugin calls that had to interleave (the lock holder waited for a lock the next caller held) are logged once
- Listeners of island-safe plugins run inline everywhere, also inside a checkerboard area, with the same ownership
  checks as plugin code under the lock (before: they paused the world there)
- Compile and start checked only; tests to follow

## 0.2.7 (Paper 26.3 build 273)

- New, opt-in: `-Ddifflux.pluginLock=true` runs listeners of plugins that aren't island-safe on the island thread
  under one shared lock instead of pausing the world. Plugin code still runs one call at a time; it pauses the world
  only when it reaches past its island (a far block, block entity or entity, a whole world's entity list, anything
  Paper checks the thread for), and that pause lasts to the end of the unit of work
- Far-link checks also cover brain memories (attack, avoid and hurt-by targets of wardens, piglins, villagers and
  others), the last attacker and attacked mob, and the owners of TNT, evoker fangs, effect clouds and vexes
- Waiting for the spawn lock no longer ends a kept pause

## 0.2.6 (Paper 26.3 build 273)

- A pause for a read or write past an island's limit now lasts until the end of that unit of work (one entity, one
  block tick): what the code does with the far read also runs paused, and more far reads in it need no new pause
- Block entity and heightmap reads are checked too (before: block and fluid states)
- The plugin-code scan also looks into collections, maps and arrays a goal or behaviour holds
- Plugin authors can list island-safe events in plugin.yml: `difflux-island-safe-events: [BlockPhysicsEvent, ...]`
- `/difflux` shows read and write pauses and kept pauses
- Short tests only (deadlock and chaos plugins, tick timing vs Paper); longer soaks still to come

## 0.2.5 (Paper 26.3 build 273)

- Block and fluid reads past an island's limit now run with the other islands paused (before, only writes were
  checked), logged once
- Mobs whose target, owner or leash holder is past the island's limit or in another world, and projectiles whose
  thrower is, tick with the other islands paused (an ender pearl could move its thrower from another island)
- Plugin code inside vanilla mob AI runs with the other islands paused: a vanilla goal or behaviour holding a plugin's
  code (a target predicate, for example), movement, look and jump controls and navigation replaced by a plugin, and
  classes from a plugin's libraries
- Maps in item frames drawn by a plugin's MapRenderer are sent from the main thread (the renderer ran on helper threads)
- Pauses can't deadlock on java.util.concurrent locks, on chains of threads waiting for each other, or when code
  that holds a lock fires an event while the running pause waits for that lock (it then runs inside the running
  pause, logged once); a pause that waits 5 seconds logs what the other island threads are doing
- New `/difflux` command: island and pause counters, including the events that paused the world most
- `-Ddifflux.islandSafeListeners=Plugin:Event` trusts one plugin's listeners for one event
- `-Ddifflux.fuzz=true` for testing: island threads wait for random moments to shake out races
- About the same speed as 0.2.4: 100 players in one town 18.5 ms (0.2.4: 18.2, one run each); the read check
  costs nothing measurable

## 0.2.4 (Paper 26.3 build 273)

- Fixed a possible freeze: a plugin listening to statistic changes could stop the world while another island waited
  for the same player's statistics (since 0.2.3)
- A pause can no longer deadlock on a lock held by the thread that pauses the world, whatever code took the lock
- Custom entities, goals, brain behaviours and sensors that plugins add through NMS run with the other islands paused
- Block writes and entities added past an island's limit run with the other islands paused and are logged once
- If an island fails, the other islands stop at their next safe point before the crash, as Paper stops at the error
- Island threads default to CPU cores - 1 (Linux counts cores; was half the CPU threads); island and helper threads
  share the cores and no longer use more than the machine has; waiting threads spin about as long as recent pauses
- Phantoms, patrols, cats and traders spawn before the island phase and tick the same tick, as in vanilla
- The shutdown log names the plugins that paused the world most
- Paper 26.3 build 273
- Speed in the same session: 100 players in one town 19.0 ms (0.2.3: 19.9), 200 players far apart 22.4 ms (24.0),
  10 players on 2 weak cores 18.3 ms (24.9). 100 players with 40 plugins: 52.4 ms, Paper 120.5 ms

## 0.2.3 (Paper 26.3 build 263)

- Fixed timing: pistons, TNT, falling blocks and other things created during a tick were one tick late, and short
  pulses into sticky pistons could end differently. Now equal to Paper tick by tick (new test in the benchmark kit)
- Fixed: an interrupted tick thread could hang the server
- Fixed: shared state several areas could change at once (loot randomness, TNT and wakeup limits, stats, per-player
  mob caps, hopper event setting per world), PlayerVelocityEvent on several threads, a possible scoreboard deadlock
- Fixed: unloaded worlds stayed in memory
- Line of sight past an area's limit pauses the other areas; fewer unneeded pauses (Locator Bar, chunk tickets)
- A single busy world uses several cores every tick; bad values in `difflux.yml` no longer stop the start
- start.sh finds the jar, `/version` shows the Difflux version
- About the same speed as 0.2.2: 100 players in one town 19.2 ms (0.2.2: 18.6), 200 players far apart 21.7 ms (21.4)

## 0.2.2 (Paper 26.3 build 263)

- Island code that would reach more than 64 blocks past its island now pauses the other islands first: long
  entity searches and paths (for example mobs with a raised follow range), big explosions, piston chains that
  leave the island, far teleports and very fast entities, lightning rods, structure searches, conduits and
  beacons with a large range, the dragon's gateway. Before, these could touch another island while it ticked
- Custom mob goals from plugins (Paper's MobGoals API) run with the other islands paused unless the plugin is
  island-safe
- `folia-supported: true` no longer makes a plugin island-safe on its own, since such plugins find no Folia
  classes and may use code written for one thread. `-Ddifflux.trustFoliaPlugins=true` restores the old behaviour
- `-Ddifflux.checkReach=true` logs any island code that reaches past these limits (for testing)
- Same speed as 0.2.1 (busy-100 19.1 vs 18.5 ms, 200 players far apart 21.6 vs 21.9 ms). With 12 common
  plugins and 100 players: 25.3 ms, Paper 65.3 ms

## 0.2.1 (Paper 26.3 build 263)

- Fixed a memory leak: every area of the world kept the mobs of the last tick it was active in, so memory grew
  while players explored (with 100 players about 70 MB per minute)
- Fixed mob farms in busy areas: spawns were tried in a different order than on Paper and the farm got about
  half of Paper's natural spawns. Spawn spots are still searched on several cores, but mobs spawn in Paper's order
- Same speed as 0.2.0

## 0.2.0 (Paper 26.3 build 263)

- Modes: normal (unchanged), balanced and performance, set in `difflux.yml`, every setting overridable
- Entity activation range check interval (balanced: every 4 ticks, performance: every 20)
- Distance-based AI throttling for mobs far from players (villagers, allays, golems and a few others exempt)

## 0.1.0 (Paper 26.3 build 263)

- First release
- Far-apart areas of each world ("islands") tick on separate cores; Overworld, Nether and End tick together
- Busy islands (crowds) are split into a checkerboard of smaller areas that tick in parallel
- Entity tracker updates run on several cores
- Teleports, portals, command blocks, chunk loads and plugin listeners run with the other islands paused
- Plugins marked `folia-supported: true` or `difflux-island-safe: true` run their listeners in parallel
- Includes Diffluence's optimizations
