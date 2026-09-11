package ifybi.mod.ui;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Every player-facing string, from a language file (PRD N6), resolved
 * <em>on the server</em>.
 *
 * <p>Why not {@code Component.translatable}: If You Build It is a server-side
 * mod (ADR-0002). A vanilla Java client has never seen the mod's
 * {@code en_us.json}, and Geyser translates a component into legacy text for
 * Bedrock with its own locale table, so an unknown key would reach both
 * audiences as {@code ifybi.screen.town.title}. The server therefore looks the
 * key up itself and sends a literal component. The file is still the single
 * place every string lives, which is what N6 asks for, and a server owner can
 * override it by dropping their own {@code en_us.json} beside the config.
 *
 * <p>Keys use {@code %s} placeholders in order, formatted with
 * {@link String#format} under {@link Locale#ROOT} so numbers do not change shape
 * with the host's locale.
 */
public final class Lang {

	/** The shipped file, inside the mod jar. */
	public static final String RESOURCE = "/assets/ifybi/lang/en_us.json";

	private static final Logger LOGGER = LoggerFactory.getLogger("ifybi/lang");

	private static volatile Map<String, String> strings = load();

	/** Keys already reported missing, so a typo logs once and not once a tick. */
	private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

	private Lang() {
	}

	/** Re-reads the language file; {@code /ifybi reload} calls this. */
	public static void reload() {
		strings = load();
		REPORTED.clear();
	}

	/** How many strings are loaded; {@code /ifybi reload} reports it. */
	public static int size() {
		return strings.size();
	}

	public static boolean has(String key) {
		return strings.containsKey(key);
	}

	/** The formatted string for a key, or the key itself when it is missing. */
	public static String raw(String key, Object... args) {
		String pattern = strings.get(key);

		if (pattern == null) {
			if (REPORTED.add(key)) {
				LOGGER.warn("no string for '{}' in {}", key, RESOURCE);
			}

			return key;
		}

		if (args.length == 0) {
			return pattern;
		}

		try {
			return String.format(Locale.ROOT, pattern, args);
		} catch (RuntimeException e) {
			LOGGER.warn("cannot format '{}' ({}): {}", key, pattern, e.toString());
			return pattern;
		}
	}

	/** The formatted string as a literal component, which is what a screen sends. */
	public static MutableComponent text(String key, Object... args) {
		return Component.literal(raw(key, args));
	}

	private static Map<String, String> load() {
		Map<String, String> out = new LinkedHashMap<>();

		try (InputStream in = Lang.class.getResourceAsStream(RESOURCE)) {
			if (in == null) {
				LOGGER.error("missing {} on the classpath; screens will show raw keys", RESOURCE);
				return Map.of();
			}

			JsonElement parsed = JsonParser.parseReader(
					new InputStreamReader(in, StandardCharsets.UTF_8));

			if (!parsed.isJsonObject()) {
				LOGGER.error("{} is not a JSON object", RESOURCE);
				return Map.of();
			}

			JsonObject object = parsed.getAsJsonObject();

			for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
				out.put(entry.getKey(), entry.getValue().getAsString());
			}
		} catch (IOException | RuntimeException e) {
			LOGGER.error("cannot read {}: {}", RESOURCE, e.toString());
			return Map.of();
		}

		return Map.copyOf(out);
	}
}
