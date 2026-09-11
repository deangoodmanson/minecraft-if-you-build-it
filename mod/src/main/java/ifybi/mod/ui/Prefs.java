package ifybi.mod.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The two player toggles [11 Interface] gives: {@code /town hud off} for the
 * scoreboard sidebar ("Live status") and {@code /town titles off} for the
 * Claim-entry title ("Entering a Claim").
 *
 * <p>They are a client preference, not town state, so they live beside the
 * config rather than in the world's saved data — which also means the UI half
 * of M1a owns them end to end and does not wait on the world half. Writes are
 * rare: a player toggles a HUD once, not once a tick.
 */
public final class Prefs {

	private static final Logger LOGGER = LoggerFactory.getLogger("ifybi/prefs");

	private static final String HUD = ".hud";
	private static final String TITLES = ".titles";

	private static final Properties VALUES = new Properties();
	private static boolean loaded;

	private Prefs() {
	}

	/** The sidebar is on by default for members inside their Claim (11). */
	public static synchronized boolean hud(UUID player) {
		return flag(player, HUD);
	}

	/** The Claim-entry title is on by default, unless the server turned it off. */
	public static synchronized boolean titles(UUID player) {
		return flag(player, TITLES);
	}

	public static synchronized void setHud(UUID player, boolean on) {
		set(player, HUD, on);
	}

	public static synchronized void setTitles(UUID player, boolean on) {
		set(player, TITLES, on);
	}

	private static boolean flag(UUID player, String suffix) {
		load();
		return !"false".equals(VALUES.getProperty(player + suffix));
	}

	private static void set(UUID player, String suffix, boolean on) {
		load();

		if (on) {
			VALUES.remove(player + suffix);
		} else {
			VALUES.setProperty(player + suffix, "false");
		}

		save();
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("ifybi-ui.properties");
	}

	private static void load() {
		if (loaded) {
			return;
		}

		loaded = true;
		Path path = file();

		if (!Files.exists(path)) {
			return;
		}

		try (InputStream in = Files.newInputStream(path)) {
			VALUES.load(in);
		} catch (IOException e) {
			LOGGER.warn("cannot read {}: {}", path, e.toString());
		}
	}

	private static void save() {
		Path path = file();

		try {
			Files.createDirectories(path.getParent());

			try (OutputStream out = Files.newOutputStream(path)) {
				VALUES.store(out, "If You Build It: per-player HUD and title toggles (11 Interface)");
			}
		} catch (IOException e) {
			LOGGER.warn("cannot write {}: {}", path, e.toString());
		}
	}
}
