package ifybi.rules;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The tuning values from {@code config/ifybi.toml}, read with no dependencies
 * and no Minecraft on the classpath (ADR-0005, ADR-0007).
 *
 * <p>This is a deliberate subset of TOML, not a TOML implementation: table
 * headers, {@code key = value}, {@code #} comments, strings, booleans, numbers,
 * and single-line arrays. That is everything the config file uses. If the config
 * ever needs more than that, replace this class with a real parser rather than
 * growing it.
 *
 * <p>Keys are flattened to the dotted form the mechanics docs name, so
 * {@code [agent] arrivalDays} reads back as {@code agent.arrivalDays}. This is
 * the only Config in the project: the rules, the tests, the simulator and the
 * mod all read the one shipped file through it (docs/07-testing.md, "Test data
 * lives with the docs").
 */
public final class Config {

	/** Classpath copy of {@code config/ifybi.toml}, put there by the build. */
	public static final String DEFAULTS_RESOURCE = "/ifybi.toml";

	/** System property a test or the simulator may point at the file on disk. */
	public static final String PATH_PROPERTY = "ifybi.config";

	private static Config defaults;

	private final Map<String, Object> values;

	private Config(Map<String, Object> values) {
		this.values = Collections.unmodifiableMap(values);
	}

	/**
	 * The shipped tuning values: {@code -Difybi.config=<path>} when set, else the
	 * classpath copy the build makes of {@code config/ifybi.toml}.
	 */
	public static Config defaults() {
		Config cached = defaults;

		if (cached != null) {
			return cached;
		}

		String path = System.getProperty(PATH_PROPERTY);

		if (path != null && !path.isBlank()) {
			defaults = load(Path.of(path));
			return defaults;
		}

		try (InputStream in = Config.class.getResourceAsStream(DEFAULTS_RESOURCE)) {
			if (in == null) {
				throw new IllegalStateException("missing " + DEFAULTS_RESOURCE + " on the classpath");
			}

			defaults = parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
			return defaults;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public static Config load(Path file) {
		try {
			return parse(Files.readString(file, StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot read config " + file, e);
		}
	}

	public static Config parse(String text) {
		Map<String, Object> out = new LinkedHashMap<>();
		String section = "";
		int lineNumber = 0;

		for (String raw : text.split("\r?\n", -1)) {
			lineNumber++;
			String line = stripComment(raw).trim();

			if (line.isEmpty()) {
				continue;
			}

			if (line.startsWith("[")) {
				if (!line.endsWith("]")) {
					throw new IllegalArgumentException("Unterminated table header on line " + lineNumber + ": " + raw);
				}

				section = line.substring(1, line.length() - 1).trim();
				continue;
			}

			int eq = line.indexOf('=');

			if (eq < 0) {
				throw new IllegalArgumentException("Not a key = value on line " + lineNumber + ": " + raw);
			}

			String key = line.substring(0, eq).trim();
			String value = line.substring(eq + 1).trim();

			if (key.isEmpty()) {
				throw new IllegalArgumentException("Empty key on line " + lineNumber + ": " + raw);
			}

			String dotted = section.isEmpty() ? key : section + "." + key;

			if (out.put(dotted, parseValue(value, lineNumber)) != null) {
				throw new IllegalArgumentException("Duplicate key " + dotted + " on line " + lineNumber);
			}
		}

		return new Config(out);
	}

	/** A config built straight from a map of parsed values; for tests. */
	public static Config of(Map<String, Object> values) {
		return new Config(new LinkedHashMap<>(values));
	}

	/** This config with {@code overrides} layered on top. Neither side is modified. */
	public Config with(Map<String, ?> overrides) {
		Map<String, Object> m = new LinkedHashMap<>(values);
		overrides.forEach((k, v) -> m.put(k, coerce(v)));
		return new Config(m);
	}

	/** This config with one key overridden. */
	public Config with(String key, Object value) {
		Map<String, Object> m = new LinkedHashMap<>(values);
		m.put(key, coerce(value));
		return new Config(m);
	}

	private static Object coerce(Object v) {
		if (v instanceof String s) {
			try {
				return parseValue(s.trim(), 0);
			} catch (RuntimeException e) {
				return s;
			}
		}

		return v;
	}

	/** Every key present, in file order, in the dotted form the mechanics docs use. */
	public List<String> keys() {
		return List.copyOf(values.keySet());
	}

	/** Every key and its parsed value, in file order. For round-trip tests. */
	public Map<String, Object> asMap() {
		return values;
	}

	public boolean has(String key) {
		return values.containsKey(key);
	}

	// ---- the accessors the rules use -----------------------------------

	public String str(String key) {
		return get(key, String.class);
	}

	public String str(String key, String fallback) {
		return has(key) ? str(key) : fallback;
	}

	public boolean bool(String key) {
		return get(key, Boolean.class);
	}

	public boolean bool(String key, boolean fallback) {
		return has(key) ? bool(key) : fallback;
	}

	public int i(String key) {
		double d = d(key);

		if (d != Math.rint(d)) {
			throw new IllegalArgumentException("Config key " + key + " is not a whole number: " + d);
		}

		return (int) d;
	}

	public int i(String key, int fallback) {
		return has(key) ? i(key) : fallback;
	}

	public long l(String key) {
		return (long) d(key);
	}

	public double d(String key) {
		return get(key, Number.class).doubleValue();
	}

	public double d(String key, double fallback) {
		return has(key) ? d(key) : fallback;
	}

	/** An array value, as strings. Numbers and booleans come back in their literal form. */
	public List<String> list(String key) {
		Object v = raw(key);

		if (v instanceof String s) {
			List<String> out = new ArrayList<>();

			for (String part : s.split(",")) {
				String t = part.trim();

				if (!t.isEmpty()) {
					out.add(t);
				}
			}

			return List.copyOf(out);
		}

		if (!(v instanceof List<?> items)) {
			throw new IllegalArgumentException("Config key " + key + " is not an array but " + v.getClass().getSimpleName());
		}

		List<String> out = new ArrayList<>(items.size());

		for (Object o : items) {
			out.add(String.valueOf(o));
		}

		return Collections.unmodifiableList(out);
	}

	public Optional<Double> optionalD(String key) {
		return has(key) ? Optional.of(d(key)) : Optional.empty();
	}

	public Optional<Integer> optionalI(String key) {
		return has(key) ? Optional.of(i(key)) : Optional.empty();
	}

	// ---- the names the skeleton shipped, kept so nothing has to move ----

	public String getString(String key) {
		return str(key);
	}

	public boolean getBoolean(String key) {
		return bool(key);
	}

	public int getInt(String key) {
		return i(key);
	}

	public double getDouble(String key) {
		return d(key);
	}

	public List<String> getList(String key) {
		return list(key);
	}

	private Object raw(String key) {
		Object v = values.get(key);

		if (v == null) {
			throw new MissingKeyException(key);
		}

		return v;
	}

	private <T> T get(String key, Class<T> type) {
		Object v = raw(key);

		if (!type.isInstance(v)) {
			throw new IllegalArgumentException(
					"Config key " + key + " is " + v.getClass().getSimpleName() + ", not " + type.getSimpleName());
		}

		return type.cast(v);
	}

	private static String stripComment(String line) {
		boolean inString = false;

		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);

			if (c == '"') {
				inString = !inString;
			} else if (c == '#' && !inString) {
				return line.substring(0, i);
			}
		}

		return line;
	}

	private static Object parseValue(String value, int lineNumber) {
		if (value.isEmpty()) {
			throw new IllegalArgumentException("Empty value on line " + lineNumber);
		}

		if (value.startsWith("[")) {
			if (!value.endsWith("]")) {
				throw new IllegalArgumentException("Multi-line arrays are not supported, line " + lineNumber);
			}

			String body = value.substring(1, value.length() - 1).trim();

			if (body.isEmpty()) {
				return List.of();
			}

			List<Object> items = new ArrayList<>();

			for (String item : splitTopLevel(body)) {
				items.add(parseValue(item.trim(), lineNumber));
			}

			return Collections.unmodifiableList(items);
		}

		if (value.startsWith("\"")) {
			if (value.length() < 2 || !value.endsWith("\"")) {
				throw new IllegalArgumentException("Unterminated string on line " + lineNumber + ": " + value);
			}

			return unescape(value.substring(1, value.length() - 1));
		}

		if (value.equals("true")) {
			return Boolean.TRUE;
		}

		if (value.equals("false")) {
			return Boolean.FALSE;
		}

		String number = value.replace("_", "");

		try {
			if (number.contains(".") || number.contains("e") || number.contains("E")) {
				return Double.valueOf(number);
			}

			return Long.valueOf(number);
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Unsupported value on line " + lineNumber + ": " + value, e);
		}
	}

	private static List<String> splitTopLevel(String body) {
		List<String> out = new ArrayList<>();
		boolean inString = false;
		int start = 0;

		for (int i = 0; i < body.length(); i++) {
			char c = body.charAt(i);

			if (c == '"') {
				inString = !inString;
			} else if (c == ',' && !inString) {
				out.add(body.substring(start, i));
				start = i + 1;
			}
		}

		String tail = body.substring(start).trim();

		if (!tail.isEmpty()) {
			out.add(tail);
		}

		return out;
	}

	private static String unescape(String s) {
		if (s.indexOf('\\') < 0) {
			return s;
		}

		StringBuilder sb = new StringBuilder(s.length());

		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);

			if (c != '\\' || i + 1 >= s.length()) {
				sb.append(c);
				continue;
			}

			char next = s.charAt(++i);

			switch (next) {
				case 'n' -> sb.append('\n');
				case 't' -> sb.append('\t');
				case 'r' -> sb.append('\r');
				case '"' -> sb.append('"');
				case '\\' -> sb.append('\\');
				default -> throw new IllegalArgumentException("Unsupported escape \\" + next);
			}
		}

		return sb.toString();
	}

	/** Thrown when a rule asks for a tuning value the config does not carry. */
	public static final class MissingKeyException extends RuntimeException {
		public MissingKeyException(String key) {
			super("no tuning value for '" + key + "'; add it to config/ifybi.toml");
		}
	}
}
