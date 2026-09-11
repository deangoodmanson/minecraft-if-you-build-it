package ifybi.mod.state;

import ifybi.rules.Config;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The one shipped config, {@code config/ifybi.toml}, read through the rules'
 * {@link Config} so that the mod, the tests and the economy simulator all read
 * the same file in the same way (ADR-0007, docs/07-testing.md).
 *
 * <p>On first run the jar's copy is written into the server's config directory,
 * comments and doc citations intact, so an admin edits a file that explains
 * itself rather than one this class generated.
 *
 * <p>This is the mod's <b>only</b> config loader. {@link Config#defaults()}
 * caches the classpath copy for the life of the JVM, which is right for the
 * rules' tests and wrong for a live server, so the mod keeps its own instance
 * here and every consumer — the screens, the commands, the dawn, the reader —
 * reads it through {@link #get()}. {@code /ifybi reload} calls {@link #reload()}
 * and the next {@code get()} everywhere sees the new values (PRD US-11.1).
 */
public final class ModConfig {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi");

	public static final String FILE = "ifybi.toml";

	private static volatile Config config;

	private ModConfig() {
	}

	/** The tuning values. Loads them on first use. */
	public static Config get() {
		Config cached = config;
		if (cached == null) {
			cached = load(FabricLoader.getInstance().getConfigDir());
			config = cached;
		}
		return cached;
	}

	/** A GameTest replaces the values wholesale. */
	public static void set(Config replacement) {
		config = replacement;
	}

	/** Re-reads the file. Returns the path it read, for {@code /ifybi reload}. */
	public static synchronized Path reload() {
		config = load(FabricLoader.getInstance().getConfigDir());
		return file();
	}

	/** {@code <run dir>/config/ifybi.toml}. */
	public static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	public static Config load(Path configDir) {
		Path file = configDir.resolve(FILE);
		try {
			if (!Files.isRegularFile(file)) {
				Files.createDirectories(configDir);
				Files.writeString(file, shipped(), StandardCharsets.UTF_8);
				LOG.info("wrote the default {} into {}", FILE, configDir);
			}
			return Config.load(file);
		} catch (IOException e) {
			LOG.error("Cannot read {}; falling back to the values built into the jar: {}", file,
					e.toString());
			return Config.defaults();
		} catch (RuntimeException e) {
			LOG.error("{} does not parse; falling back to the values built into the jar: {}", file,
					e.toString());
			return Config.defaults();
		}
	}

	private static String shipped() throws IOException {
		try (InputStream in = Config.class.getResourceAsStream(Config.DEFAULTS_RESOURCE)) {
			if (in == null) {
				throw new IOException("missing " + Config.DEFAULTS_RESOURCE + " on the classpath");
			}
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}
}
