package ifybi.rules;

/**
 * Placeholder so the rules module compiles before any rule exists.
 *
 * <p>The real content of {@code ifybi.rules} is the mechanics: grades, ranges,
 * the value formula, arrivals, payroll, tiers. None of it may import a
 * Minecraft world, server, or entity class (ADR-0005).
 */
public final class Version {
	/** The rules module's own version, independent of the Minecraft version the mod targets. */
	public static final String VERSION = "0.1.0";

	private Version() {
	}

	public static String version() {
		return VERSION;
	}
}
