# Conflux for plugin authors

Conflux ticks far-apart parts of each world ("islands") on separate threads. Paper's main thread, tick order and
Bukkit API stay. This page says what that means for plugins and how to get full speed.

## Nothing to change: your plugin keeps working

| You use | On Conflux |
|---|---|
| Event listeners | Run with every island paused, on the thread that fired the event. They see a still world, as on Paper. `Bukkit.isPrimaryThread()` is true. |
| `BukkitScheduler` (`runTask`, `runTaskTimer`, ...) | Unchanged: tasks run on the main thread between island phases, with the whole world to themselves. |
| Async tasks | Unchanged. World access from async tasks is unsafe on Conflux exactly as on Paper. |
| Commands | Unchanged: they run on the main thread. |
| Folia schedulers (`getRegionScheduler`, `getEntityScheduler`, ...) | Work, as on Paper (tasks run on the main thread). |

The cost: each listener call made from island code pauses the other islands for a moment (typically 20–80 µs).
A plugin that listens to very frequent events (`BlockPhysicsEvent`, `EntityMoveEvent`, `InventoryMoveItemEvent`,
`BlockFromToEvent`, `BlockRedstoneEvent`) slows Conflux down towards Paper's single-thread speed while it is
installed. It is still correct.

## Full speed: mark your plugin island-safe

Add one line to `plugin.yml` (or `paper-plugin.yml`):

```yaml
conflux-island-safe: true   # or: folia-supported: true
```

Plugins written for Folia already qualify: `folia-supported: true` is honoured.

Then your listeners run directly on the island thread, in parallel with other islands. You promise:

1. **Your own data is thread-safe.** Listeners of one event type can run on several threads at the same time.
   Use concurrent collections or locks for shared plugin state.
2. **Only touch what your island owns.** Inside a listener, freely use the event's own block, entity, player
   and anything near them (within ~64 blocks). For anything else, check `Bukkit.isOwnedByCurrentRegion(location)`
   / `(entity)` first. If it is false, schedule the work: `Bukkit.getRegionScheduler().run(plugin, location, task)`,
   `entity.getScheduler().run(...)` or `Bukkit.getScheduler().runTask(...)`. These run on the main thread in the
   same tick's end or the next tick, with the whole world available.
3. **No blocking waits** on the main thread from a listener (`Future.get()` on a main-thread task deadlocks
   while islands run).

The server owner can override per plugin: `-Dconflux.islandSafePlugins=Name1,Name2` and
`-Dconflux.islandUnsafePlugins=Name3`.

## What runs where

- **Main thread, alone:** player packets (movement, clicks, chat, block break/place), commands, scheduler tasks,
  chunk loading, entity tracking, weather/time, raids' wave logic, joins/quits.
- **Island threads, in parallel:** scheduled block/fluid ticks (redstone, water/lava), random ticks (crops,
  growth), natural spawning, block events (pistons, note blocks), entities, block entities (hoppers, furnaces).
  Events fired from here are the ones that pause other islands for non-island-safe plugins.
- Inside one very busy island, Conflux additionally splits chunk ticks and entity ticks into a checkerboard of
  sub-areas. While that runs, **every** listener (island-safe or not) is called with the world paused, so you never
  see two threads inside one island.

## Behaviour differences you might notice

- Entities spawned during a tick start ticking the next tick; their add-to-world bookkeeping (tracker, Paper's
  `EntityAddToWorldEvent` / `EntityRemoveFromWorldEvent`) runs at the end of the island phase of that tick.
- Order of events between far-apart places within one tick is not fixed.
- Teleports, portals and command blocks run with the world paused, so they behave as on Paper.
