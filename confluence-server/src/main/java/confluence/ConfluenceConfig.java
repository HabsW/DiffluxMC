package confluence;

/**
 * Confluence feature switches. Every feature is exact (observably identical to Paper) unless its
 * documentation says otherwise; exact features default ON, anything else defaults OFF.
 *
 * <p>Values come from JVM system properties ({@code -Dconfluence.<name>=true|false}) and are read once.
 * {@code -Dconfluence.disable=true} turns every feature off (stock Paper behaviour and code paths).
 */
public final class ConfluenceConfig {
    private ConfluenceConfig() {
    }

    public static final boolean DISABLE_ALL = Boolean.getBoolean("confluence.disable");

    /** Verification modes compare every optimized answer with the vanilla computation (slow; testing only). */
    public static final boolean VERIFY = !DISABLE_ALL && Boolean.getBoolean("confluence.verify");

    public static boolean flag(final String name, final boolean def) {
        if (DISABLE_ALL) {
            return false;
        }
        final String v = System.getProperty("confluence." + name);
        return v == null ? def : Boolean.parseBoolean(v);
    }
}
