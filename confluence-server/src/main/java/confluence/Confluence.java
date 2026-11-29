package confluence;

/** Process-wide Confluence hooks (no work on hot paths). */
public final class Confluence {
    private Confluence() {
    }

    /** Called once when the server stops: prints verification results when {@code -Dconfluence.verify=true}. */
    public static void onShutdown() {
        System.out.println("[Conflux] " + conflux.Islands.statsLine() + (conflux.Islands.STW_SITES.isEmpty() ? "" : " stwSites:" + conflux.Islands.stwSites()));
        if (!ConfluenceConfig.VERIFY) {
            return;
        }
        System.out.println("[Confluence] verify " + PlayerIndex.statsLine());
        System.out.println("[Confluence] verify waypointTable checks="
                + net.minecraft.server.waypoints.ServerWaypointManager.confluenceVerifyChecks
                + " semFail=" + net.minecraft.server.waypoints.ServerWaypointManager.confluenceVerifyFails);
        System.out.println("[Confluence] verify " + SpawnStateVerify.statsLine() + " workers=" + Workers.PARALLELISM);
        System.out.println("[Confluence] verify " + TrackerVerify.statsLine());
        System.out.println("[Confluence] verify " + MicroVerify.statsLine());
    }
}
