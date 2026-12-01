# Difflux modes

Difflux has three modes. Paper plugins work in all of them. Set the mode in `difflux.yml` in the server folder
(created on first start):

```yaml
mode: balanced
overrides:
  dab.start-distance: 64
```

Anything under `overrides:` replaces that one setting of the mode. The JVM flags `-Ddifflux.mode=...` and
`-Ddifflux.<setting>=...` win over the file.

## What each mode changes

| Setting | normal | balanced | performance |
|---|---|---|---|
| `entity-activation-check-interval` | 1 | 4 | 20 |
| `dab.enabled` | false | true | true |
| `dab.start-distance` | 48 | 48 | 12 |
| `dab.max-tick-interval` | 1 | 4 | 20 |
| `dab.distance-shift` | 8 | 8 | 8 |
| `dab.exempt` | list below | list below | list below |

- **normal**: Paper behaviour, plus Difflux's multicore ticking. Nothing else changes.
- **balanced**: Paper's entity activation range is checked every 4 ticks instead of every tick. A mob that
  walks into range can wake up to 3 ticks later, and activated mobs stay active for those ticks. Mobs more than
  48 blocks from every player run their AI (goals, target search, sensors, brain) at most every 4 ticks. They keep
  moving along their current path every tick.
- **performance**: activation is checked every 20 ticks. Mob AI slows down from 12 blocks on: the AI interval is
  the squared distance divided by 256, capped at 20 ticks (32 blocks: every 4 ticks, 72 blocks or more: every 20).
  For survival servers. Technical farms that rely on mob AI far from any player (mobs walking to a drop chute
  while you stand far away) run slower.

Never throttled in any mode (`dab.exempt`): villager, allay, axolotl, hoglin, zombified piglin, goat, warden, iron
golem, ender dragon, wither. Trading halls, iron farms and allay sorters keep working at full speed.

Redstone, hoppers, crops, fluids and natural spawning are the same in all three modes.

## Benchmarks

Same harness as [DIFFLUX-BENCHMARKS.md](DIFFLUX-BENCHMARKS.md): real bot players, interleaved runs, server
alone on the V-cache CCD of a Ryzen 9 9950X3D (8 cores / 16 threads), 1200 warmup + 3000 measured ticks, 2 runs
each. Leaf 26.3 build 39 with default settings, and "Leaf tuned" with async pathfinding, the async entity
tracker and DAB switched on.

### busy-100 (100 players: town crowd, farms, bases, explorers)

| | Mean tick | p99 | p99.9 | CPU (cores) |
|---|---|---|---|---|
| Paper | 51.9 ms | 70.6 ms | 82.6 ms | 1.45 |
| Leaf | 38.6 ms | 54.3 ms | 63.3 ms | 1.35 |
| Leaf tuned | 35.5 ms | 47.3 ms | 58.6 ms | 1.37 |
| Difflux normal | 16.7 ms | 23.6 ms | 32.9 ms | 1.87 |
| Difflux balanced | 15.1 ms | 21.1 ms | 28.4 ms | 1.74 |
| Difflux performance | 14.7 ms | 20.7 ms | 27.4 ms | 1.65 |

### small-10 on an emulated weak 2-core machine

10 players on the same world. The server got 2 cores of the CCD without V-cache with a memory-heavy load on
their SMT threads (Paper's tick is about 5x longer than on the normal setup), a 2 GB memory limit and a 1200 MB
heap. 600 warmup + 1200 measured ticks, 2 runs each.

| | Mean tick | p99 | p99.9 | CPU (cores) |
|---|---|---|---|---|
| Paper | 18.2 ms | 36.2 ms | 46.6 ms | 0.54 |
| Leaf | 15.1 ms | 33.6 ms | 46.4 ms | 0.49 |
| Leaf tuned | 14.4 ms | 29.1 ms | 37.8 ms | 0.49 |
| Difflux normal | 18.5 ms | 39.0 ms | 52.5 ms | 0.54 |
| Difflux balanced | 17.7 ms | 37.8 ms | 57.1 ms | 0.53 |
| Difflux performance | 16.6 ms | 33.9 ms | 66.3 ms | 0.50 |

With only 2 weak cores there is little for Difflux to spread out, and Leaf's many single-thread optimizations
win: Difflux normal is about as fast as Paper there and 22% behind Leaf, performance mode 10% behind. Difflux is
for machines with 4 or more cores.

No errors or exceptions in any of the 12 Difflux runs.
