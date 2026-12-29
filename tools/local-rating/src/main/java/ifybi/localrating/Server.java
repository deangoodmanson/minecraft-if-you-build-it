package ifybi.localrating;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * The mod's rating contract over HTTP. A submission is answered 202 with a job
 * id at once and worked through one at a time; the mod asks for the answer at
 * each dawn. A job is written down before it is accepted, so stopping this
 * service, or the Ollama server behind it, delays an answer and never loses it.
 *
 * <pre>
 * POST /v1/reviews          202 {"jobId": ...}
 * GET  /v1/reviews/{id}     {"status": "queued" | "running" | "done" | "failed", ...}
 * POST /v1/appraisals       the same for one House
 * GET  /v1/appraisals/{id}
 * GET  /health              what is waiting, and what is wrong if anything is
 * </pre>
 */
final class Server implements AutoCloseable {

	private static final int MAX_BODY = 64 * 1024 * 1024;

	private final Settings settings;
	private final Ollama ollama;
	private final Rater rater;
	private final Duration retry;
	private final Path jobs;
	private final Path waiting;
	private final HttpServer http;
	private final Map<String, String> live = new ConcurrentHashMap<>();
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "rating");
		t.setDaemon(true);
		return t;
	});
	private final ExecutorService web = Executors.newCachedThreadPool(r -> {
		Thread t = new Thread(r, "http");
		t.setDaemon(true);
		return t;
	});

	Server(Settings settings, Duration retry) throws IOException {
		this.settings = settings;
		this.retry = retry;
		this.ollama = new Ollama(settings);
		this.rater = new Rater(ollama);
		this.jobs = Files.createDirectories(settings.data().resolve("jobs"));
		this.waiting = Files.createDirectories(settings.data().resolve("waiting"));
		this.http = HttpServer.create(new InetSocketAddress(InetAddress.getByName(settings.bind()),
				settings.port()), 0);
		http.createContext("/", this::handle);
		http.setExecutor(web);
	}

	void start() throws IOException {
		try (Stream<Path> left = Files.list(waiting)) {
			for (Path p : left.filter(f -> !f.toString().endsWith(".part")).sorted().toList()) {
				log("taking up " + p.getFileName() + " again");
				enqueue(p.getFileName().toString());
			}
		}
		http.start();
	}

	int port() {
		return http.getAddress().getPort();
	}

	@Override
	public void close() {
		http.stop(0);
		worker.shutdownNow();
		web.shutdownNow();
	}

	// ---- http ---------------------------------------------------------------

	private void handle(HttpExchange ex) throws IOException {
		try {
			String[] path = ex.getRequestURI().getPath().split("/");
			boolean post = ex.getRequestMethod().equals("POST");
			boolean get = ex.getRequestMethod().equals("GET");
			if (get && path.length == 2 && path[1].equals("health")) {
				health(ex);
			} else if (!allowed(ex)) {
				error(ex, 401, "wrong or missing key");
			} else if (path.length < 3 || !path[1].equals("v1")
					|| !List.of("reviews", "appraisals").contains(path[2])) {
				error(ex, 404, "no such path");
			} else if (post && path.length == 3) {
				submit(ex, path[2].equals("reviews") ? "review-" : "appraisal-");
			} else if (get && path.length == 4) {
				poll(ex, path[2].equals("reviews") ? "review-" : "appraisal-", path[3]);
			} else {
				error(ex, 405, "not supported");
			}
		} catch (IOException | RuntimeException e) {
			log("request failed: " + e);
			if (ex.getResponseCode() < 0) {
				error(ex, 500, "internal error");
			}
		} finally {
			ex.close();
		}
	}

	private boolean allowed(HttpExchange ex) {
		String given = ex.getRequestHeaders().getFirst("Authorization");
		return settings.key().isEmpty() || given != null && MessageDigest.isEqual(
				given.getBytes(StandardCharsets.UTF_8),
				("Bearer " + settings.key()).getBytes(StandardCharsets.UTF_8));
	}

	private void submit(HttpExchange ex, String kind) throws IOException {
		byte[] body = ex.getRequestBody().readNBytes(MAX_BODY + 1);
		if (body.length > MAX_BODY) {
			error(ex, 413, "too large");
			return;
		}
		Submission s;
		try {
			s = Submission.parse(body);
		} catch (IOException e) {
			error(ex, 400, e.getMessage());
			return;
		}
		// The id is a hash of what was sent, so asking twice is the same job.
		StringBuilder all = new StringBuilder();
		s.parts().forEach((k, v) -> all.append(k).append(' ').append(Files2.sha256(v)).append('\n'));
		String id = kind + Files2.sha256(all.toString().getBytes(StandardCharsets.UTF_8)).substring(0, 32);
		synchronized (this) {
			if (!live.containsKey(id) && !finished(id)) {
				Files.deleteIfExists(jobs.resolve(id + ".json"));
				Files2.write(waiting.resolve(id), body);
				enqueue(id);
				log("accepted " + id + ", " + body.length / 1024 + " KB");
			}
		}
		JsonObject out = new JsonObject();
		out.addProperty("jobId", id);
		respond(ex, 202, out.toString());
	}

	private boolean finished(String id) throws IOException {
		Path p = jobs.resolve(id + ".json");
		return Files.exists(p) && Files.readString(p).startsWith("{\"status\":\"done\"");
	}

	private void poll(HttpExchange ex, String kind, String id) throws IOException {
		if (!id.matches(kind + "[0-9a-f]{32}")) {
			respond(ex, 200, failed("unknown job"));
			return;
		}
		String status = live.get(id);
		Path answer = jobs.resolve(id + ".json");
		if (status != null) {
			JsonObject o = new JsonObject();
			o.addProperty("status", status);
			respond(ex, 200, o.toString());
		} else {
			respond(ex, 200, Files.exists(answer) ? Files.readString(answer) : failed("unknown job"));
		}
	}

	private void health(HttpExchange ex) throws IOException {
		String problem;
		try {
			problem = ollama.problem();
		} catch (InterruptedException e) {
			problem = "stopping";
		}
		JsonObject o = new JsonObject();
		o.addProperty("ok", problem == null);
		if (problem != null) {
			o.addProperty("problem", problem);
		}
		o.addProperty("model", settings.model());
		o.addProperty("jobs", live.size());
		respond(ex, problem == null ? 200 : 503, o.toString());
	}

	private static String failed(String why) {
		JsonObject o = new JsonObject();
		o.addProperty("status", "failed");
		o.addProperty("error", why);
		return o.toString();
	}

	private static void error(HttpExchange ex, int code, String why) throws IOException {
		JsonObject o = new JsonObject();
		o.addProperty("error", why);
		respond(ex, code, o.toString());
	}

	private static void respond(HttpExchange ex, int code, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().set("Content-Type", "application/json");
		ex.sendResponseHeaders(code, bytes.length);
		ex.getResponseBody().write(bytes);
	}

	// ---- work ---------------------------------------------------------------

	private void enqueue(String id) {
		live.put(id, "queued");
		worker.execute(() -> work(id));
	}

	private void work(String id) {
		live.put(id, "running");
		long began = System.nanoTime();
		try {
			String answer;
			try {
				answer = answer(id, Submission.parse(Files.readAllBytes(waiting.resolve(id)))).toString();
				log(id + " done in " + Duration.ofNanos(System.nanoTime() - began).toSeconds() + " s");
			} catch (IOException | RuntimeException | OutOfMemoryError e) {
				log(id + " failed: " + e);
				answer = failed(String.valueOf(e.getMessage()));
			}
			Files2.write(jobs.resolve(id + ".json"), answer.getBytes(StandardCharsets.UTF_8));
			Files.deleteIfExists(waiting.resolve(id));
			live.remove(id);
		} catch (InterruptedException e) {
			// Stopping. The job is still in waiting/ and starts again next time.
			Thread.currentThread().interrupt();
		} catch (IOException e) {
			log("could not write the answer for " + id + ": " + e);
			live.remove(id);
		}
	}

	/** Waits out an Ollama server that is asleep, restarting, or unreachable. */
	private JsonObject answer(String id, Submission s) throws IOException, InterruptedException {
		while (true) {
			try {
				return id.startsWith("review-") ? rater.review(s.town()) : rater.appraise(s.house());
			} catch (Ollama.Unavailable e) {
				log(e.getMessage() + "; trying again in " + retry.toSeconds() + " s");
				Thread.sleep(retry.toMillis());
			}
		}
	}

	static void log(String line) {
		System.out.println(java.time.LocalTime.now().withNano(0) + " " + line);
	}
}
