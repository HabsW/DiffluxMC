# Difflux benchmarks

## Method

- Real players: bots connect over TCP and move with normal physics; the server checks them like real
  clients. A Paper plugin records Paper's own tick time (`ServerTickEndEvent#getTickDuration`).
- Configurations run interleaved (Paper, Diffluence, Difflux, repeat) and are compared per pair.
- Host: Ryzen 9 9950X3D, CachyOS, JDK 25, Aikar's G1 flags with 8 GB heap for every server. The server had
  the V-cache CCD (cpus 0-7,16-23) to itself, the bots and the desktop were on the other CCD.
- Warmup 1800 ticks after all players joined, then 4000 measured ticks.
- Jars: official Paper 26.3-263, a Diffluence 1.0.0 release candidate, Difflux 0.1.0 with default settings
  (7 island threads and 7 helper threads on 16 hardware threads).

## Workloads

- **busy-100**: 100 players. 40 in one town with a trading hall, iron and mob farms, animal pens, hopper
  storage and a redstone display, 15 AFK at farms, 20 at outlying bases, 25 explorers. Most players are in one
  island, so this is the crowd case.
- **spread-30**: 30 players, each at their own base 768 blocks apart. The usual survival SMP where people
  live far apart.
- **scaling**: spread-30 with the server limited to 1, 2, 4 and 8 cores (with their SMT threads).

## Results

Medians of 3 paired runs; the change is the median of the per-pair ratios, with how many pairs were faster.

### busy-100

| | Paper | Diffluence | Difflux | Difflux vs Paper | Difflux vs Diffluence |
|---|---|---|---|---|---|
| Mean tick | 51.9 ms | 39.8 ms | **16.0 ms** | -69.0% (3/3) | -59.0% (3/3) |
| p99 | 62.9 ms | 49.4 ms | **22.6 ms** | -65.2% (3/3) | -55.1% (3/3) |
| p99.9 | 75.0 ms | 59.2 ms | **32.0 ms** | -57.1% (3/3) | -50.1% (3/3) |
| Ticks over 50 ms | 3,011 | 34 | **0** | | |
| Process CPU | 1.37 cores | 1.32 cores | 1.80 cores | | |

3.1 islands per tick on average, at most 8. The town island is split into checkerboard sub-areas every tick.

### spread-30

| | Paper | Diffluence | Difflux | Difflux vs Paper | Difflux vs Diffluence |
|---|---|---|---|---|---|
| Mean tick | 34.1 ms | 29.4 ms | **8.5 ms** | -75.4% (3/3) | -71.1% (3/3) |
| p99 | 50.1 ms | 41.3 ms | **12.6 ms** | -74.8% (3/3) | -69.2% (3/3) |
| p99.9 | 58.5 ms | 52.6 ms | **27.2 ms** | -54.0% (3/3) | -48.3% (3/3) |
| Ticks over 50 ms | 42 | 8 | **0** | | |
| Process CPU | 0.87 cores | 0.82 cores | 1.05 cores | | |

31.4 islands per tick on average, at most 32.

### Core scaling (spread-30, 1 run per point)

| Cores | Paper mean / p99 | Difflux mean / p99 | Difflux vs Paper |
|---|---|---|---|
| 1 | 35.6 / 73.1 ms | 34.6 / 70.7 ms | -3% (no island threads on 1 core) |
| 2 | 34.0 / 46.5 ms | 19.4 / 30.1 ms | -43% |
| 4 | 33.3 / 48.0 ms | 11.8 / 18.4 ms | -64% |
| 8 | 32.7 / 49.7 ms | 8.6 / 12.6 ms | -74% |

