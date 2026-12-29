package ifybi.localrating;

import java.nio.file.Path;
import java.util.Map;

/**
 * Everything a server owner can set, from environment variables
 * (docs/local-rating.md lists them).
 *
 * @param ollama the Ollama server, such as {@code http://my-gpu-box:11434}
 * @param model  an Ollama model that can read images
 * @param key    when not empty, what {@code [rating] key} must be
 * @param data   where answers and unfinished jobs are kept
 */
record Settings(String ollama, String model, String bind, int port, String key, Path data) {

	static Settings from(Map<String, String> env) {
		String ollama = env.getOrDefault("LOCAL_RATING_OLLAMA", "http://127.0.0.1:11434");
		while (ollama.endsWith("/")) {
			ollama = ollama.substring(0, ollama.length() - 1);
		}
		return new Settings(ollama, env.getOrDefault("LOCAL_RATING_MODEL", "gemma4:12b"),
				env.getOrDefault("LOCAL_RATING_BIND", "127.0.0.1"),
				Integer.parseInt(env.getOrDefault("LOCAL_RATING_PORT", "8470")),
				env.getOrDefault("LOCAL_RATING_KEY", ""),
				Path.of(env.getOrDefault("LOCAL_RATING_DATA", "run")));
	}
}
