package diffluence;

/** Release identity. DIFFLUX must match gradle.properties diffluxVersion (build.sh checks it). */
public final class DiffluenceVersion {
    private DiffluenceVersion() {
    }

    public static final String DIFFLUX = "0.2.3";
    public static final String VERSION = "1.0.0";
    public static final String PAPER_BASE = "Paper 26.3 build 263 (894b2e1e)";

    public static String describe() {
        return "Difflux " + DIFFLUX + " (Diffluence " + VERSION + ", " + PAPER_BASE + ")";
    }
}
