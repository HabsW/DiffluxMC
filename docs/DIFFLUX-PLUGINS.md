# Difflux for plugin authors

Difflux ticks far-apart parts of each world ("islands") on separate threads. Paper's main thread, tick order and
Bukkit API stay. This page says what that means for plugins and how to get full speed.

## Nothing to change: your plugin keeps working

| You use | On Difflux |
|---|---|
| Event listeners | Run with every island paused, on the thread that fired the event. They see a still world, as on Paper. `Bukkit.isPrimaryThread()` is true. |
| `BukkitScheduler` (`runTask`, `runTaskTimer`, ...) | Unchanged: tasks run on the main thread between island phases, with the whole world to themselves. |
| Async tasks | Unchanged. World access from async tasks is unsafe on Difflux exactly as on Paper. |
| Commands | Unchanged: they run on the main thread. |
| Folia schedulers (`getRegionScheduler`, `getEntityScheduler`, ...) | Work, as on Paper (tasks run on the main thread). |
| Custom mob goals (Paper's `MobGoals` API) | Run with every island paused, like listeners. |
| Custom entities, goals and brain behaviours added through NMS | Run with every island paused if they are plugin code: a class from a plugin or from its libraries, or a vanilla goal or behaviour holding plugin code (a target predicate, or a list of plugin objects; checked once when it is added). |
| Movement, look or jump controls or navigation replaced through NMS | The mob ticks with every island paused while one of them is plugin code. |
| Map renderers (`MapView.addRenderer`) | Maps in item frames that a plugin draws are sent from the main thread. |
| `PlayerStatisticIncrementEvent` | Like other listeners; the statistic update around it runs with the world paused. |

The cost: each listener call made from island code pauses the other islands for a moment (typically 20–80 µs).
A plugin that listens to very frequent events (`BlockPhysicsEvent`, `EntityMoveEvent`, `InventoryMoveItemEvent`,
`BlockFromToEvent`, `BlockRedstoneEvent`) slows Difflux down towards Paper's single-thread speed while it is
installed. It is still correct.

## Full speed: mark your plugin island-safe

Add one line to `plugin.yml` or `paper-plugin.yml`:

```yaml
difflux-island-safe: true
```

`folia-supported: true` alone does not count. Difflux has no Folia classes, so a plugin that checks for Folia
finds Paper and may use code written for one thread. A server owner who knows a Folia plugin is fine can add
`-Ddifflux.trustFoliaPlugins=true` (all such plugins) or `-Ddifflux.islandSafePlugins=Name` (one plugin).

Then your listeners run directly on the island thread, in parallel with other islands (also inside a checkerboard
area). They get the same ownership checks as plugin code under the shared lock: a block, block entity or entity past
the island's limit, or a whole world's entity list, pauses the world first. You promise:

1. **Your own data is thread-safe.** Listeners of one event type can run on several threads at the same time.
   Use concurrent collections or locks for shared plugin state.
2. **Only touch what your island owns.** Inside a listener, freely use the event's own block, entity, player
   and anything near them (within ~64 blocks). For anything else, check `Bukkit.isOwnedByCurrentRegion(location)`
   / `(entity)` first. If it is false, schedule the work: `Bukkit.getRegionScheduler().run(plugin, location, task)`,
   `entity.getScheduler().run(...)` or `Bukkit.getScheduler().runTask(...)`. These run on the main thread in the
   same tick's end or the next tick, with the whole world available.
3. **No blocking waits** on the main thread from a listener (`Future.get()` on a main-thread task deadlocks
   while islands run).
4. **Don't hold your own lock while firing an event** (or calling API that fires one) that other plugins listen to:
   that event pauses the world, and if the running pause waits for your lock, Difflux has to run your pause inside
   the other one (logged as "a pause was needed while holding a lock").
5. **The thread is not Paper's "Server thread"** (for every plugin, island-safe or not). `Bukkit.isPrimaryThread()` is true, but a plugin that stored
   the main `Thread` at startup and compares against it, or keeps state in `ThreadLocal`s, sees a different thread.

The server owner can override per plugin: `-Ddifflux.islandSafePlugins=Name1,Name2` and
`-Ddifflux.islandUnsafePlugins=Name3`.

## Shared plugin lock (opt-in, `-Ddifflux.pluginLock=true`)

By default every listener of a plugin that isn't island-safe pauses the world. With the shared plugin lock, these
listeners, and the plugin's mob goals (NMS or Paper's MobGoals), brain behaviours, custom entities, replaced mob
controls and statistic listeners, run on the island thread that reached them, one at a time (all such plugin code
shares one lock), while the other islands keep ticking. The world pauses only when the plugin code reaches past its island: a block, block
entity or entity there (through the Bukkit API), a whole world's entity list, or anything Paper checks the thread
for (teleports, chunk access, entity spawning). That pause lasts until the end of the current unit of work, so the
rest of the plugin code sees a paused world as before. A pause started by plugin code ends when that plugin code
returns. `/difflux` shows `pluginRuns`, `pluginWaits`, `pluginHandoffs` and `escalations`.

