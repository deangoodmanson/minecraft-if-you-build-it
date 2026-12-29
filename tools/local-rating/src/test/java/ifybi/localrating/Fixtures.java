package ifybi.localrating;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.zip.GZIPOutputStream;

/** What the tests share: structures as the mod sends them, and a pretend Ollama. */
final class Fixtures {

	private Fixtures() {
	}

	static Structure template(String name) throws IOException {
		return Structure.fromTemplate(Files.readString(Path.of(System.getProperty("templates"), name)));
	}

	/** Gzipped structure NBT with the tags in the order {@code StructureExport} writes them. */
	static byte[] nbt(int x, int y, int z, String[] palette, int[][] blocks) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
			out.writeByte(10);
			out.writeUTF("");
			ints(out, "size", x, y, z);
			list(out, "palette", 10, palette.length);
			for (String p : palette) {
				String[] idAndFacing = p.split("@");
				if (idAndFacing.length > 1) {
					out.writeByte(10);
					out.writeUTF("Properties");
					text(out, "facing", idAndFacing[1]);
					out.writeByte(0);
				}
				text(out, "Name", "minecraft:" + idAndFacing[0]);
				out.writeByte(0);
			}
			list(out, "blocks", 10, blocks.length);
			for (int[] b : blocks) {
				ints(out, "pos", b[0], b[1], b[2]);
				out.writeByte(3);
				out.writeUTF("state");
				out.writeInt(b[3]);
				out.writeByte(0);
			}
			list(out, "entities", 0, 0);
			out.writeByte(3);
			out.writeUTF("DataVersion");
			out.writeInt(4440);
			out.writeByte(0);
		}
		return bytes.toByteArray();
	}

	private static void list(DataOutputStream out, String name, int of, int n) throws IOException {
		out.writeByte(9);
		out.writeUTF(name);
		out.writeByte(of);
		out.writeInt(n);
	}

	private static void ints(DataOutputStream out, String name, int... v) throws IOException {
		list(out, name, 3, v.length);
		for (int i : v) {
			out.writeInt(i);
		}
	}

	private static void text(DataOutputStream out, String name, String v) throws IOException {
		out.writeByte(8);
		out.writeUTF(name);
		out.writeUTF(v);
	}

	/** A stone floor with a planks hut on it. */
	static byte[] hut() throws IOException {
		int[][] blocks = new int[82][];
		int n = 0;
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				blocks[n++] = new int[] {x, 0, z, 1};
			}
		}
		for (int x = 2; x < 5; x++) {
			for (int z = 2; z < 5; z++) {
				blocks[n++] = new int[] {x, 1, z, 2};
				blocks[n++] = new int[] {x, 2, z, 2};
			}
		}
		return nbt(8, 6, 8, new String[] {"air", "stone", "oak_planks"}, blocks);
	}

	/** The bytes {@code RatingClient.Multipart} would send. */
	static byte[] multipart(Map<String, byte[]> parts) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		for (Map.Entry<String, byte[]> e : parts.entrySet()) {
			out.write(("--ifybiabc\r\nContent-Disposition: form-data; name=\"" + e.getKey()
					+ "\"\r\nContent-Type: application/gzip\r\n\r\n").getBytes(StandardCharsets.UTF_8));
			out.write(e.getValue());
			out.write("\r\n".getBytes(StandardCharsets.UTF_8));
		}
		out.write("--ifybiabc--\r\n".getBytes(StandardCharsets.UTF_8));
		return out.toByteArray();
	}

	/** Two Sections, at (0,0) and (-1,0), whose hall is at world 100,65,200. */
	static byte[] review() throws IOException {
		Map<String, byte[]> parts = new LinkedHashMap<>();
		parts.put("metadata", """
				{"server":"s","town":"t","tier":"hamlet","changeHash":"-5",
				"hall":{"x":100,"y":65,"z":200},
				"grid":{"size":64,"minY":64,"maxY":69,"originX":100,"originZ":200},
				"sections":[{"gx":0,"gz":0,"hash":"1","included":true},
				{"gx":-1,"gz":0,"hash":"2","included":true}],
				"structures":[],"roads":[[101,200],[106,201]],
				"townBox":{"minX":99,"minY":64,"minZ":199},"compareWith":[]}"""
				.getBytes(StandardCharsets.UTF_8));
		parts.put("section-0_0", hut());
		parts.put("section--1_0", hut());
		parts.put("town", hut());
		return multipart(parts);
	}

	static byte[] appraisal() throws IOException {
		Map<String, byte[]> parts = new LinkedHashMap<>();
		parts.put("metadata", """
				{"server":"s","town":"t","plot":"p","blockHash":"9","entryDoor":{"x":13,"y":65,"z":22},
				"facing":"south","box":{"minX":10,"minY":64,"minZ":20}}""".getBytes(StandardCharsets.UTF_8));
		parts.put("house", hut());
		return multipart(parts);
	}

	/** Answers {@code /api/chat} with whatever the test says, and remembers the questions. */
	static final class FakeOllama implements AutoCloseable {
		final List<JsonObject> asked = new CopyOnWriteArrayList<>();
		volatile Function<JsonObject, String> answer = FakeOllama::good;
		volatile int status = 200;
		private final HttpServer http;

		FakeOllama() throws IOException {
			http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			http.createContext("/api/chat", ex -> {
				JsonObject q = JsonParser.parseString(new String(ex.getRequestBody().readAllBytes(),
						StandardCharsets.UTF_8)).getAsJsonObject();
				asked.add(q);
				JsonObject m = new JsonObject();
				m.addProperty("content", answer.apply(q));
				JsonObject whole = new JsonObject();
				whole.add("message", m);
				byte[] out = whole.toString().getBytes(StandardCharsets.UTF_8);
				ex.sendResponseHeaders(status, out.length);
				ex.getResponseBody().write(out);
				ex.close();
			});
			http.createContext("/api/show", ex -> {
				byte[] out = "{\"capabilities\":[\"vision\"]}".getBytes(StandardCharsets.UTF_8);
				ex.sendResponseHeaders(200, out.length);
				ex.getResponseBody().write(out);
				ex.close();
			});
			http.start();
		}

		String url() {
			return "http://127.0.0.1:" + http.getAddress().getPort();
		}

		/** A filled-in form for whatever schema was asked for: 7 for scores, words for text. */
		static String good(JsonObject q) {
			return fill(q.getAsJsonObject("format")).toString();
		}

		private static com.google.gson.JsonElement fill(JsonObject schema) {
			switch (schema.get("type").getAsString()) {
				case "integer": return new com.google.gson.JsonPrimitive(7);
				case "string": return new com.google.gson.JsonPrimitive(schema.has("enum")
						? schema.getAsJsonArray("enum").get(0).getAsString() : "words");
				case "array": {
					JsonArray a = new JsonArray();
					a.add(fill(schema.getAsJsonObject("items")));
					return a;
				}
				default: {
					JsonObject o = new JsonObject();
					schema.getAsJsonObject("properties").entrySet()
							.forEach(e -> o.add(e.getKey(), fill(e.getValue().getAsJsonObject())));
					return o;
				}
			}
		}

		@Override
		public void close() {
			http.stop(0);
		}
	}
}
