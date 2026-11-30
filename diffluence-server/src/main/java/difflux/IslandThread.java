package difflux;

import ca.spottedleaf.moonrise.common.util.TickThread;
import java.util.IdentityHashMap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;

/**
 * A worker that ticks islands. It is a {@link TickThread}, so Paper's and Moonrise's tick-thread checks accept it
 * (and {@code Bukkit.isPrimaryThread()} is true inside island code, as on the tick thread).
 *
 * <p>Per-thread state replaces level-wide scratch state that vanilla and Paper keep in single fields: the level
 * random, the neighbour-update queue and two hopper flags.
 */
public final class IslandThread extends TickThread {
    /** Island being ticked, or null between islands. */
    volatile Islands.Island island;

    final RandomSource random = new ca.spottedleaf.moonrise.common.util.ThreadUnsafeRandom(
            net.minecraft.world.level.levelgen.RandomSupport.generateUniqueSeed());

    public final ca.spottedleaf.moonrise.common.util.SimpleThreadUnsafeRandom simpleRandom = new ca.spottedleaf.moonrise.common.util.SimpleThreadUnsafeRandom(
            net.minecraft.world.level.levelgen.RandomSupport.generateUniqueSeed());

    /** Spawn dry pass and replay: per-attempt random (null = the thread's normal random). */
    RandomSource randomOverride;
    final ca.spottedleaf.moonrise.common.util.ThreadUnsafeRandom spawnRandom = new ca.spottedleaf.moonrise.common.util.ThreadUnsafeRandom(0L);

    private final IdentityHashMap<Level, CollectingNeighborUpdater> updaters = new IdentityHashMap<>();

    /** Thread-local {@code CraftEventFactory.sourceBlockOverride}. */
    public net.minecraft.core.BlockPos sourceBlockOverride;

    /** Thread-local copies of {@code BlockEntity.ignoreBlockEntityUpdates} and the hopper push-event flag. */
    public boolean ignoreBlockEntityUpdates;
    public boolean skipPushModeEventFire;
    public boolean skipPullModeEventFire;
    public boolean updatingNavigations;
    /** Thread-local inverse of {@code RedStoneWireBlock.shouldSignal}. */
    public boolean wireNoSignal;
    /** Checkerboard sub-area of the item being ticked (see {@link Reach}); subShift -1 = none. */
    long subKey;
    int subShift = -1;

    IslandThread(final Runnable body, final String name) {
        super(body, name);
        this.setDaemon(true);
    }

    public CollectingNeighborUpdater neighborUpdater(final Level level, final int maxChainedNeighborUpdates) {
        CollectingNeighborUpdater u = this.updaters.get(level);
        if (u == null) {
            u = new CollectingNeighborUpdater(level, maxChainedNeighborUpdates);
            this.updaters.put(level, u);
        }
        return u;
    }

    public static IslandThread currentOrNull() {
        return Thread.currentThread() instanceof IslandThread t ? t : null;
    }
}
