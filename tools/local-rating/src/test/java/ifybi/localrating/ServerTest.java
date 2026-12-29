package ifybi.localrating;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ifybi.localrating.Fixtures.FakeOllama;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(60)
class ServerTest {

	@TempDir
	Path data;
	private final HttpClient http = HttpClient.newHttpClient();
	private FakeOllama ollama;
	private Server server;

	@BeforeEach
	void begin() throws Exception {
		ollama = new FakeOllama();
		server = open("");
	}

	@AfterEach
	void end() {
		server.close();
		ollama.close();
	}

	private Server open(String key) throws Exception {
		Server s = new Server(new Settings(ollama.url(), "m", "127.0.0.1", 0, key, data), Duration.ofMillis(50));
		s.start();
		return s;
	}

	private HttpResponse<String> send(String path, byte[] body, String key) throws Exception {
		HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
				.header("Authorization", "Bearer " + key);
		return http.send((body == null ? b.GET() : b.POST(HttpRequest.BodyPublishers.ofByteArray(body))).build(),
				HttpResponse.BodyHandlers.ofString());
	}

	private String submit(String path, byte[] body) throws Exception {
		HttpResponse<String> r = send(path, body, "");
		assertEquals(202, r.statusCode(), r.body());
		return JsonParser.parseString(r.body()).getAsJsonObject().get("jobId").getAsString();
	}

	private JsonObject answer(String path, String id) throws Exception {
		while (true) {
			JsonObject o = JsonParser.parseString(send(path + "/" + id, null, "").body()).getAsJsonObject();
			String status = o.get("status").getAsString();
			if (!status.equals("queued") && !status.equals("running")) {
				return o;
			}
			Thread.sleep(20);
		}
	}

	/** Every field {@code RatingClient.parseReview} reads. */
	@Test
	void aReviewComesBackAsTheModReadsIt() throws Exception {
		JsonObject a = answer("/v1/reviews", submit("/v1/reviews", Fixtures.review()));
		assertEquals("done", a.get("status").getAsString(), a.toString());
		for (String c : new String[] {"palette", "silhouette", "detail", "landscaping", "layout"}) {
			assertEquals(7, a.getAsJsonObject("rubric").get(c).getAsInt());
		}
		assertEquals("words", a.get("feedback").getAsString());
		JsonObject note = a.getAsJsonArray("notes").get(0).getAsJsonObject();
		assertTrue(note.get("section").getAsString().matches("-?\\d+,-?\\d+"));
		assertEquals("words", note.get("text").getAsString());
		assertEquals(0, a.getAsJsonArray("comparisons").size());
		for (String r : new String[] {"overhead", "street"}) {
			assertNotNull(ImageIO.read(new ByteArrayInputStream(Base64.getDecoder()
					.decode(a.getAsJsonObject("renders").get(r).getAsString()))));
		}
		// The two identical Sections are one question; then overhead, street, judge.
		assertEquals(4, ollama.asked.size());
		JsonObject judge = ollama.asked.get(3).getAsJsonArray("messages").get(1).getAsJsonObject();
		assertFalse(judge.has("images"), "the judge reads text only");
		String text = judge.get("content").getAsString();
		assertTrue(text.contains("Section 0,0 (centre)") && text.contains("Section -1,0 (west)"), text);
		assertFalse(ollama.asked.get(0).get("think").getAsBoolean());
	}

	/** Every field {@code RatingClient.parseAppraisal} reads. */
	@Test
	void anAppraisalComesBackAsTheModReadsIt() throws Exception {
		JsonObject a = answer("/v1/appraisals", submit("/v1/appraisals", Fixtures.appraisal()));
		assertEquals("done", a.get("status").getAsString(), a.toString());
		for (String c : new String[] {"facade", "materials", "roof", "detail", "grounds"}) {
			assertEquals(7, a.getAsJsonObject("rubric").get(c).getAsInt());
		}
		assertEquals("words", a.get("advice").getAsString());
		assertEquals(2, ollama.asked.get(0).getAsJsonArray("messages").get(1).getAsJsonObject()
				.getAsJsonArray("images").size(), "front and back");
	}

	@Test
	void theSameSubmissionIsTheSameJobAndIsAskedOnce() throws Exception {
		String id = submit("/v1/appraisals", Fixtures.appraisal());
		answer("/v1/appraisals", id);
		assertEquals(id, submit("/v1/appraisals", Fixtures.appraisal()));
		answer("/v1/appraisals", id);
		assertEquals(1, ollama.asked.size());
	}

	@Test
	void aBadScoreIsAskedForAgain() throws Exception {
		ollama.answer = q -> ollama.asked.size() == 1 ? FakeOllama.good(q).replace("7", "70")
				: FakeOllama.good(q);
		JsonObject a = answer("/v1/appraisals", submit("/v1/appraisals", Fixtures.appraisal()));
		assertEquals("done", a.get("status").getAsString());
		assertEquals(2, ollama.asked.size());
	}

	@Test
	void aModelThatNeverAnswersProperlyFailsTheJobAndCanBeTriedAgain() throws Exception {
		ollama.answer = q -> "{\"facade\": 3";
		String id = submit("/v1/appraisals", Fixtures.appraisal());
		JsonObject a = answer("/v1/appraisals", id);
		assertEquals("failed", a.get("status").getAsString());
		assertTrue(a.get("error").getAsString().contains("no usable answer"));
		ollama.answer = FakeOllama::good;
		submit("/v1/appraisals", Fixtures.appraisal());
		assertEquals("done", answer("/v1/appraisals", id).get("status").getAsString());
	}

	@Test
	void aJobWaitsForOllamaAndSurvivesARestart() throws Exception {
		ollama.status = 503;
		String id = submit("/v1/appraisals", Fixtures.appraisal());
		while (ollama.asked.size() < 2) {
			Thread.sleep(10);
		}
		assertEquals("running", JsonParser.parseString(send("/v1/appraisals/" + id, null, "").body())
				.getAsJsonObject().get("status").getAsString());
		server.close();
		assertTrue(Files.exists(data.resolve("waiting").resolve(id)), "written down before it was accepted");
		ollama.status = 200;
		server = open("");
		assertEquals("done", answer("/v1/appraisals", id).get("status").getAsString());
		assertFalse(Files.exists(data.resolve("waiting").resolve(id)));
	}

	@Test
	void badRequestsAreRefused() throws Exception {
		assertEquals(400, send("/v1/reviews", "hello".getBytes(), "").statusCode());
		assertEquals(404, send("/v1/other", null, "").statusCode());
		for (String id : new String[] {"review-0", "..%2f..%2fsecret", "appraisal-" + "0".repeat(32)}) {
			JsonObject o = JsonParser.parseString(send("/v1/reviews/" + id, null, "").body()).getAsJsonObject();
			assertTrue(o.has("error"), id);
		}
		// A box that is named but not sent fails the job, with the reason.
		byte[] short1 = new String(Fixtures.appraisal(), "ISO-8859-1").replace("name=\"house\"", "name=\"hoose\"")
				.getBytes("ISO-8859-1");
		JsonObject a = answer("/v1/appraisals", submit("/v1/appraisals", short1));
		assertEquals("no part named house", a.get("error").getAsString());
	}

	@Test
	void theKeyIsCheckedWhenOneIsSet() throws Exception {
		server.close();
		server = open("secret");
		assertEquals(401, send("/v1/appraisals", Fixtures.appraisal(), "wrong").statusCode());
		assertEquals(202, send("/v1/appraisals", Fixtures.appraisal(), "secret").statusCode());
		assertEquals(200, send("/health", null, "").statusCode(), "health needs no key");
	}
}
