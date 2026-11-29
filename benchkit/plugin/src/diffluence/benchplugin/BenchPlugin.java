package diffluence.benchplugin;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.IOException;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Portable busy-server benchmark plugin (Paper API only; runs unchanged on stock Paper and forks).
 *
 * <p>System properties: bench.out, bench.build, bench.expect, bench.warmup, bench.measure,
 * bench.jfr, bench.timeAtWarmup, bench.exit, bench.label.
 */
public final class BenchPlugin extends JavaPlugin implements Listener {
    enum Phase { WAIT_PLAYERS, WARMUP, MEASURE, DONE }

    Phase phase = Phase.WAIT_PLAYERS;
    int phaseTicks;
    int expect, warmup, measure;
    long[] tStart, tDur, tBody;
    int n;
    long curStart;
    Path out;
    boolean jfr, exit;
    String label;
    long timeAtWarmup;
    Fixture fixture;
    Object recording; // jdk.jfr.Recording (kept as Object so the class loads without jfr)
    long mainCpu0, procCpu0, wall0, gcCount0, gcTime0;
    long mainThreadId;
    final List<String> samples = new ArrayList<>();
    int waitTicks;

    @Override
    public void onEnable() {
        expect = Integer.getInteger("bench.expect", 0);
        warmup = Integer.getInteger("bench.warmup", 2400);
        measure = Integer.getInteger("bench.measure", 6000);
        jfr = Boolean.getBoolean("bench.jfr");
        exit = Boolean.parseBoolean(System.getProperty("bench.exit", "true"));
        label = System.getProperty("bench.label", "run");
        timeAtWarmup = Long.getLong("bench.timeAtWarmup", 13000L);
        String o = System.getProperty("bench.out");
        out = o == null ? null : Path.of(o);
        tStart = new long[measure + 16];
        tDur = new long[measure + 16];
        tBody = new long[measure + 16];
        Bukkit.getPluginManager().registerEvents(this, this);
        World w = Bukkit.getWorlds().get(0);
        fixture = new Fixture(this, w);
        Bukkit.getScheduler().runTask(this, () -> {
            mainThreadId = Thread.currentThread().threadId();
            setupWorld(w);
            if (Boolean.getBoolean("bench.build")) {
                long t0 = System.nanoTime();
                fixture.buildAll();
                getLogger().info(String.format("bench: fixtures built in %.1fs", (System.nanoTime() - t0) / 1e9));
                w.save();
            } else {
                fixture.loadLayout();
            }
            getLogger().info("bench: ready label=" + label + " expect=" + expect + " warmup=" + warmup + " measure=" + measure);
        });
    }

