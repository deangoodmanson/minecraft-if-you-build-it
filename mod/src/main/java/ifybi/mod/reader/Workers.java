package ifybi.mod.reader;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;

/**
 * The one worker the rules run on, and the queue that brings their answers back
 * to the server thread (ADR-0005).
 *
 * <p>Rules never touch the world, so the worker only ever holds a
 * {@link ifybi.rules.world.Snapshot} and plain records; and every Effect they
 * return is applied by the server thread on a later tick, where it can be
 * validated against the live world before it is written.
 */
public final class Workers {

	private static final ExecutorService WORKER =
			Executors.newSingleThreadExecutor(r -> {
				Thread t = new Thread(r, "ifybi-worker");
				t.setDaemon(true);
				return t;
			});

	private static final Queue<Runnable> NEXT_TICK = new ArrayDeque<>();

	private Workers() {
	}

	/** Registered once from the entrypoint. */
	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> drain());
	}

	/** Run {@code work} off the server thread. */
	public static <T> CompletableFuture<T> run(Supplier<T> work) {
		return CompletableFuture.supplyAsync(work, WORKER);
	}

	/**
	 * Run {@code work} off the server thread and hand the result to
	 * {@code then} on the server thread, on the next tick.
	 */
	public static <T> void runThen(Supplier<T> work, Consumer<T> then) {
		run(work).whenComplete((value, error) -> onNextTick(() -> {
			if (error != null) {
				throw new IllegalStateException("ifybi worker failed", error);
			}
			then.accept(value);
		}));
	}

	/** Queue a job for the server thread's next tick end. */
	public static void onNextTick(Runnable job) {
		synchronized (NEXT_TICK) {
			NEXT_TICK.add(job);
		}
	}

	/** Server thread only; called from the tick handler and by GameTests. */
	public static void drain() {
		while (true) {
			Runnable job;
			synchronized (NEXT_TICK) {
				job = NEXT_TICK.poll();
			}
			if (job == null) {
				return;
			}
			job.run();
		}
	}

	/** For a GameTest or a shutdown: wait for the worker to go quiet. */
	public static void awaitQuiet(MinecraftServer server) {
		CompletableFuture<Void> done = CompletableFuture.runAsync(() -> {
		}, WORKER);
		done.join();
		drain();
	}
}
