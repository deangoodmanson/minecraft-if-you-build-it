package ifybi.localrating;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.net.BindException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

/**
 * <pre>
 * (nothing)            run the service
 * check                say whether the Ollama server and the model are ready
 * try FILE.snbt [DIR]  rate one template as a town, and save its pictures in DIR
 * </pre>
 */
public final class Main {

	private Main() {
	}

	public static void main(String[] args) throws Exception {
		Settings settings = Settings.from(System.getenv());
		String what = args.length == 0 ? "serve" : args[0];
		switch (what) {
			case "serve" -> serve(settings);
			case "check" -> System.exit(check(settings) ? 0 : 1);
			case "try" -> tryOne(settings, Path.of(args[1]), args.length > 2 ? Path.of(args[2]) : null);
			default -> {
				System.err.println("usage: [check | try FILE.snbt [DIR]]");
				System.exit(2);
			}
		}
	}

	private static boolean check(Settings settings) throws Exception {
		String problem = new Ollama(settings).problem();
		System.out.println(problem == null ? settings.model() + " is ready at " + settings.ollama() : problem);
		return problem == null;
	}

	private static void serve(Settings settings) throws Exception {
		Server server;
		try {
			server = new Server(settings, Duration.ofSeconds(30));
		} catch (BindException e) {
			System.err.println("cannot listen on " + settings.bind() + ":" + settings.port() + ": "
					+ e.getMessage() + ". Is the service already running?");
			System.exit(1);
			return;
		}
		server.start();
		Server.log("listening on http://" + settings.bind() + ":" + server.port());
		if (!check(settings)) {
			Server.log("jobs will wait until that is fixed");
		}
		Thread.currentThread().join();
	}

	/** The template is one Section with its lectern, or its middle, as the Town Hall. */
	private static void tryOne(Settings settings, Path file, Path pictures) throws Exception {
		Structure s = Structure.fromTemplate(Files.readString(file));
		int[] hall = {s.sizeX / 2, 1, s.sizeZ / 2};
		for (int y = 0; y < s.sizeY; y++) {
			for (int z = 0; z < s.sizeZ; z++) {
				for (int x = 0; x < s.sizeX; x++) {
					if (s.at(x, y, z).name().equals("lectern")) {
						hall = new int[] {x, y, z};
					}
				}
			}
		}
		long began = System.nanoTime();
		JsonObject answer = new Rater(new Ollama(settings)).review(new Rater.Town("hamlet",
				List.of(new Rater.Section(0, 0, s)), s, hall, null));
		JsonObject renders = answer.remove("renders").getAsJsonObject();
		if (pictures != null) {
			Files.createDirectories(pictures);
			Files.write(pictures.resolve("section.png"), Renderer.corner(s, 1, 1).png());
			for (String name : renders.keySet()) {
				Files.write(pictures.resolve(name + ".png"),
						Base64.getDecoder().decode(renders.get(name).getAsString()));
			}
		}
		int total = answer.getAsJsonObject("rubric").entrySet().stream()
				.mapToInt(e -> e.getValue().getAsInt()).sum();
		System.out.println(new GsonBuilder().setPrettyPrinting().create().toJson(answer));
		System.out.println("beauty " + total + " of 100, in "
				+ Duration.ofNanos(System.nanoTime() - began).toSeconds() + " s");
	}
}