    void setupWorld(World w) {
        w.setDifficulty(Difficulty.NORMAL);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setStorm(false);
        w.setThundering(false);
        w.setGameRule(GameRule.SPAWN_RADIUS, 0);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> place(p), 2L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> place(p), 2L);
    }

    void place(Player p) {
        if (!p.isOnline()) return;
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, PotionEffect.INFINITE_DURATION, 4, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SATURATION, PotionEffect.INFINITE_DURATION, 0, false, false));
        Location l = fixture.placeFor(p.getName());
        if (l != null) p.teleport(l);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTickStart(ServerTickStartEvent e) {
        curStart = System.nanoTime();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTickEnd(ServerTickEndEvent e) {
        long end = System.nanoTime();
        phaseTicks++;
        switch (phase) {
            case WAIT_PLAYERS -> {
                int online = Bukkit.getOnlinePlayers().size();
                if (out != null && online >= expect && (expect > 0 || phaseTicks > 200)) {
                    getLogger().info("bench: " + online + " players online -> warmup " + warmup + " ticks");
                    for (World w : Bukkit.getWorlds()) {
                        if (w.getEnvironment() == World.Environment.NORMAL) w.setTime(timeAtWarmup);
                    }
                    phase = Phase.WARMUP; phaseTicks = 0;
                } else if (phaseTicks % 200 == 0) {
                    getLogger().info("bench: waiting players " + online + "/" + expect);
                }
            }
            case WARMUP -> {
                if (phaseTicks >= warmup) startMeasure();
            }
            case MEASURE -> {
                if (n < tDur.length) {
                    // Paper's official MSPT: from currentTickStart (before packet/task processing) to tick end
                    long full = Math.round(e.getTickDuration() * 1_000_000.0);
                    tStart[n] = end - full;
                    tDur[n] = full;
                    tBody[n] = end - curStart; // tickServer body only (excludes runAllTasksAtTickStart)
                    n++;
                }
                if (phaseTicks % 600 == 0) samples.add(snapshot("t" + phaseTicks));
                if (n >= measure) finish();
            }
            case DONE -> { }
        }
    }

    void startMeasure() {
        phase = Phase.MEASURE; phaseTicks = 0; n = 0;
        samples.add(snapshot("start"));
        ThreadMXBean tm = ManagementFactory.getThreadMXBean();
        mainCpu0 = tm.getThreadCpuTime(mainThreadId);
        procCpu0 = procCpu();
        wall0 = System.nanoTime();
        gcCount0 = gcCount(); gcTime0 = gcTime();
        if (jfr) recording = Jfr.start();
        getLogger().info("bench: MEASURE start (" + measure + " ticks)");
    }

    void finish() {
        phase = Phase.DONE;
        long wall = System.nanoTime() - wall0;
        ThreadMXBean tm = ManagementFactory.getThreadMXBean();
        long mainCpu = tm.getThreadCpuTime(mainThreadId) - mainCpu0;
        long procCpu = procCpu() - procCpu0;
        long gcC = gcCount() - gcCount0, gcT = gcTime() - gcTime0;
        samples.add(snapshot("end"));
        try {
            Files.createDirectories(out);
            if (recording != null) Jfr.stop(recording, out.resolve("profile.jfr"));
            StringBuilder csv = new StringBuilder("i,start_ms,dur_us,body_us\n");
            for (int i = 0; i < n; i++) {
                csv.append(i).append(',').append(String.format(Locale.ROOT, "%.3f", (tStart[i] - tStart[0]) / 1e6))
                        .append(',').append(tDur[i] / 1000).append(',').append(tBody[i] / 1000).append('\n');
            }
            Files.writeString(out.resolve("ticks.csv"), csv);
            long[] d = Arrays.copyOf(tDur, n);
            Arrays.sort(d);
            double sum = 0;
            int over50 = 0;
            for (long v : d) { sum += v; if (v > 50_000_000L) over50++; }
            long[] bd = Arrays.copyOf(tBody, n);
            Arrays.sort(bd);
            long[] iv = new long[Math.max(0, n - 1)];
            for (int i = 1; i < n; i++) iv[i - 1] = tStart[i] - tStart[i - 1];
            Arrays.sort(iv);
            String json = "{\n"
                    + "  \"label\": \"" + label + "\",\n"
                    + "  \"server\": \"" + Bukkit.getName() + " " + Bukkit.getVersion().replace("\"", "'") + "\",\n"
                    + "  \"ticks\": " + n + ",\n"
                    + f("meanMs", sum / n / 1e6) + f("p50Ms", pct(d, 50)) + f("p90Ms", pct(d, 90))
                    + f("p95Ms", pct(d, 95)) + f("p99Ms", pct(d, 99)) + f("p999Ms", pct(d, 99.9))
                    + f("maxMs", d[n - 1] / 1e6)
                    + f("bodyP50Ms", pct(bd, 50)) + f("bodyP99Ms", pct(bd, 99))
                    + "  \"over50ms\": " + over50 + ",\n"
                    + f("intervalP99Ms", pct(iv, 99)) + f("intervalMaxMs", iv.length > 0 ? iv[iv.length - 1] / 1e6 : 0)
                    + f("wallS", wall / 1e9) + f("tps", (n - 1) / ((tStart[n - 1] - tStart[0]) / 1e9))
                    + f("mainThreadCpuUtil", mainCpu / (double) wall) + f("processCpuCores", procCpu / (double) wall)
                    + "  \"gcCount\": " + gcC + ",\n" + f("gcTimeMs", gcT)
                    + "  \"players\": " + Bukkit.getOnlinePlayers().size() + ",\n"
                    + "  \"samples\": [\n    " + String.join(",\n    ", samples) + "\n  ]\n}\n";
            Files.writeString(out.resolve("summary.json"), json);
            getLogger().info(String.format(Locale.ROOT, "bench: DONE n=%d mean=%.2f p50=%.2f p99=%.2f p99.9=%.2f max=%.2f main=%.2f cores=%.2f gc=%d/%dms",
                    n, sum / n / 1e6, pct(d, 50), pct(d, 99), pct(d, 99.9), d[n - 1] / 1e6, mainCpu / (double) wall, procCpu / (double) wall, gcC, gcT));
        } catch (Exception ex) {
            getLogger().severe("bench: write failed " + ex);
        }
        if (exit) Bukkit.getScheduler().runTaskLater(this, Bukkit::shutdown, 20L);
    }

    static String f(String k, double v) {
        return "  \"" + k + "\": " + String.format(Locale.ROOT, "%.4f", v) + ",\n";
    }

    static double pct(long[] sorted, double p) {
        if (sorted.length == 0) return 0;
        int idx = (int) Math.ceil(p / 100.0 * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, idx))] / 1e6;
    }

    String snapshot(String tag) {
        Map<String, Integer> byType = new TreeMap<>();
        int ents = 0, chunks = 0, tiles = 0;
        for (World w : Bukkit.getWorlds()) {
            chunks += w.getLoadedChunks().length;
            for (Entity en : w.getEntities()) {
                ents++;
                byType.merge(en.getType().name().toLowerCase(Locale.ROOT), 1, Integer::sum);
            }
            for (org.bukkit.Chunk c : w.getLoadedChunks()) tiles += c.getTileEntities(false).length;
        }
        String probe = System.getProperty("bench.probe");
        if (probe != null) {
            int shown = 0;
            for (World w : Bukkit.getWorlds()) for (Entity en : w.getEntities()) {
                if (en.getType().name().equalsIgnoreCase(probe) && shown++ < 8) {
                    getLogger().info("bench: probe " + probe + " @ " + en.getLocation().toVector() + " " + en);
                }
            }
        }
        List<Map.Entry<String, Integer>> top = new ArrayList<>(byType.entrySet());
        top.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(12, top.size()); i++) {
            if (i > 0) sb.append(", ");
            sb.append('"').append(top.get(i).getKey()).append("\": ").append(top.get(i).getValue());
        }
        return "{\"tag\": \"" + tag + "\", \"entities\": " + ents + ", \"chunks\": " + chunks + ", \"blockEntities\": " + tiles
                + ", \"players\": " + Bukkit.getOnlinePlayers().size() + ", \"byType\": {" + sb + "}}";
    }

    static long procCpu() {
        java.lang.management.OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();
        if (os instanceof com.sun.management.OperatingSystemMXBean sun) return sun.getProcessCpuTime();
        return 0;
    }

    static long gcCount() {
        long c = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) c += Math.max(0, b.getCollectionCount());
        return c;
    }

    static long gcTime() {
        long c = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) c += Math.max(0, b.getCollectionTime());
        return c;
    }

    /** JFR glue, isolated so the plugin still loads if jdk.jfr is unavailable. */
    static final class Jfr {
        static Object start() {
            try {
                jdk.jfr.Configuration cfg = jdk.jfr.Configuration.getConfiguration("profile");
                jdk.jfr.Recording r = new jdk.jfr.Recording(cfg);
                r.enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(2));
                r.disable("jdk.ObjectAllocationSample");
                r.disable("jdk.ObjectAllocationInNewTLAB");
                r.disable("jdk.ObjectAllocationOutsideTLAB");
                r.start();
                return r;
            } catch (Exception e) {
                return null;
            }
        }

        static void stop(Object o, Path p) throws IOException {
            jdk.jfr.Recording r = (jdk.jfr.Recording) o;
            r.stop();
            r.dump(p);
            r.close();
        }
    }
}
