# Changelog

## 0.1.0 (Paper 26.3 build 263)

- First release
- Far-apart areas of each world ("islands") tick on separate cores; Overworld, Nether and End tick together
- Busy islands (crowds) are split into a checkerboard of smaller areas that tick in parallel
- Entity tracker updates run on several cores
- Teleports, portals, command blocks, chunk loads and plugin listeners run with the other islands paused
- Plugins marked `folia-supported: true` or `conflux-island-safe: true` run their listeners in parallel
- Includes Confluence's optimizations
