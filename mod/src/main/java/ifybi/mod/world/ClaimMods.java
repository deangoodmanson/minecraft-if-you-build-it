package ifybi.mod.world;

import ifybi.mod.state.ModConfig;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * ADR-0006, points 3 and 4: the built-in land lock steps aside when a known
 * claim mod is installed, and the mod respects other mods' claims whenever it
 * acts on the world.
 *
 * <p>Point 3 is real: the list of known mods is configuration, the check runs
 * at startup, and the log says what it decided. Point 4 is a <b>stub</b>: the
 * Common Protection API is a soft dependency that is not on the classpath yet,
 * so {@link #claimedByAnotherMod} answers no and logs once, which is what
 * ADR-0006 says an absent soft dependency should do — "when absent, checks
 * pass". Wiring the real API is M1b work; see docs/m1/world-notes.md.
 */
public final class ClaimMods {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	/** Fabric claim mods that own land protection where they are installed. */
	private static final List<String> KNOWN = List.of(
			"openpartiesandclaims", "flan", "ftbchunks", "cadmus", "argonauts");

	private static Boolean present;
	private static boolean loggedStub;

	private ClaimMods() {
	}

	/**
	 * True when the server already runs a claim mod, in which case
	 * {@code protection.land} disables itself so two claim systems do not
	 * contradict each other.
	 */
	public static boolean anyPresent() {
		Boolean cached = present;
		if (cached != null) {
			return cached;
		}
		List<String> configured = ModConfig.get().has("protection.knownClaimMods")
				? ModConfig.get().list("protection.knownClaimMods") : KNOWN;
		String found = null;
		for (String id : configured) {
			if (FabricLoader.getInstance().isModLoaded(id)) {
				found = id;
				break;
			}
		}
		if (found != null) {
			LOG.info("{} is installed, so If You Build It's built-in land protection is off; "
					+ "mod-owned objects stay protected (ADR-0006)", found);
		}
		present = found != null;
		return present;
	}

	/**
	 * Whether another mod claims this block. A stub: it answers no and says so
	 * once, per ADR-0006's "Common Protection API is a soft dependency. When
	 * absent, checks pass."
	 */
	public static boolean claimedByAnotherMod(ServerLevel level, BlockPos pos) {
		if (!loggedStub) {
			loggedStub = true;
			LOG.info("no Common Protection API on the classpath; other mods' claims are not "
					+ "checked (ADR-0006, soft dependency absent)");
		}
		return false;
	}
}
