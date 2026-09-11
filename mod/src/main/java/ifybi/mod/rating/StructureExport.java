package ifybi.mod.rating;

import ifybi.mod.reader.WorldSnapshot;
import ifybi.rules.world.Box;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * A gzipped vanilla structure NBT of one {@link Box} of a {@link WorldSnapshot}
 * (docs/06-rating-service.md, "Export"; docs/m4/render-spike.md, "Ambiguities
 * resolved" 1). Pure data: nothing here touches a live world, a chunk, or an
 * entity — only the frozen block-state registry every {@link BlockCatalog}
 * lookup already reads off-thread, so this is as safe on the dawn's worker
 * thread as the rest of ADR-0005's split.
 *
 * <p>The format matches
 * {@code net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate#save}
 * byte for byte in shape (confirmed by disassembling it: {@code size}, a single
 * {@code palette} of {@code NbtUtils.writeBlockState} compounds, {@code blocks}
 * of {@code {pos, state}} compounds, an empty {@code entities} list, and
 * {@code DataVersion}), written by hand here rather than by reflecting into
 * that class's private fields, since the mod never has a live {@code Level} to
 * hand it.
 *
 * <p>Uses {@code ifybi.mod.reader.BlockCatalog}'s own state-id space
 * indirectly: {@link WorldSnapshot#stateId} hands back the same id vanilla's
 * own {@code Block#getId}/{@code Block#stateById} use, so the exact
 * {@code BlockState} — and with it every property the renderer needs
 * ({@code facing}, {@code half}, {@code shape}, {@code type}, {@code age},
 * {@code open}, {@code hinge}, {@code rotation}, {@code axis}) — is recovered
 * with no new catalogue of our own.
 *
 * <ul>
 * <li><b>Air is omitted</b> from {@code blocks} (06, "Export"): every position
 * not listed decodes as air on the service side, which is why palette index 0
 * is always {@code minecraft:air} even though nothing points at it — the
 * service's own {@code Structure} decoder (docs/m4/render-spike.md)
 * initialises a dense array to 0 and never visits an un-listed cell, so index
 * 0 must mean air for that convention to hold regardless of what this export
 * actually contains.</li>
 * <li><b>Positions outside the snapshot are omitted</b>, the same as air: a
 * position {@link WorldSnapshot#stateId} does not know about is silently
 * skipped rather than exported as an arbitrary block.</li>
 * <li><b>Block entities carry no payload.</b> A sign is exported as a blank
 * sign and a chest as an empty chest because only the block's {@code Name}
 * and {@code Properties} are written, never an {@code nbt} compound — which is
 * simply achieved by never writing one, no per-block-entity-type logic
 * needed.</li>
 * </ul>
 */
public final class StructureExport {

	private static final long FNV_OFFSET = 0xcbf29ce484222325L;
	private static final long FNV_PRIME = 0x100000001b3L;

	private StructureExport() {
	}

	/**
	 * The gzipped structure NBT of {@code box}, positions relative to its min
	 * corner. Coordinates are the snapshot's own (world) coordinates; the wire
	 * contract's {@code metadata} carries {@code box}'s absolute min corner
	 * separately so the service can re-derive an absolute position from a
	 * relative one.
	 */
	public static byte[] export(WorldSnapshot snap, Box box) {
		CompoundTag root = new CompoundTag();
		root.put("size", intList(box.sizeX(), box.sizeY(), box.sizeZ()));

		Map<BlockState, Integer> paletteIndex = new LinkedHashMap<>();
		ListTag paletteTag = new ListTag();
		BlockState air = Block.stateById(0);
		if (air == null || !air.isAir()) {
			air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
		}
		paletteIndex.put(air, 0);
		paletteTag.add(NbtUtils.writeBlockState(air));

		ListTag blocks = new ListTag();
		for (int y = box.minY(); y <= box.maxY(); y++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int x = box.minX(); x <= box.maxX(); x++) {
					int stateId = snap.stateId(x, y, z);
					if (stateId < 0) {
						continue;
					}
					BlockState state = Block.stateById(stateId);
					if (state == null || state.isAir()) {
						continue;
					}
					Integer index = paletteIndex.get(state);
					if (index == null) {
						index = paletteTag.size();
						paletteIndex.put(state, index);
						paletteTag.add(NbtUtils.writeBlockState(state));
					}
					CompoundTag entry = new CompoundTag();
					entry.put("pos", intList(x - box.minX(), y - box.minY(), z - box.minZ()));
					entry.putInt("state", index);
					blocks.add(entry);
				}
			}
		}

		root.put("palette", paletteTag);
		root.put("blocks", blocks);
		root.put("entities", new ListTag());
		NbtUtils.addCurrentDataVersion(root);

		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			NbtIo.writeCompressed(root, out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/**
	 * An FNV-1a hash over every non-air block in {@code box}, x then z then y,
	 * seeded with the box's own min corner so two identical boxes at different
	 * positions still hash differently — the same recipe
	 * {@code ifybi.rules.rating.SectionRules} uses for a Section, reimplemented
	 * here because that hash is {@code private} and rules code cannot be
	 * touched by this half of M4. Used for a House's {@code blockHash}: the
	 * wire contract's "the hash of the exported House box" (docs/06-rating-service.md,
	 * "Contract").
	 */
	public static long blockHash(WorldSnapshot snap, Box box) {
		long h = FNV_OFFSET;
		h = fnv1aInt(h, box.minX());
		h = fnv1aInt(h, box.minY());
		h = fnv1aInt(h, box.minZ());
		for (int x = box.minX(); x <= box.maxX(); x++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int y = box.minY(); y <= box.maxY(); y++) {
					int stateId = snap.stateId(x, y, z);
					BlockState state = stateId < 0 ? null : Block.stateById(stateId);
					String id = state == null ? "ifybi:outside"
							: net.minecraft.core.registries.BuiltInRegistries.BLOCK
									.getKey(state.getBlock()).toString();
					h = fnv1aString(h, id);
				}
			}
		}
		return h;
	}

	/**
	 * The compass-plain direction an entry door faces, read straight off the
	 * vanilla block state at {@code doorPos} (the door's lower half): one of
	 * {@code north}, {@code south}, {@code east}, {@code west}, falling back to
	 * {@code south} when the position holds no horizontal-facing block at all
	 * (a door somehow already gone by the time this runs). For the Appraisal
	 * metadata's {@code facing} field (docs/06-rating-service.md, "An
	 * Appraisal's carries... entry door position so the renderer knows the
	 * front").
	 */
	public static String doorFacing(WorldSnapshot snap, int x, int y, int z) {
		int stateId = snap.stateId(x, y, z);
		BlockState state = stateId < 0 ? null : Block.stateById(stateId);
		Direction facing = state != null && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
				? state.getValue(BlockStateProperties.HORIZONTAL_FACING)
				: Direction.SOUTH;
		return facing.getName();
	}

	private static ListTag intList(int... values) {
		ListTag list = new ListTag();
		for (int v : values) {
			list.add(IntTag.valueOf(v));
		}
		return list;
	}

	private static long fnv1aInt(long h, int v) {
		for (int shift = 24; shift >= 0; shift -= 8) {
			h = fnv1aByte(h, (byte) (v >>> shift));
		}
		return h;
	}

	private static long fnv1aString(long h, String s) {
		for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
			h = fnv1aByte(h, b);
		}
		return h;
	}

	private static long fnv1aByte(long h, byte b) {
		h ^= (b & 0xffL);
		h *= FNV_PRIME;
		return h;
	}
}
