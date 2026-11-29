# Changelog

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
