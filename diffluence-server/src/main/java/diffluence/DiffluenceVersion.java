package diffluence;

/** Release identity. DIFFLUX must match gradle.properties diffluxVersion (build.sh checks it). */
public final class DiffluenceVersion {
    private DiffluenceVersion() {
    }

    public static final String DIFFLUX = "0.2.10";
    public static final String VERSION = "1.0.0";
    public static final String PAPER_BASE = "Paper 26.3 build 273 (f9a98983)";

    public static String describe() {
        return "Difflux " + DIFFLUX + " (Diffluence " + VERSION + ", " + PAPER_BASE + ")";
    }
}
