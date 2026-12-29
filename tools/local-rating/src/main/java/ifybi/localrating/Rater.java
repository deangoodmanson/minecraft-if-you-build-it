package ifybi.localrating;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import ifybi.localrating.Renderer.Picture;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns a submission into the answer the mod expects. A town is described one
 * picture at a time in plain facts, then judged from the text alone
 * (docs/mechanics/08-reviewer-and-scoring.md). A House is judged from two
 * pictures at once (docs/mechanics/14-agent.md).
 */
final class Rater {

	private static final String[] TOWN = {"palette", "silhouette", "detail", "landscaping", "layout"};
	private static final String[] HOUSE = {"facade", "materials", "roof", "detail", "grounds"};
	private static final String[] FACTS = {"materials", "roofs", "heights", "lighting", "roads", "ground",
			"features"};

	private static final String SCALE = """
			Score each criterion from 0 to 20 and use the whole range:
			0-3 missing or bare; 4-7 crude, plain boxes; 8-11 ordinary; 12-15 clearly well done;
			16-18 excellent; 19-20 exceptional and rare. Most amateur builds score 5 to 12.
			Give 12 or more only when you can name what earned it. Something that is absent scores
			0 to 3. Score each criterion on its own; they should rarely all be close together.""";

	private static final String DESCRIBER = """
			You describe pictures of Minecraft builds for a surveyor. Report only what is there.
			Never praise, criticise, or guess at a purpose. The list of blocks in view is exact: use it
			to name materials, and do not name a material that is not in it. If something is absent,
			say "none". The colours are simplified and there are no textures; do not mention that.""";

	private static final String FORM = """

			Fill in every field in one or two short sentences.
			materials: which are used for walls, roofs, and ground, and whether each wall keeps to one or
			two of them, follows a pattern, or mixes them block by block in no order.
			roofs: flat, stepped, sloped, or none, and how many of each.
			heights: about how many blocks tall the buildings are, and whether they differ.
			lighting: what gives light and where.
			roads: what they are made of, and whether they join up or stop short.
			ground: what covers the open ground, and what is planted there.
			features: windows, trim, overhangs, fences, water, and how the parts are arranged.""";

	private static final String JUDGE = """
			You judge the beauty of Minecraft towns from a surveyor's factual notes.
			You are strict and consistent. Judge only what the notes say.
			""" + SCALE;

	private static final String AGENT = """
			You are an estate agent judging how appealing one Minecraft house looks from outside.
			You see it from the front and from the opposite corner. The list of blocks in view is exact.
			The colours are simplified and there are no textures; do not mark the house down for that.
			You are strict and consistent.
			""" + SCALE;

	private final Ollama ollama;

	Rater(Ollama ollama) {
		this.ollama = ollama;
	}

	/** One Section of the town, by its place in the grid round the Town Hall. */
	record Section(int gx, int gz, Structure blocks) {

		String compass() {
			String ns = gz < 0 ? "north" : gz > 0 ? "south" : "";
			String ew = gx < 0 ? "west" : gx > 0 ? "east" : "";
			String both = ns.isEmpty() || ew.isEmpty() ? ns + ew : ns + "-" + ew;
			return both.isEmpty() ? "centre" : both;
		}

		/** Clockwise from north, the order the judge reads in. */
		double bearing() {
			double a = Math.atan2(gx, -gz);
			return a < 0 ? a + 2 * Math.PI : a;
		}
	}

	/** Positions are relative to the whole-town box. {@code roadEnd} may be null. */
	record Town(String tier, List<Section> sections, Structure whole, int[] hall, int[] roadEnd) {
	}

	record House(Structure blocks, int[] door, String facing) {
	}

	// ---- a town -------------------------------------------------------------

