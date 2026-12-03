# Difflux for plugin authors

Difflux ticks far-apart parts of each world ("islands") on separate threads. Paper's main thread, tick order and
Bukkit API stay. This page says what that means for plugins and how to get full speed.

## Nothing to change: your plugin keeps working

| You use | On Difflux |
|---|---|
| Event listeners | Run on the thread that fired the event, one plugin call at a time (one shared lock), while the other islands keep ticking. Anything past the island (a far block or entity, a world's entity list, teleports, chunk access) pauses the world first, so they see the world as on Paper. `Bukkit.isPrimaryThread()` is true. |
| `BukkitScheduler` (`runTask`, `runTaskTimer`, ...) | Unchanged: tasks run on the main thread between island phases, with the whole world to themselves. |
| Async tasks | Unchanged. World access from async tasks is unsafe on Difflux exactly as on Paper. |
| Commands | Unchanged: they run on the main thread. |
| Folia schedulers (`getRegionScheduler`, `getEntityScheduler`, ...) | Work, as on Paper (tasks run on the main thread). |
| Custom mob goals (Paper's `MobGoals` API) | Like listeners. |
| Custom entities, goals and brain behaviours added through NMS | Run with every island paused if they are plugin code: a class from a plugin or from its libraries, or a vanilla goal or behaviour holding plugin code (a target predicate, or a list of plugin objects; checked once when it is added). |
| Movement, look or jump controls or navigation replaced through NMS | The mob ticks with every island paused while one of them is plugin code. |
| Map renderers (`MapView.addRenderer`) | Maps in item frames that a plugin draws are sent from the main thread. |
| `PlayerStatisticIncrementEvent` | Like other listeners, together with the statistic update around it. |

The cost: plugin code reached from island threads runs one call at a time, and each call that reaches past its
island pauses the other islands for a moment (typically 20–80 µs). A plugin that listens to very frequent events (`BlockPhysicsEvent`, `EntityMoveEvent`, `InventoryMoveItemEvent`,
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

## Shared plugin lock (default since 0.2.9)

Listeners of plugins that aren't island-safe, goals added through Paper's MobGoals API and statistic listeners run on the island thread that reached
them, one at a time (all such plugin code shares one lock), while the other islands keep ticking. Plugin code at the
Minecraft (NMS) level (custom entities, NMS goals, brain behaviours, replaced mob controls) always runs with the
world paused: it reads and changes entities directly, past any ownership check. The world pauses only when the plugin code reaches past its island: a block, block
entity or entity there (through the Bukkit API), a whole world's entity list, or anything Paper checks the thread
for (teleports, chunk access, entity spawning). That pause lasts until the end of the current unit of work, so the
rest of the plugin code sees a paused world as before. A pause started by plugin code ends when that plugin code
returns. `/difflux` shows `pluginRuns`, `pluginWaits`, `pluginHandoffs` and `escalations`.

Two cases let plugin calls interleave (never run at the same moment): plugin code that waits at a Bukkit call for
the world to pause, while another island's listener runs inside that pause (the same shape as an event fired from
inside a listener on Paper); and code that fires an event while holding a lock the running plugin code waits for
(the second call runs anyway, since the first can't go on; logged once, and the server ticks single-threaded for 10
minutes). The thread that ran on parks again at its next block or entity access. Plugin code that changes a far
entity through Minecraft's own methods (health, damage, target, riding) is checked too, and so is looking an
entity up by id or UUID through Minecraft's methods; a far target set by a listener makes the rest of that unit of
work run paused. Plain reads of a far entity's fields (position, motion) from NMS code are not checked: those
getters are on vanilla's busiest paths (every collision and AI check), and plugin code has to reach a far entity
first, through the Bukkit API, an entity lookup (both checked) or a nearby entity's target, owner or leash holder
(that entity then ticks paused).

What isn't covered: a plugin that keeps Minecraft (NMS) entities and reads or changes them directly while they are
in another island. Plugins that go through the Bukkit API are covered.

With 100 players and 40 plugins the lock ran 5% faster than pausing the world for every listener (47.3 ms vs
49.9 ms mean tick) and had half as many ticks over 50 ms. `/difflux` shows how long plugin code held the lock
(`pluginLockHeldMs`) and how long island threads waited for it (`pluginLockWaitMs`).

The lock itself is not what makes a big plugin list slower. In a 3-minute run with 100 players and the 40 plugins
(0.2.10), plugin code held the lock 1.0 s in total and threads waited 0.2 s for it, while the tick was 47 ms. The
extra time of a big plugin list is spent outside the lock: about a fifth of the tick ran on one thread (plugin
tasks, packets, the main thread's share).

Why one lock and not one per plugin: plugin calls cross plugins all the time (Vault, PlaceholderAPI, LuckPerms'
API, one event going through the listeners of many plugins), so per-plugin locks would have to be taken in an order
nobody knows beforehand, and two plugins could deadlock each other. Plugins also change Bukkit's own state that isn't
thread-safe (scoreboards, permissions, metadata, boss bars), which one lock protects for free. A plugin that wants
to run in parallel can be marked island-safe, or single listeners can be trusted (below).

## Slow plugin code

A listener that runs longer than 100 ms while islands tick (a database or web request on the server thread) is
logged once every 5 minutes per plugin, with the event, and counted in `/difflux` (`slowPluginCalls=`). Every pause
and every other plugin call waits for it meanwhile, like Paper's whole tick would. Move such work to an async task.
`-Ddifflux.slowPluginCallMillis` changes the limit. `-Ddifflux.pluginLock=false` goes back to pausing the world
for every listener of a plugin that isn't island-safe (0.2.8 and older did that by default).

## Tested plugins

All of these loaded on Difflux, Diffract and Paper with 100 bot players, and logged the same errors and warnings as
on Paper (Essentials warns about the server version, CoreProtect turns itself off on 26.3 on Paper too, DiscordSRV
wants a bot token). "Frequent events" means it listens to events that fire very often; its listeners then run one
at a time and pause the world when they reach past their island (slower, still correct).

| Plugin | Works | Notes |
|---|---|---|
| LuckPerms 5.5 | yes | |
| EssentialsX 2.22 | yes | |
| WorldEdit 7.4 | yes | big edits run on the main thread, as on Paper |
| WorldGuard 7.0 | yes | frequent events (block physics, fluid flow, hopper moves, spawns) |
| CoreProtect 24.1 | (disables itself on 26.3, also on Paper) | |
| PlaceholderAPI 2.12 | yes | |
| ViaVersion / ViaBackwards / ViaRewind | yes | |
| Multiverse-Core 5.8 / Inventories 5.3 | yes | frequent events (entity spawns, regain health) |
| GriefPrevention 16.18 | yes | some frequent events |
| TAB 6.2 / DecentHolograms / FancyHolograms / FancyNpcs | yes | |
| Chunky / ChunkyBorder | yes | |
| DiscordSRV / Geyser / SkinsRestorer / Simple Voice Chat | yes | |
| Skript 2.17 | yes | scripts can listen to frequent events |
| BlueMap 5.29 | yes | |
| Vault, ProtocolLib | not tested yet | |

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
```

Only do this after reading the plugin's listener (or asking its author): a trusted listener that changes the world past
its island, or shared plugin state without locks, breaks the same way an island-safe plugin would.

## What runs where

- **Main thread, alone:** player packets (movement, clicks, chat, block break/place), commands, scheduler tasks,
  chunk loading, entity tracking, weather/time, raids' wave logic, joins/quits.
- **Island threads, in parallel:** scheduled block/fluid ticks (redstone, water/lava), random ticks (crops,
  growth), natural spawning, block events (pistons, note blocks), entities, block entities (hoppers, furnaces).
  Plugin code reached from here runs under the shared lock (or in parallel if the plugin is island-safe).
- Inside one very busy island, Difflux additionally splits chunk ticks and entity ticks into a checkerboard of
  sub-areas. The same rules apply there, with the sub-area as the limit.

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
