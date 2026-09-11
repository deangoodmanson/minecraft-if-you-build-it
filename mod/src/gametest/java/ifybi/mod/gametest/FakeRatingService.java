package ifybi.mod.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * The rating service's counterpart for a GameTest (M4 task brief, "GameTests":
 * "start a fake service inside the test, a {@code com.sun.net.httpserver
 * .HttpServer} on port 0 that records what it receives and answers canned
 * JSON"). Never talks to the real service or OpenRouter.
 *
 * <p>Every submission is recorded, whole, so a test can assert on its
 * {@code metadata} JSON and every part's raw bytes (a Section's or the
 * House's gzipped structure NBT, round-tripped back with vanilla's own
 * {@code NbtIo}). A poll answers {@code queued} until the test calls
 * {@link #answerReview}/{@link #answerAppraisal} for that job id, found from
 * {@link #reviewSubmissions}/{@link #appraisalSubmissions} once the mod has
 * actually submitted.
 */
public final class FakeRatingService {

	/** One multipart submission: the parsed {@code metadata} JSON and every part's raw bytes. */
	public record Submission(String jobId, JsonObject metadata, Map<String, byte[]> parts) {
	}

	public final HttpServer server;
	public final int port;

	public final List<Submission> reviewSubmissions = new CopyOnWriteArrayList<>();
	public final List<Submission> appraisalSubmissions = new CopyOnWriteArrayList<>();

	private final Map<String, Supplier<String>> reviewAnswers = new ConcurrentHashMap<>();
	private final Map<String, Supplier<String>> appraisalAnswers = new ConcurrentHashMap<>();
	private final AtomicInteger counter = new AtomicInteger();

	public FakeRatingService() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		port = server.getAddress().getPort();
		server.createContext("/v1/reviews", ex -> handle(ex, "review", reviewSubmissions,
				reviewAnswers));
		server.createContext("/v1/appraisals", ex -> handle(ex, "appraisal", appraisalSubmissions,
				appraisalAnswers));
		server.setExecutor(Executors.newCachedThreadPool(r -> {
			Thread t = new Thread(r, "fake-rating-service");
			t.setDaemon(true);
			return t;
		}));
		server.start();
	}

	public String url() {
		return "http://127.0.0.1:" + port;
	}

	public void stop() {
		server.stop(0);
	}

	/** Every GET on this job id answers with this body until called again. */
	public void answerReview(String jobId, String json) {
		reviewAnswers.put(jobId, () -> json);
	}

	public void answerAppraisal(String jobId, String json) {
		appraisalAnswers.put(jobId, () -> json);
	}

	/** {@code {"status":"queued"}}, the default before a test sets a real answer. */
	private static final String QUEUED = "{\"status\":\"queued\"}";

	private void handle(HttpExchange ex, String kind, List<Submission> submissions,
			Map<String, Supplier<String>> answers) throws IOException {
		try {
			String method = ex.getRequestMethod();
			String path = ex.getRequestURI().getPath();
			if ("POST".equals(method)) {
				Map<String, byte[]> parts = Multipart.parse(ex);
				byte[] metaBytes = parts.get("metadata");
				JsonObject metadata = metaBytes == null ? new JsonObject()
						: JsonParser.parseString(new String(metaBytes, StandardCharsets.UTF_8))
								.getAsJsonObject();
				String jobId = kind + "-" + counter.incrementAndGet();
				submissions.add(new Submission(jobId, metadata, parts));
				respond(ex, 202, "{\"jobId\":\"" + jobId + "\"}");
			} else if ("GET".equals(method)) {
				String jobId = path.substring(path.lastIndexOf('/') + 1);
				Supplier<String> answer = answers.get(jobId);
				respond(ex, 200, answer == null ? QUEUED : answer.get());
			} else {
				ex.sendResponseHeaders(405, -1);
			}
		} finally {
			ex.close();
		}
	}

	private static void respond(HttpExchange ex, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().add("Content-Type", "application/json");
		ex.sendResponseHeaders(status, bytes.length);
		ex.getResponseBody().write(bytes);
	}

	/** A base64 helper for a test building its own canned {@code renders}. */
	public static String base64(byte[] data) {
		return Base64.getEncoder().encodeToString(data);
	}

	/** A minimal hand-rolled {@code multipart/form-data} parser: this is the only reader. */
	private static final class Multipart {

		static Map<String, byte[]> parse(HttpExchange ex) throws IOException {
			String contentType = ex.getRequestHeaders().getFirst("Content-Type");
			String marker = "boundary=";
			int at = contentType.indexOf(marker);
			String boundary = "--" + contentType.substring(at + marker.length());
			byte[] delim = boundary.getBytes(StandardCharsets.UTF_8);
			byte[] body = readAll(ex);

			Map<String, byte[]> out = new java.util.LinkedHashMap<>();
			List<Integer> at2 = indicesOf(body, delim);
			for (int i = 0; i < at2.size() - 1; i++) {
				int start = at2.get(i) + delim.length;
				int end = at2.get(i + 1);
				if (end <= start) {
					continue;
				}
				byte[] section = java.util.Arrays.copyOfRange(body, start, end);
				String asAscii = new String(section, StandardCharsets.ISO_8859_1);
				int headerEnd = asAscii.indexOf("\r\n\r\n");
				if (headerEnd < 0) {
					continue;
				}
				String headers = asAscii.substring(0, headerEnd);
				String name = name(headers);
				if (name == null) {
					continue;
				}
				int dataStart = headerEnd + 4;
				int dataEnd = section.length;
				if (dataEnd >= dataStart + 2 && section[dataEnd - 2] == '\r'
						&& section[dataEnd - 1] == '\n') {
					dataEnd -= 2;
				}
				out.put(name, java.util.Arrays.copyOfRange(section, dataStart, dataEnd));
			}
			return out;
		}

		private static String name(String headers) {
			java.util.regex.Matcher m = java.util.regex.Pattern
					.compile("name=\"([^\"]*)\"").matcher(headers);
			return m.find() ? m.group(1) : null;
		}

		private static byte[] readAll(HttpExchange ex) throws IOException {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ex.getRequestBody().transferTo(out);
			return out.toByteArray();
		}

		private static List<Integer> indicesOf(byte[] haystack, byte[] needle) {
			List<Integer> out = new ArrayList<>();
			outer:
			for (int i = 0; i <= haystack.length - needle.length; i++) {
				for (int j = 0; j < needle.length; j++) {
					if (haystack[i + j] != needle[j]) {
						continue outer;
					}
				}
				out.add(i);
			}
			return out;
		}
	}
}