Paper does not get faster with more cores. Difflux does, with smaller steps past 4 cores: about 14% of the
tick still runs on the main thread (players' network handling, chunk loading, entity tracking).

### Weak 8-core CPU (1 run each)

To get an idea of older or cheaper hardware, the server ran on 8 cores of the CCD without V-cache, with a
memory-heavy load on each core's second SMT thread. Paper's tick was about 5x longer than on the normal
setup, roughly an old 8-core server CPU. Shorter runs (600 + 1200 ticks).

| | Paper | Difflux |
|---|---|---|
| spread-30 | 161.6 ms, 6.2 TPS | 48.3 ms, 20.0 TPS |
| busy-100 | 264.0 ms, 3.8 TPS | 85.0 ms, 11.7 TPS |

### busy-100 with 12 plugins (0.2.2, 2 runs each)

The same 100 players with LuckPerms, EssentialsX, WorldEdit, WorldGuard, CoreProtect, ViaVersion, Chunky,
PlaceholderAPI, Multiverse-Core, GriefPrevention, DecentHolograms and TAB installed, default configs. None of them
is island-safe, so every event they listen to pauses the other islands. Same PC, 6 GB heap, 1,200 warmup and
2,400 measured ticks, measured on 2026-11-30 (a later session than the tables above).

| | Paper | Difflux 0.2.2 |
|---|---|---|
| Mean tick | 65.3 ms, 15.3 TPS | 25.3 ms, 20.0 TPS |
| p99 | 81.2 ms | 34.3 ms |
| Process CPU | 1.56 cores | 2.06 cores |

The plugins paused the islands about 2,000 times per tick (without plugins: about 4). Difflux without the plugins
ran 19.1 ms in the same session, so this plugin set costs it about a third of its speed. Plugins that listen to
more frequent events, or a bigger plugin set, cost more.

### 0.2.11 checks (2026-12-15)

- Portal crash: zombies sent from the Nether to a portal with no player near. 0.2.10 crashed within a second in 3 of 3
  runs; 0.2.11 took 4738 trips (one way and both ways) without a crash or warning
- Tick-by-tick timing of pistons, TNT, falling blocks and dispensers vs Paper: equal (11590 lines)
- Redstone and hopper counters vs Paper: equal, except the number of items lying around, which is random in Paper too
- Farms and natural spawns, 1 run: within normal random differences
- busy-100, 3 alternating runs each on 8 threads with other programs running: 0.2.10 26.1 ms, 0.2.11 25.4 ms (same)

### 0.2.10 checks (1 run each, 2026-12-03)

Tick-by-tick timing against Paper: 11,590 lines, all equal. Lock probes (also with fuzz) and the chaos plugin with
`-Ddifflux.autoFallback=false`, so they stay multicore: no errors, plugin goals never on two threads at once, no
handoffs or stuck pauses. Without that flag the probe and chaos plugins (an NMS goal in every mob) make the server
go single-threaded for 10 minutes after 30 seconds, since 0.2.9 runs NMS-level plugin code paused. busy-100 with
the 40 plugins: 47.7 ms, plugin lock held 1.0 s and waited for 0.2 s over the run.

### 0.2.8 (same session, 2 runs each, 2026-12-03)

Paper 26.3 build 273, Difflux 0.2.8, 6 GB heap (2 GB on 2 cores), 1,200 warmup and 2,400 measured ticks.

| | Paper | Difflux | Difflux, plugin lock on |
|---|---|---|---|
| busy-100 | 61.9 ms, p99 75.8 ms | 18.5 ms, p99 25.1 ms | |
| busy-100 with the 40 plugins below | 111.1 ms, p99 128.9 ms | 49.9 ms, p99 61.6 ms | 47.3 ms, p99 59.0 ms |
| 10 players, 2 weak cores (low2) | 21.7 ms, p99 34.9 ms | 17.1 ms, p99 33.5 ms | |

With the 40 plugins, ticks over 50 ms: Paper 2,400 of 2,400, Difflux 958, with the plugin lock 408. Process CPU 1.57
cores (Paper), 3.22 (Difflux), 3.21 (lock). The plugin lock is the default since 0.2.9. The only errors in the logs
were Skript's update check (GitHub answered 403), on Paper too.

2 hours of busy-100 with the 40 plugins and the plugin lock (0.2.8): 45.8 ms mean, p99 56.8 ms, 20.0 TPS, no errors
besides plugin update checks. Heap after young GC 2.94 GB at 10-20 minutes, 3.00 GB in the last 10 minutes, no full GC.

200 players on bases far apart ran out of memory at 6 GB on every server (Paper, Leaf, Difflux, Diffract), so that
workload isn't in this session.

### 0.2.5 vs 0.2.4 (same session, 1 run each, 2026-12-02)

busy-100: 0.2.4 18.2 ms, 0.2.5 18.5 ms. The read check alone, measured earlier the same day (2 runs each): 19.4 ms
with it, 19.5 ms without.

### 0.2.4 vs 0.2.3 (same session, 2 runs each, 2026-12-01)

| | 0.2.3 | 0.2.4 |
|---|---|---|
| busy-100 | 19.9 ms (19.2-20.6) | 19.0 ms (18.9-19.2) |
| 200 players far apart | 24.0 ms (23.8-24.1) | 22.4 ms (22.2-22.6) |
| 10 players, 2 weak cores | 24.9 ms (23.4-26.3) | 18.3 ms (18.3-18.3) |

The weak-core test uses the low2 setup from Diffract's benchmarks (2 slow cores, 2 GB). 0.2.3 started no island
thread there (half the CPU threads minus 1), so everything ran on the main thread. 0.2.4 starts 1 and splits the busy
town over both cores.

30 minutes of busy-100 on 0.2.4: no errors, 19.7 ms, live memory 2.2 GB after the first minutes and 2.3 GB at the end.

busy-100 with 40 plugins (the 12 above plus BlueMap, DiscordSRV, Geyser, Skript, FancyNpcs, FancyHolograms,
SkinsRestorer, Simple Voice Chat, Multiverse-Inventories, ViaBackwards, ViaRewind, PacketEvents, LifeStealZ,
VeinMiner, InvSee++, TabTPS and 12 smaller ones), 2,400 measured ticks:

| | Paper 273 | Difflux 0.2.4 |
|---|---|---|
| Mean tick | 120.5 ms, 8.3 TPS | 52.4 ms, 19.1 TPS |
| p99 | 140.9 ms | 65.7 ms |
| Process CPU | 1.58 cores | 3.26 cores |

All 40 loaded and logged the same errors as on Paper (2 lines about missing config). WorldGuard and
Multiverse-Core caused almost all pauses (about 2,000 each per tick). 0.2.3 ran the same set at 51.8 ms (1 run).

### 0.2.3 vs 0.2.2 (same session; busy-100 2 runs each, far apart 3)

| | 0.2.2 | 0.2.3 |
|---|---|---|
| busy-100 | 18.6 ms (18.4-18.9) | 19.2 ms (18.2-20.2) |
| 200 players far apart | 21.4 ms (21.0-21.8) | 21.7 ms (21.2-22.1) |

busy-100 with the 12 plugins: 0.2.3 24.2 ms, Paper 65.7 ms (2 runs each). 30 minutes of busy-100: no errors, live
memory 2.2 GB after the first minutes and 2.4 GB at the end.

### 0.2.2 vs 0.2.1 (2 runs each, same session)

| | 0.2.1 | 0.2.2 |
|---|---|---|
| busy-100 | 18.5 ms | 19.1 ms |
| 200 players far apart | 21.9 ms | 21.6 ms |

### Checks

- No errors or exceptions in any server log (26 runs).
- Same world load: entities at measurement start 6,823 / 6,782 / 6,802 (busy-100) and 7,780 / 7,757 / 7,823
  (spread-30) for Paper / Diffluence / Difflux.