One case breaks "one at a time": if the code that fires an event holds a lock, and the plugin code running at that
moment waits for that lock, the second call runs anyway (the first one can't go on before it). The two calls then
interleave, never run at the same moment, and the place is logged once.

What isn't covered: a plugin that keeps Minecraft (NMS) entities and reads or changes them directly while they are
in another island. Plugins that go through the Bukkit API are covered. This mode is new; try it on a test copy.

## For server owners: find and trust single listeners

`/difflux` shows which plugins (`pausesByPlugin=`) and which events (`pausesByEvent=`) paused the world most since
the start. If a plugin's listener for a frequent event only reads the event and the plugin's own settings, the
server owner can trust just that listener:

```
-Ddifflux.islandSafeListeners=SomePlugin:BlockPhysicsEvent,OtherPlugin:CreatureSpawnEvent
```

The event name is the class name as `/difflux` prints it. The plugin's other listeners still pause the world.

Plugin authors can do the same for their own plugin in `plugin.yml` (or `paper-plugin.yml`), for listeners that
follow the island-safe rules above while the rest of the plugin doesn't:

```yaml
difflux-island-safe-events: [BlockPhysicsEvent, InventoryMoveItemEvent]
``` Only
do this after reading the plugin's listener (or asking its author): a trusted listener that changes the world past
its island, or shared plugin state without locks, breaks the same way an island-safe plugin would.

## What runs where

- **Main thread, alone:** player packets (movement, clicks, chat, block break/place), commands, scheduler tasks,
  chunk loading, entity tracking, weather/time, raids' wave logic, joins/quits.
- **Island threads, in parallel:** scheduled block/fluid ticks (redstone, water/lava), random ticks (crops,
  growth), natural spawning, block events (pistons, note blocks), entities, block entities (hoppers, furnaces).
  Events fired from here are the ones that pause other islands for non-island-safe plugins.
- Inside one very busy island, Difflux additionally splits chunk ticks and entity ticks into a checkerboard of
  sub-areas. While that runs, **every** listener (island-safe or not) is called with the world paused, so you never
  see two threads inside one island.

## Not supported

Plugins that replace how the world ticks through Minecraft's internals (NMS), for example their own entity or block
tick loops. Custom entity classes, goals, brain behaviours and sensors that plugins add through NMS are fine: Difflux
sees that their class comes from a plugin and runs them with the other islands paused (or in parallel if the plugin
is island-safe).

## Behaviour differences you might notice

- The add-to-world bookkeeping of entities spawned during the island phase (tracker, Paper's
  `EntityAddToWorldEvent` / `EntityRemoveFromWorldEvent`) runs at its end. `isValid()` and ticking are as on Paper.
- Order of events between far-apart places within one tick is not fixed.
- Teleports, portals and command blocks run with the world paused, so they behave as on Paper.
