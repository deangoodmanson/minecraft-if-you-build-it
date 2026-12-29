package ifybi.localrating;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The mod's {@code multipart/form-data} body, as {@code RatingClient} writes it:
 * a JSON {@code metadata} part and one gzipped structure per box.
 */
record Submission(JsonObject metadata, Map<String, byte[]> parts) {

	/** The body names its own boundary on its first line. */
	static Submission parse(byte[] body) throws IOException {
		int line = find(body, "\r\n".getBytes(StandardCharsets.US_ASCII), 0);
		if (line < 3 || body[0] != '-' || body[1] != '-') {
			throw new IOException("not a multipart body");
		}
		byte[] mark = ("\r\n" + new String(body, 0, line, StandardCharsets.ISO_8859_1))
				.getBytes(StandardCharsets.ISO_8859_1);
		byte[] blank = "\r\n\r\n".getBytes(StandardCharsets.US_ASCII);
		Map<String, byte[]> parts = new LinkedHashMap<>();
		int at = line;
		while (true) {
			int end = find(body, mark, at);
			if (end < 0) {
				break;
			}
			int head = find(body, blank, at);
			if (head < 0 || head > end) {
				throw new IOException("a part has no headers");
			}
			String headers = new String(body, at, head - at, StandardCharsets.ISO_8859_1);
			int name = headers.indexOf("name=\"");
			int quote = name < 0 ? -1 : headers.indexOf('"', name + 6);
			if (quote < 0) {
				throw new IOException("a part has no name");
			}
			parts.put(headers.substring(name + 6, quote), Arrays.copyOfRange(body, head + 4, end));
			at = end + mark.length;
		}
		if (!parts.containsKey("metadata")) {
			throw new IOException("no metadata part");
		}
		try {
			return new Submission(JsonParser.parseString(new String(parts.get("metadata"),
					StandardCharsets.UTF_8)).getAsJsonObject(), parts);
		} catch (RuntimeException e) {
			throw new IOException("the metadata is not JSON: " + e.getMessage(), e);
		}
	}

	private static int find(byte[] in, byte[] what, int from) {
		outer:
		for (int i = from; i <= in.length - what.length; i++) {
			for (int j = 0; j < what.length; j++) {
				if (in[i + j] != what[j]) {
					continue outer;
				}
			}
			return i;
		}
		return -1;
	}

	private Structure structure(String part) throws IOException {
		byte[] nbt = parts.get(part);
		if (nbt == null) {
			throw new IOException("no part named " + part);
		}
		return Structure.fromNbt(nbt);
	}

	private static int[] xyz(JsonObject o, String x, String y, String z) {
		return new int[] {o.get(x).getAsInt(), o.get(y).getAsInt(), o.get(z).getAsInt()};
	}

	Rater.Town town() throws IOException {
		try {
			List<Rater.Section> sections = new ArrayList<>();
			for (JsonElement e : metadata.getAsJsonArray("sections")) {
				JsonObject s = e.getAsJsonObject();
				int gx = s.get("gx").getAsInt();
				int gz = s.get("gz").getAsInt();
				sections.add(new Rater.Section(gx, gz, structure("section-" + gx + "_" + gz)));
			}
			int[] corner = xyz(metadata.getAsJsonObject("townBox"), "minX", "minY", "minZ");
			int[] hall = xyz(metadata.getAsJsonObject("hall"), "x", "y", "z");
			int[] end = null;
			double best = 0;
			for (JsonElement e : metadata.getAsJsonArray("roads")) {
				JsonArray c = e.getAsJsonArray();
				double d = Math.hypot(c.get(0).getAsInt() - hall[0], c.get(1).getAsInt() - hall[2]);
				if (d > best) {
					best = d;
					end = new int[] {c.get(0).getAsInt() - corner[0], hall[1] - corner[1],
							c.get(1).getAsInt() - corner[2]};
				}
			}
			for (int i = 0; i < 3; i++) {
				hall[i] -= corner[i];
			}
			return new Rater.Town(metadata.get("tier").getAsString(), sections, structure("town"), hall, end);
		} catch (NullPointerException | IllegalStateException | ClassCastException | NumberFormatException e) {
			throw new IOException("bad Review metadata: " + e, e);
		}
	}

	Rater.House house() throws IOException {
		try {
			int[] door = xyz(metadata.getAsJsonObject("entryDoor"), "x", "y", "z");
			int[] corner = xyz(metadata.getAsJsonObject("box"), "minX", "minY", "minZ");
			for (int i = 0; i < 3; i++) {
				door[i] -= corner[i];
			}
			return new Rater.House(structure("house"), door, metadata.get("facing").getAsString());
		} catch (NullPointerException | IllegalStateException | ClassCastException | NumberFormatException e) {
			throw new IOException("bad Appraisal metadata: " + e, e);
		}
	}
}