	JsonObject review(Town town) throws IOException, InterruptedException {
		if (town.sections().isEmpty()) {
			throw new IllegalArgumentException("a Review needs at least one Section");
		}
		List<Section> order = new ArrayList<>(town.sections());
		order.sort(Comparator.comparingDouble(Section::bearing).thenComparingInt(
				s -> s.gx() * s.gx() + s.gz() * s.gz()));
		StringBuilder notes = new StringBuilder("A " + town.tier() + " in Minecraft.\n\n");
		Map<String, Section> named = new LinkedHashMap<>();
		for (Section s : order) {
			String id = s.gx() + "," + s.gz();
			named.put(id, s);
			notes.append("Section ").append(id).append(" (").append(s.compass()).append(")\n")
					.append(describe(Renderer.corner(s.blocks(), 1, 1),
							"One 64 by 64 block part of a town, seen from above its south-east corner."))
					.append('\n');
		}
		Picture overhead = Renderer.overhead(town.whole());
		Picture street = street(town);
		notes.append("The whole town from straight above\n").append(describe(overhead,
				"A whole town from straight above, north at the top. Say in features how the buildings and "
						+ "roads are arranged and whether a centre can be told apart."))
				.append("\nThe view down the longest road\n").append(describe(street,
						"The view at eye level from the town hall down the longest road."));

		String prompt = notes + """

				Judge this town.
				palette: do the materials go together? Walls that mix them in no order score 5 or less.
				silhouette: do roofs and heights vary, with shaped roofs rather than flat ones?
				detail: depth and small features on the walls, not flat faces?
				landscaping: planting, paths, water, and lighting outdoors?
				layout: can you tell where the centre is and how the parts connect?
				feedback: one short paragraph to the owner that names the lowest-scoring criterion and
				gives one concrete suggestion.
				notes: for every Section listed above, one line with its id saying what to fix or keep there.""";
		JsonObject answer = ollama.ask(JUDGE, prompt, List.of(), townSchema(named.keySet()),
				600 + 100 * named.size(), a -> {
			scores(a, TOWN);
			text(a, "feedback");
			a.getAsJsonArray("notes").forEach(n -> text(n.getAsJsonObject(), "text"));
		});

		JsonObject renders = new JsonObject();
		renders.addProperty("overhead", Base64.getEncoder().encodeToString(overhead.png()));
		renders.addProperty("street", Base64.getEncoder().encodeToString(street.png()));
		JsonObject out = done(answer, TOWN);
		out.add("feedback", answer.get("feedback"));
		out.add("notes", oneNoteEach(answer.getAsJsonArray("notes"), named));
		out.add("comparisons", new JsonArray());
		out.add("renders", renders);
		return out;
	}

	private static Picture street(Town town) {
		Structure s = town.whole();
		int[] hall = town.hall();
		int[] end = town.roadEnd() == null ? new int[] {s.sizeX / 2, hall[1], s.sizeZ / 2} : town.roadEnd();
		double dx = end[0] - hall[0];
		double dz = end[2] - hall[2];
		double far = Math.max(1, Math.hypot(dx, dz));
		// Two blocks clear of the Town Hall, and above anything standing there.
		int x = (int) Math.round(hall[0] + 2 * dx / far);
		int z = (int) Math.round(hall[2] + 2 * dz / far);
		int y = hall[1] + 1;
		while (y < s.sizeY && !s.at(x, y, z).isAir()) {
			y++;
		}
		return Renderer.street(s, new double[] {x + 0.5, y + 0.6, z + 0.5},
				new double[] {end[0] + 0.5, hall[1] + 1, end[2] + 0.5});
	}

	private String describe(Picture picture, String what) throws IOException, InterruptedException {
		JsonObject answer = ollama.ask(DESCRIBER, what + "\nBlocks in view: " + picture.inventory(25)
				+ FORM, List.of(picture.png()),
				factSchema(), 900, a -> {
					for (String f : FACTS) {
						text(a, f);
					}
				});
		StringBuilder out = new StringBuilder("- blocks in view: " + picture.inventory(12) + "\n");
		for (String f : FACTS) {
			out.append("- ").append(f).append(": ").append(answer.get(f).getAsString()).append('\n');
		}
		return out.toString();
	}

	/** Exactly one note per Section, whatever the model repeated or left out. */
	private static JsonArray oneNoteEach(JsonArray given, Map<String, Section> named) {
		Map<String, String> byId = new LinkedHashMap<>();
		for (JsonElement e : given) {
			JsonObject n = e.getAsJsonObject();
			byId.putIfAbsent(n.get("section").getAsString(), n.get("text").getAsString());
		}
		JsonArray out = new JsonArray();
		for (String id : named.keySet()) {
			if (byId.containsKey(id)) {
				JsonObject n = new JsonObject();
				n.addProperty("section", id);
				n.addProperty("text", byId.get(id));
				out.add(n);
			}
		}
		return out;
	}

	// ---- a House ------------------------------------------------------------

