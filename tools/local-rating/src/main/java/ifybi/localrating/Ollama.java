package ifybi.localrating;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

/**
 * One question at a time to a local Ollama server, answered as JSON in a shape
 * we name. An answer is kept on disk under a hash of the whole question,
 * picture, prompt, and model included, so an unchanged Section is never asked
 * about twice and a changed prompt never meets a stale answer.
 */
final class Ollama {

	/** The server could not be reached or is not ready: worth trying again later. */
	static final class Unavailable extends IOException {
		private static final long serialVersionUID = 1L;

		Unavailable(String message, Throwable cause) {
			super(message, cause);
		}
	}

	/** Checks an answer beyond its shape; throws IllegalArgumentException to refuse it. */
	interface Check {
		void accept(JsonObject answer);
	}

	private static final int ATTEMPTS = 3;

	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
			.connectTimeout(Duration.ofSeconds(5)).build();
	private final Settings settings;
	private final Path cache;

	Ollama(Settings settings) throws IOException {
		this.settings = settings;
		this.cache = Files.createDirectories(settings.data().resolve("answers"));
	}

	/** {@code tokens} is the longest answer allowed; one cut off there is asked for again. */
	JsonObject ask(String system, String prompt, List<byte[]> pictures, JsonObject schema,
			int tokens, Check check)
			throws IOException, InterruptedException {
		String key = Files2.sha256(body(system, prompt, pictures, schema, tokens, 0).getBytes(StandardCharsets.UTF_8));
		Path kept = cache.resolve(key + ".json");
		if (Files.exists(kept)) {
			try {
				return JsonParser.parseString(Files.readString(kept)).getAsJsonObject();
			} catch (JsonParseException | IllegalStateException e) {
				System.err.println("ignoring a damaged answer: " + kept);
			}
		}
		String problem = "";
		for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
			// The seed moves so a second try is not the same bad answer again.
			String reply = post("/api/chat", body(system, prompt, pictures, schema, tokens, attempt));
			try {
				JsonObject whole = JsonParser.parseString(reply).getAsJsonObject();
				JsonObject answer = JsonParser.parseString(whole.getAsJsonObject("message")
						.get("content").getAsString()).getAsJsonObject();
				check.accept(answer);
				Files2.write(kept, answer.toString().getBytes(StandardCharsets.UTF_8));
				return answer;
			} catch (RuntimeException e) {
				problem = e.toString();
				System.err.println("the model's answer was not usable, attempt " + (attempt + 1) + ": " + problem);
			}
		}
		throw new IOException("no usable answer from " + settings.model() + ": " + problem);
	}

	private String body(String system, String prompt, List<byte[]> pictures, JsonObject schema,
			int tokens, int seed) {
		JsonObject user = message("user", prompt);
		if (!pictures.isEmpty()) {
			JsonArray images = new JsonArray();
			pictures.forEach(p -> images.add(Base64.getEncoder().encodeToString(p)));
			user.add("images", images);
		}
		JsonArray messages = new JsonArray();
		messages.add(message("system", system));
		messages.add(user);
		JsonObject options = new JsonObject();
		options.addProperty("temperature", seed == 0 ? 0 : 0.3);
		options.addProperty("seed", seed);
		options.addProperty("num_ctx", 16384);
		options.addProperty("num_predict", tokens);
		JsonObject body = new JsonObject();
		body.addProperty("model", settings.model());
		body.add("messages", messages);
		body.add("format", schema);
		body.addProperty("stream", false);
		body.addProperty("think", false);
		body.add("options", options);
		return body.toString();
	}

	private static JsonObject message(String role, String content) {
		JsonObject m = new JsonObject();
		m.addProperty("role", role);
		m.addProperty("content", content);
		return m;
	}

	private String post(String path, String body) throws IOException, InterruptedException {
		return send(HttpRequest.newBuilder(URI.create(settings.ollama() + path))
				.timeout(Duration.ofMinutes(5)).header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body)).build());
	}

	private String send(HttpRequest request) throws IOException, InterruptedException {
		HttpResponse<String> response;
		try {
			response = http.send(request, HttpResponse.BodyHandlers.ofString());
		} catch (IOException e) {
			throw new Unavailable("cannot reach Ollama at " + settings.ollama() + ": " + e, e);
		}
		if (response.statusCode() >= 500 || response.statusCode() == 429) {
			throw new Unavailable("Ollama is not ready: HTTP " + response.statusCode() + " "
					+ response.body(), null);
		}
		if (response.statusCode() != 200) {
			throw new IOException("Ollama refused: HTTP " + response.statusCode() + " " + response.body());
		}
		return response.body();
	}

	/** What is wrong with the server or the model, or null when both are fine. */
	String problem() throws InterruptedException {
		try {
			JsonObject ask = new JsonObject();
			ask.addProperty("model", settings.model());
			JsonObject shown = JsonParser.parseString(post("/api/show", ask.toString())).getAsJsonObject();
			if (shown.has("capabilities")
					&& !shown.getAsJsonArray("capabilities").contains(new com.google.gson.JsonPrimitive("vision"))) {
				return settings.model() + " cannot read pictures; choose a model with the vision capability";
			}
			return null;
		} catch (IOException e) {
			return e.getMessage();
		} catch (RuntimeException e) {
			return "that does not look like Ollama at " + settings.ollama() + ": " + e;
		}
	}
}
