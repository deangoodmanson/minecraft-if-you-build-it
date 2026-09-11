package ifybi.mod.rating;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ifybi.mod.reader.WorldSnapshot;
import ifybi.rules.Config;
import ifybi.rules.domain.Review;
import ifybi.rules.rating.Comparison;
import ifybi.rules.rating.HouseRubric;
import ifybi.rules.rating.Rubric;
import ifybi.rules.rating.SectionRules;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.Pos;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The mod's half of docs/06-rating-service.md's contract: submit and poll,
 * over the JDK's own {@link HttpClient}, on its own thread, never the server
 * thread and never inside the dawn worker's critical path (ADR-0005 extended:
 * a rating job is even further from the world than a rules worker is).
 *
 * <p>Every method here is asynchronous and every callback lands back on the
 * server thread through {@code ifybi.mod.reader.Workers#onNextTick} — the same
 * queue the dawn worker's own results use — so a caller in
 * {@code ifybi.mod.dawn.DawnLoop} never has to think about which thread it is
 * on. Every failure — a bad connection, a timeout, a non-2xx status, a body
 * that will not parse — is logged once here and turned into a callback's
 * failure path; nothing here ever throws into a caller.
 */
public final class RatingClient {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/rating");

	private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "ifybi-rating");
		t.setDaemon(true);
		return t;
	});

	private static final HttpClient HTTP = HttpClient.newBuilder().executor(EXEC).build();

	private RatingClient() {
	}

	// ---- callbacks --------------------------------------------------------

	public interface SubmitCallback {
		void submitted(String jobId);

		void failed(String error);
	}

	public interface ReviewPollCallback {
		void result(ReviewPollResult result);
	}

	public interface AppraisalPollCallback {
		void result(AppraisalPollResult result);
	}

	/** One Structure for the metadata's {@code structures} array. */
	public record StructureEntry(int x, int y, int z, String kind) {
	}

	/** One missing Section a {@code failed} poll named. */
	public record MissingSection(int gx, int gz) {
	}

	/**
	 * The parsed answer to a Review poll. {@code status} is always set;
	 * everything else is only as populated as the wire contract promises for
	 * that status (06, "Contract"). {@code changeHash} is not on the wire and
	 * is not filled in here — the caller supplies it from the job it holds,
	 * since it is "the hash the service judged", i.e. the hash the mod
	 * submitted, not anything the service echoes back.
	 */
	public record ReviewPollResult(String status, Rubric rubric, String feedback,
			List<Review.SectionNote> notes, List<Comparison> comparisons, byte[] overheadPng,
			byte[] streetPng, List<MissingSection> missingSections, String error) {

		public boolean done() {
			return "done".equals(status);
		}

		public boolean failed() {
			return "failed".equals(status);
		}
	}

	/** The parsed answer to an Appraisal poll; see {@link ReviewPollResult}. */
	public record AppraisalPollResult(String status, HouseRubric rubric, String advice,
			String error) {

		public boolean done() {
			return "done".equals(status);
		}

		public boolean failed() {
			return "failed".equals(status);
		}
	}

	// ---- submit -------------------------------------------------------------

	/**
	 * {@code POST /v1/reviews}: the metadata, one gzipped {@code section-gx_gz}
	 * part per Section of {@code plan.grid()}, and the whole-town export.
	 */
	public static void submitReview(Config cfg, UUID serverId, UUID townId, String tier,
			int hallY, WorldSnapshot snapshot, RatingPlan plan, List<StructureEntry> structures,
			SubmitCallback callback) {
		EXEC.execute(() -> {
			try {
				JsonObject metadata = new JsonObject();
				metadata.addProperty("server", serverId.toString());
				metadata.addProperty("town", townId.toString());
				metadata.addProperty("tier", tier);
				metadata.addProperty("changeHash", String.valueOf(plan.changeHash()));
				JsonObject hall = new JsonObject();
				hall.addProperty("x", plan.grid().hall().x());
				hall.addProperty("y", hallY);
				hall.addProperty("z", plan.grid().hall().z());
				metadata.add("hall", hall);
				JsonObject grid = new JsonObject();
				grid.addProperty("size", plan.grid().size());
				grid.addProperty("minY", plan.grid().minY());
				grid.addProperty("maxY", plan.grid().maxY());
				grid.addProperty("originX", plan.grid().hall().x());
				grid.addProperty("originZ", plan.grid().hall().z());
				metadata.add("grid", grid);
				JsonArray sections = new JsonArray();
				for (SectionRules.Section s : plan.grid().sections()) {
					JsonObject e = new JsonObject();
					e.addProperty("gx", s.gx());
					e.addProperty("gz", s.gz());
					e.addProperty("hash", String.valueOf(s.hash()));
					e.addProperty("included", true);
					sections.add(e);
				}
				metadata.add("sections", sections);
				JsonArray structureArray = new JsonArray();
				for (StructureEntry s : structures) {
					JsonObject e = new JsonObject();
					e.addProperty("x", s.x());
					e.addProperty("y", s.y());
					e.addProperty("z", s.z());
					e.addProperty("kind", s.kind());
					structureArray.add(e);
				}
				metadata.add("structures", structureArray);
				JsonArray roads = new JsonArray();
				for (Column c : plan.roads()) {
					JsonArray pair = new JsonArray();
					pair.add(c.x());
					pair.add(c.z());
					roads.add(pair);
				}
				metadata.add("roads", roads);
				// The whole-town export's own absolute minimum corner. 06 says
				// the whole-town export is "positioned relative to its own
				// minimum corner — that corner's absolute position is not
				// sent", and the service reconstructed it as the minimum over
				// the hall, the Structures and the roads minus a 4-block skirt
				// (`ReviewPipeline.inferOrigin`). That is tens of blocks inside
				// the real corner, because the real one is the *Claim's* box —
				// the Border fence — so the street camera stood outside the
				// town looking at its fence instead of at the Town Hall looking
				// down a road (M4 integration, seam 8: every one of the ten
				// rated towns' street shots). Withholding the corner never
				// bought anything either: 06 withholds it so the whole-town
				// export is "a picture only, never described block by block",
				// and that is a rule about what the service *does* with it, not
				// something an absent number can enforce — the Section exports
				// carry their own absolute origins already.
				JsonObject townBox = new JsonObject();
				townBox.addProperty("minX", plan.townBox().minX());
				townBox.addProperty("minY", plan.townBox().minY());
				townBox.addProperty("minZ", plan.townBox().minZ());
				metadata.add("townBox", townBox);
				metadata.add("compareWith", new JsonArray());

				Multipart body = new Multipart();
				body.field("metadata", "application/json",
						metadata.toString().getBytes(StandardCharsets.UTF_8));
				for (SectionRules.Section s : plan.grid().sections()) {
					Box exportBox = SectionRules.exportBox(s, plan.grid(), cfg.i("rating.skirt"));
					byte[] nbt = StructureExport.export(snapshot, exportBox);
					body.field("section-" + s.gx() + "_" + s.gz(), "application/gzip", nbt);
				}
				byte[] townNbt = StructureExport.export(snapshot, plan.townBox());
				body.field("town", "application/gzip", townNbt);

				post(cfg, "/v1/reviews", body, callback);
			} catch (RuntimeException | IOException e) {
				LOG.warn("ifybi/rating: could not build the Review submission: {}", e.toString());
				callback.failed(e.toString());
			}
		});
	}

	/** {@code POST /v1/appraisals}: the metadata and the gzipped House export. */
	public static void submitAppraisal(Config cfg, UUID serverId, UUID townId,
			WorldSnapshot snapshot, AppraisalPlan plan, SubmitCallback callback) {
		EXEC.execute(() -> {
			try {
				JsonObject metadata = new JsonObject();
				metadata.addProperty("server", serverId.toString());
				metadata.addProperty("town", townId.toString());
				metadata.addProperty("plot", plan.plotId().toString());
				metadata.addProperty("blockHash", String.valueOf(plan.blockHash()));
				JsonObject door = new JsonObject();
				door.addProperty("x", plan.entryDoor().x());
				door.addProperty("y", plan.entryDoor().y());
				door.addProperty("z", plan.entryDoor().z());
				metadata.add("entryDoor", door);
				metadata.addProperty("facing", plan.facing());
				// The House export's own min corner, so the service can place the
				// entry door inside the export it decodes: entryDoor - box
				// (coordinator note, docs/m4/world-notes.md).
				JsonObject box = new JsonObject();
				box.addProperty("minX", plan.houseBox().minX());
				box.addProperty("minY", plan.houseBox().minY());
				box.addProperty("minZ", plan.houseBox().minZ());
				metadata.add("box", box);

				Multipart body = new Multipart();
				body.field("metadata", "application/json",
						metadata.toString().getBytes(StandardCharsets.UTF_8));
				byte[] nbt = StructureExport.export(snapshot, plan.houseBox());
				body.field("house", "application/gzip", nbt);

				post(cfg, "/v1/appraisals", body, callback);
			} catch (RuntimeException | IOException e) {
				LOG.warn("ifybi/rating: could not build the Appraisal submission: {}",
						e.toString());
				callback.failed(e.toString());
			}
		});
	}

	private static void post(Config cfg, String path, Multipart body, SubmitCallback callback) {
		String url = cfg.str("rating.url");
		HttpRequest request = HttpRequest.newBuilder()
				.uri(URI.create(url + path))
				.timeout(Duration.ofSeconds(cfg.i("rating.pollTimeoutSeconds")))
				.header("Authorization", "Bearer " + cfg.str("rating.key"))
				.header("Content-Type", body.contentType())
				.POST(HttpRequest.BodyPublishers.ofByteArray(body.finish()))
				.build();
		send(request, callback::failed, response -> {
			if (response.statusCode() != 202) {
				String msg = "HTTP " + response.statusCode() + " from " + path;
				LOG.warn("ifybi/rating: {}", msg);
				callback.failed(msg);
				return;
			}
			try {
				JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
				callback.submitted(json.get("jobId").getAsString());
			} catch (RuntimeException e) {
				LOG.warn("ifybi/rating: could not parse the submit response from {}: {}", path,
						e.toString());
				callback.failed(e.toString());
			}
		});
	}

	// ---- poll ---------------------------------------------------------------

	public static void pollReview(Config cfg, String jobId, ReviewPollCallback callback) {
		get(cfg, "/v1/reviews/" + jobId, body -> callback.result(parseReview(body)), error ->
				callback.result(new ReviewPollResult("failed", null, null, List.of(), List.of(),
						null, null, List.of(), error)));
	}

	public static void pollAppraisal(Config cfg, String jobId, AppraisalPollCallback callback) {
		get(cfg, "/v1/appraisals/" + jobId, body -> callback.result(parseAppraisal(body)), error ->
				callback.result(new AppraisalPollResult("failed", null, null, error)));
	}

	private static void get(Config cfg, String path, java.util.function.Consumer<String> onBody,
			java.util.function.Consumer<String> onError) {
		String url = cfg.str("rating.url");
		HttpRequest request = HttpRequest.newBuilder()
				.uri(URI.create(url + path))
				.timeout(Duration.ofSeconds(cfg.i("rating.pollTimeoutSeconds")))
				.header("Authorization", "Bearer " + cfg.str("rating.key"))
				.GET()
				.build();
		send(request, onError, response -> {
			if (response.statusCode() != 200) {
				String msg = "HTTP " + response.statusCode() + " from " + path;
				LOG.warn("ifybi/rating: {}", msg);
				onError.accept(msg);
				return;
			}
			onBody.accept(response.body());
		});
	}

	/**
	 * Every callback this class hands out — {@link SubmitCallback},
	 * {@link ReviewPollCallback}, {@link AppraisalPollCallback} — fires from
	 * inside {@code ifybi.mod.reader.Workers#onNextTick}, i.e. on the server
	 * thread, on the next tick after the HTTP exchange finishes on this
	 * class's own {@code ifybi-rating} thread. A caller in
	 * {@code ifybi.mod.dawn.DawnLoop} therefore never has to hop threads
	 * itself, the same shape {@code Workers#runThen} gives the dawn worker's
	 * own results.
	 */
	private static void send(HttpRequest request, java.util.function.Consumer<String> onError,
			java.util.function.Consumer<HttpResponse<String>> onResponse) {
		HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
				.whenCompleteAsync((response, error) -> ifybi.mod.reader.Workers.onNextTick(() -> {
					if (error != null) {
						LOG.warn("ifybi/rating: {} failed: {}", request.uri(), error.toString());
						onError.accept(error.toString());
						return;
					}
					try {
						onResponse.accept(response);
					} catch (RuntimeException e) {
						LOG.warn("ifybi/rating: {} could not be handled: {}", request.uri(),
								e.toString());
						onError.accept(e.toString());
					}
				}), EXEC);
	}

	private static ReviewPollResult parseReview(String body) {
		JsonObject json = JsonParser.parseString(body).getAsJsonObject();
		String status = json.get("status").getAsString();
		if (!"done".equals(status) && !"failed".equals(status)) {
			return new ReviewPollResult(status, null, null, List.of(), List.of(), null, null,
					List.of(), null);
		}
		if ("failed".equals(status)) {
			List<MissingSection> missing = new ArrayList<>();
			if (json.has("missingSections")) {
				for (JsonElement e : json.getAsJsonArray("missingSections")) {
					JsonObject o = e.getAsJsonObject();
					missing.add(new MissingSection(o.get("gx").getAsInt(), o.get("gz").getAsInt()));
				}
			}
			String error = json.has("error") ? json.get("error").getAsString() : null;
			return new ReviewPollResult("failed", null, null, List.of(), List.of(), null, null,
					missing, error);
		}
		JsonObject r = json.getAsJsonObject("rubric");
		Rubric rubric = new Rubric(r.get("palette").getAsInt(), r.get("silhouette").getAsInt(),
				r.get("detail").getAsInt(), r.get("landscaping").getAsInt(),
				r.get("layout").getAsInt());
		String feedback = json.has("feedback") ? json.get("feedback").getAsString() : "";
		List<Review.SectionNote> notes = new ArrayList<>();
		if (json.has("notes")) {
			for (JsonElement e : json.getAsJsonArray("notes")) {
				JsonObject o = e.getAsJsonObject();
				String[] gxgz = o.get("section").getAsString().split(",", 2);
				int gx = Integer.parseInt(gxgz[0].trim());
				int gz = Integer.parseInt(gxgz[1].trim());
				// The wire contract's note carries no hash of its own; 0 stands in
				// (docs/m4/world-notes.md, ambiguity).
				notes.add(new Review.SectionNote(gx, gz, 0L, o.get("text").getAsString()));
			}
		}
		List<Comparison> comparisons = new ArrayList<>();
		if (json.has("comparisons")) {
			for (JsonElement e : json.getAsJsonArray("comparisons")) {
				JsonObject o = e.getAsJsonObject();
				Boolean won = o.has("won") && !o.get("won").isJsonNull()
						? o.get("won").getAsBoolean() : null;
				comparisons.add(new Comparison(UUID.fromString(o.get("against").getAsString()),
						won));
			}
		}
		byte[] overhead = null;
		byte[] street = null;
		if (json.has("renders")) {
			JsonObject renders = json.getAsJsonObject("renders");
			if (renders.has("overhead")) {
				overhead = Base64.getDecoder().decode(renders.get("overhead").getAsString());
			}
			if (renders.has("street")) {
				street = Base64.getDecoder().decode(renders.get("street").getAsString());
			}
		}
		return new ReviewPollResult("done", rubric, feedback, notes, comparisons, overhead, street,
				List.of(), null);
	}

	private static AppraisalPollResult parseAppraisal(String body) {
		JsonObject json = JsonParser.parseString(body).getAsJsonObject();
		String status = json.get("status").getAsString();
		if ("failed".equals(status)) {
			String error = json.has("error") ? json.get("error").getAsString() : null;
			return new AppraisalPollResult("failed", null, null, error);
		}
		if (!"done".equals(status)) {
			return new AppraisalPollResult(status, null, null, null);
		}
		JsonObject r = json.getAsJsonObject("rubric");
		HouseRubric rubric = new HouseRubric(r.get("facade").getAsInt(),
				r.get("materials").getAsInt(), r.get("roof").getAsInt(), r.get("detail").getAsInt(),
				r.get("grounds").getAsInt());
		String advice = json.has("advice") ? json.get("advice").getAsString() : "";
		return new AppraisalPollResult("done", rubric, advice, null);
	}

	// ---- multipart ------------------------------------------------------

	private static final class Multipart {
		private final String boundary = "ifybi" + UUID.randomUUID().toString().replace("-", "");
		private final ByteArrayOutputStream body = new ByteArrayOutputStream();

		void field(String name, String contentType, byte[] data) throws IOException {
			body.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
			body.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n")
					.getBytes(StandardCharsets.UTF_8));
			body.write(("Content-Type: " + contentType + "\r\n\r\n")
					.getBytes(StandardCharsets.UTF_8));
			body.write(data);
			body.write("\r\n".getBytes(StandardCharsets.UTF_8));
		}

		String contentType() {
			return "multipart/form-data; boundary=" + boundary;
		}

		byte[] finish() {
			try {
				body.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
			} catch (IOException e) {
				throw new java.io.UncheckedIOException(e);
			}
			return body.toByteArray();
		}
	}
}
