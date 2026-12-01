# Changelog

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
