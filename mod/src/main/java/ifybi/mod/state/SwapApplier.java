package ifybi.mod.state;

import ifybi.mod.reader.BlockCatalog;
import java.util.ArrayDeque;
import java.util.List;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Applies {@link PendingSwaps} when a chunk loads, exactly once, and applies a
 * fresh swap immediately when its chunk is already loaded
 * (docs/mechanics/13-mines.md, "The field").
 *
 * <p>Two things make the queued half exactly once. The chunk's swaps are
 * removed from the record <em>in the load event</em>, before anything is
 * written, so a second load of the same chunk finds nothing whether or not the
 * write succeeded. And the writes themselves happen on the next tick, not
 * inside the load event: calling {@code setBlock} while the chunk system is
 * still bringing the chunk to full status re-enters that system and hangs the
 * server thread. Deferring by a tick is also what ADR-0005 already asks of
 * every Effect (docs/m0/chunk-reads.md, "Queued block change on load").
 *
 * <p>The immediate half is nothing more than the same one-position check run
 * right away, from {@code EffectApplier}, on the server thread a tick after
 * the dawn decided the sweep — already off the chunk-load event, so there is
 * nothing to defer.
 */
public final class SwapApplier {
	private static final Logger LOGGER = LoggerFactory.getLogger("ifybi/swaps");

	private record Batch(ServerLevel level, ChunkPos pos, List<PendingSwaps.Swap> swaps) {
	}

	private static final ArrayDeque<Batch> DUE = new ArrayDeque<>();

	private SwapApplier() {
	}

	public static void register() {
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
			PendingSwaps swaps = level.getDataStorage().get(PendingSwaps.TYPE);
			if (swaps == null || swaps.byChunk.isEmpty()) {
				return;
			}
			ChunkPos pos = chunk.getPos();
			List<PendingSwaps.Swap> owed = swaps.take(ChunkPos.asLong(pos.x, pos.z));
			if (owed == null || owed.isEmpty()) {
				return;
			}
			// Claimed now, written next tick. Mark dirty so the claim itself is
			// what gets saved even if the write never happens.
			swaps.setDirty();
			DUE.add(new Batch(level, pos, owed));
		});

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			while (!DUE.isEmpty()) {
				Batch batch = DUE.poll();
				PendingSwaps swaps = batch.level().getDataStorage().get(PendingSwaps.TYPE);
				if (swaps == null) {
					continue;
				}
				for (PendingSwaps.Swap swap : batch.swaps()) {
					applyOne(batch.level(), BlockPos.of(swap.pos()), swap.to(), swaps);
				}
				swaps.setDirty();
				LOGGER.info("applied queued swaps on load of chunk {} (applied total {}, dropped "
								+ "{}, {} still pending)",
						batch.pos(), swaps.applied, swaps.dropped, swaps.pending());
			}
		});
	}

	/**
	 * Whether the chunk at this position is loaded right now, the test
	 * {@code EffectApplier} uses to decide immediate application over queuing
	 * (docs/mechanics/13-mines.md: "applying immediately for chunks already
	 * loaded").
	 */
	public static boolean chunkLoaded(ServerLevel level, BlockPos pos) {
		return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null;
	}

	/**
	 * One swap, validated against the live world and applied (ADR-0005): "a
	 * player who already mined this ore gets no free stone." The block that
	 * must still be there is not a specific recorded id — a sweep can find
	 * both a product's regular and deepslate variant in the same dawn — only
	 * that it is still rock and still carries a product at all; anything else
	 * (air, because a player broke it; some other block a player placed) is
	 * dropped, not swapped.
	 */
	public static void applyOne(ServerLevel level, BlockPos pos, String toBlockId,
			PendingSwaps swaps) {
		BlockState current = level.getBlockState(pos);
		ifybi.rules.world.Block b =
				BlockCatalog.get().of(net.minecraft.world.level.block.Block.getId(current));
		if (b.product() == null || !b.rock()) {
			swaps.dropped++;
			return;
		}
		net.minecraft.world.level.block.Block target =
				net.minecraft.core.registries.BuiltInRegistries.BLOCK
						.getValue(ResourceLocation.parse(toBlockId));
		if (target == null) {
			swaps.dropped++;
			return;
		}
		// Flag 2: send to clients, but run no block updates and no neighbour
		// ticks. This is a data correction, not a player action.
		level.setBlock(pos, target.defaultBlockState(), 2);
		swaps.applied++;
	}
}