	JsonObject appraise(House house) throws IOException, InterruptedException {
		int[] front = front(house);
		Picture a = Renderer.corner(house.blocks(), front[0], front[1]);
		Picture b = Renderer.corner(house.blocks(), -front[0], -front[1]);
		String prompt = "The first picture is the front, the second is the back.\nBlocks in view from the front: "
				+ a.inventory(20) + "\nFrom the back: " + b.inventory(20) + """

				facade: is the front composed, with windows and a door in proportion?
				materials: do the materials go together, with more than one but not too many?
				roof: is the roof shaped, and is the outline interesting?
				detail: depth, trim, and small features?
				grounds: planting, paths, and lighting round the house?
				advice: one sentence to the owner, naming the best thing and the thing to fix first.""";
		JsonObject answer = ollama.ask(AGENT, prompt, List.of(a.png(), b.png()), houseSchema(), 400, r -> {
			scores(r, HOUSE);
			text(r, "advice");
		});
		JsonObject out = done(answer, HOUSE);
		out.add("advice", answer.get("advice"));
		return out;
	}

	/**
	 * The corner to look from, as east and south signs. A door block's
	 * {@code facing} is the way its builder was looking, so it gives the axis but
	 * not which side is outdoors; the door's place in the box does.
	 */
	static int[] front(House h) {
		double east = h.door()[0] + 0.5 - h.blocks().sizeX / 2.0;
		double south = h.door()[2] + 0.5 - h.blocks().sizeZ / 2.0;
		int e = east < 0 ? -1 : 1;
		int s = south < 0 ? -1 : 1;
		switch (h.facing()) {
			case "north", "south" -> s = Math.abs(south) < 1 ? h.facing().equals("north") ? 1 : -1 : s;
			case "east", "west" -> e = Math.abs(east) < 1 ? h.facing().equals("west") ? 1 : -1 : e;
			default -> {
			}
		}
		return new int[] {e, s};
	}

	// ---- shapes -------------------------------------------------------------

	private static JsonObject done(JsonObject answer, String[] criteria) {
		JsonObject rubric = new JsonObject();
		for (String c : criteria) {
			rubric.addProperty(c, answer.get(c).getAsInt());
		}
		JsonObject out = new JsonObject();
		out.addProperty("status", "done");
		out.add("rubric", rubric);
		return out;
	}

	private static void scores(JsonObject a, String[] criteria) {
		for (String c : criteria) {
			double v = a.get(c).getAsDouble();
			if (v != Math.rint(v) || v < 0 || v > 20) {
				throw new IllegalArgumentException(c + " out of 0..20: " + v);
			}
		}
	}

	private static void text(JsonObject a, String field) {
		if (a.get(field).getAsString().isBlank()) {
			throw new IllegalArgumentException(field + " is empty");
		}
	}

	/** Capped, because a small model can otherwise repeat itself until it is cut off. */
	private static JsonObject words(int most) {
		JsonObject o = type("string");
		o.addProperty("maxLength", most);
		return o;
	}

	private static JsonObject type(String name) {
		JsonObject o = new JsonObject();
		o.addProperty("type", name);
		return o;
	}

	private static JsonObject object(Map<String, JsonObject> fields) {
		JsonObject props = new JsonObject();
		JsonArray required = new JsonArray();
		fields.forEach((k, v) -> {
			props.add(k, v);
			required.add(k);
		});
		JsonObject o = type("object");
		o.add("properties", props);
		o.add("required", required);
		return o;
	}

	private static Map<String, JsonObject> scoreFields(String[] criteria) {
		Map<String, JsonObject> f = new LinkedHashMap<>();
		for (String c : criteria) {
			JsonObject n = type("integer");
			n.addProperty("minimum", 0);
			n.addProperty("maximum", 20);
			f.put(c, n);
		}
		return f;
	}

	private static JsonObject factSchema() {
		Map<String, JsonObject> f = new LinkedHashMap<>();
		for (String name : FACTS) {
			f.put(name, words(300));
		}
		return object(f);
	}

	private static JsonObject houseSchema() {
		Map<String, JsonObject> f = scoreFields(HOUSE);
		f.put("advice", words(300));
		return object(f);
	}

	private static JsonObject townSchema(Iterable<String> sections) {
		JsonArray ids = new JsonArray();
		sections.forEach(ids::add);
		JsonObject id = type("string");
		id.add("enum", ids);
		Map<String, JsonObject> note = new LinkedHashMap<>();
		note.put("section", id);
		note.put("text", words(200));
		JsonObject notes = type("array");
		notes.add("items", object(note));
		notes.addProperty("minItems", ids.size());
		notes.addProperty("maxItems", ids.size());
		Map<String, JsonObject> f = scoreFields(TOWN);
		f.put("feedback", words(600));
		f.put("notes", notes);
		return object(f);
	}
}
