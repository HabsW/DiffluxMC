package confluence;

/** Release identity (updated at release time together with gradle.properties confluenceVersion). */
public final class ConfluenceVersion {
    private ConfluenceVersion() {
    }

    public static final String VERSION = "1.0.0";
    public static final String PAPER_BASE = "Paper 26.3 build 263 (894b2e1e)";

    public static String describe() {
        return "Confluence " + VERSION + " - exact multicore Paper fork based on " + PAPER_BASE;
    }
}
