package ifybi.mod.state;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Block changes queued until their chunk next loads: the ore-to-stone swap of
 * docs/mechanics/13, where a mine sweeps rock nobody has loaded and the product
 * must not be mineable a second time.
 *
 * <p>The target is recorded by resource location, not by block state id,
 * because state ids are an implementation detail that moves between Minecraft
 * releases and this queue can outlive one. The <em>source</em> is not
 * recorded at all: {@link SwapApplier} validates a queued swap by asking
 * whether the block still there is rock and still carries a product — "a
 * player who already mined this ore gets no free stone" (ADR-0005) without
 * needing to remember which of a product's two ids (regular or deepslate)
 * was found at that position when the sweep ran.
 *
 * <p>Registered from {@code WorldModule.register()}: {@link
 * ifybi.mod.dawn.EffectApplier} enqueues a swap here when the sweep's own
 * {@code Effect.SwapBlocks} names a chunk that is not loaded right now, and
 * applies it immediately, the same way, when the chunk already is.
 */
public final class PendingSwaps extends SavedData {
	public static final String ID = "ifybi_pending_swaps";

	/** @param to the block this position becomes: {@code minecraft:stone} or {@code minecraft:deepslate} */
	public record Swap(long pos, String to) {
		public static final Codec<Swap> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.LONG.fieldOf("pos").forGetter(Swap::pos),
				Codec.STRING.fieldOf("to").forGetter(Swap::to))
				.apply(instance, Swap::new));
	}

	/** Chunk key to the swaps still owed in it. */
	public final Map<Long, List<Swap>> byChunk = new HashMap<>();
	/** How many swaps have been applied, ever. Proves "exactly once" across a restart. */
	public long applied;
	/** How many were dropped because the block was no longer the one recorded. */
	public long dropped;

	public PendingSwaps() {
	}

	private PendingSwaps(List<Swap> swaps, long applied, long dropped) {
		for (Swap swap : swaps) {
			add(swap);
		}
		this.applied = applied;
		this.dropped = dropped;
	}

	public static final Codec<PendingSwaps> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Swap.CODEC.listOf().fieldOf("swaps").forGetter(PendingSwaps::flatten),
			Codec.LONG.fieldOf("applied").forGetter(s -> s.applied),
			Codec.LONG.fieldOf("dropped").forGetter(s -> s.dropped))
			.apply(instance, PendingSwaps::new));

	public static final SavedDataType<PendingSwaps> TYPE =
			new SavedDataType<>(ID, PendingSwaps::new, CODEC, DataFixTypes.SAVED_DATA_MAP_DATA);

	public List<Swap> flatten() {
		List<Swap> all = new ArrayList<>();
		byChunk.values().forEach(all::addAll);
		return all;
	}

	public void add(Swap swap) {
		BlockPos pos = BlockPos.of(swap.pos());
		long key = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
		byChunk.computeIfAbsent(key, k -> new ArrayList<>()).add(swap);
	}

	public int pending() {
		int n = 0;
		for (List<Swap> list : byChunk.values()) {
			n += list.size();
		}
		return n;
	}

	public List<Swap> take(long chunkKey) {
		return byChunk.remove(chunkKey);
	}
}
