package ifybi.mod.reader;

import ifybi.mod.world.Emblem;
import ifybi.rules.world.Banner;
import ifybi.rules.world.Box;
import ifybi.rules.world.EntitySpot;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The server-thread half of the reader (ADR-0005), promoted from the M0 spike's
 * {@code LoadedReader}: copy the loaded chunks of a claim-sized box into packed
 * arrays and hand them to a worker.
 *
 * <p>Two passes over the same chunks, as the spike measured them. The first
 * reads the {@code MOTION_BLOCKING_NO_LEAVES} heightmap, which is both the
 * surface the Border walks (docs/mechanics/02) and what decides the y band:
 * eight below the lowest surface to eight above the highest. The second copies
 * the sections that band touches, in their packed form, plus the block-light
 * nibbles and the signs. The server thread never decodes a block; that is the
 * whole reason a Village claim costs half a millisecond and a naive per-block
 * read costs sixteen (docs/m0/chunk-reads.md).
 *
 * <p>{@link Copy} is plain data. {@link Copy#decode()} runs on the worker and
 * produces the {@link ifybi.rules.world.Snapshot} the rules see.
 *
 * <p>A chunk that {@code getChunkNow} cannot answer is not gone: it is very
 * likely sitting on disk, nobody having looked at it since the last time a
 * player stood nearby. {@link Copy#decode(ServerLevel)} fills each one in
 * from there through {@link UnloadedReader} before the rules ever see the
 * snapshot, which is what {@link ifybi.mod.dawn.DawnLoop} calls for the
 * dawn's own copy (docs/m2/integration-notes.md, "Phase three"). Only a
 * chunk nobody has ever generated stays absent.
 */
public final class SnapshotReader {

	/** How far above and below the surface the copied y band reaches. */
	public static final int BAND = 8;

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/reader");

	/**
	 * Test-only: chunks in this set are treated as though {@code getChunkNow}
	 * had returned null, even when they are actually loaded — how {@code
	 * aDawnReadsUnloadedChunksFromDisk} (M2GameTest) proves {@link
	 * Copy#decode(ServerLevel)} fills a missing chunk from disk with the same
	 * content the loaded copy would have given, without waiting for a real
	 * chunk to unload. Left {@code public} rather than package-private only
	 * because the GameTest that needs it lives in {@code ifybi.mod.gametest},
	 * a different package from this reader; nothing in production code calls
	 * it. Call with an empty set to clear it.
	 */
	private static volatile Set<ChunkPos> forcedMissing = Set.of();

	/**
	 * One {@link UnloadedReader} per level, reused across dawns rather than
	 * built fresh in every {@link Copy#decode(ServerLevel)} call: a Claim's
	 * search box commonly reaches past its own Claim into ground nobody has
	 * generated, and a fresh reader would re-read that same never-generated
	 * periphery from disk every single dawn instead of answering the second
	 * and later ones from {@link UnloadedReader}'s own 256-entry LRU, exactly
	 * the repeat-read cost its own javadoc says the cache exists to avoid.
	 * {@link java.util.WeakHashMap} so a level that unloads (a GameTest
	 * server shutting down) does not pin its reader forever.
	 */
	private static final java.util.Map<ServerLevel, UnloadedReader> UNLOADED_READERS =
			new java.util.WeakHashMap<>();

	private SnapshotReader() {
	}

	/** Package-visible: {@link WorldFieldReader} shares the same per-level cache. */
	static UnloadedReader unloadedReaderFor(ServerLevel level) {
		synchronized (UNLOADED_READERS) {
			return UNLOADED_READERS.computeIfAbsent(level, UnloadedReader::new);
		}
	}

	/** See {@link #forcedMissing}. */
	public static void forceMissing(Set<ChunkPos> positions) {
		forcedMissing = positions == null ? Set.of() : Set.copyOf(positions);
	}

	/** What the server thread hands to the worker. No Minecraft object inside. */
	public record Copy(
			Box bounds,
			int chunkMinX,
			int chunkMinZ,
			int chunkCountX,
			int chunkCountZ,
			ChunkCopy[] chunks,
			BlockCatalog catalog,
			List<Sign> signs,
			List<Banner> banners,
			List<EntitySpot> entities,
			long changeHash,
			int missingChunks,
			int bytes) {

		/**
		 * Worker thread: wrap the packed arrays as the Snapshot the rules read.
		 * A chunk the server thread could not reach stays absent — its columns
		 * read as {@code NO_SURFACE}/{@code Block.OUTSIDE} — which is the bug
		 * {@link #decode(ServerLevel)} fixes for the dawn's own copy.
		 */
		public WorldSnapshot decode() {
			return new WorldSnapshot(bounds, chunkMinX, chunkMinZ, chunkCountX, chunkCountZ,
					chunks, catalog, signs, banners, entities, changeHash, missingChunks);
		}

		/**
		 * Worker thread: like {@link #decode()}, but first fills every chunk the
		 * server thread could not reach from disk, through {@link
		 * UnloadedReader}, which already decodes a saved chunk's sections, block
		 * light and heightmap into the same {@link SectionCopy}/{@link ChunkCopy}
		 * form a loaded chunk's copy uses. A chunk nobody has ever generated
		 * comes back empty from disk too and stays absent, reading as {@link
		 * ifybi.rules.world.Block#OUTSIDE} exactly as {@link #decode()} leaves
		 * it.
		 *
		 * <p>The change hash is recomputed here, over every chunk's decoded
		 * blocks rather than the raw packed bytes {@link #decode()} hashes,
		 * because a saved chunk's NBT and a live chunk's network form are not
		 * always byte-identical for the same content — disk always repacks to
		 * the minimal bit width for its palette, while a live container can
		 * stay inflated by its own history of growth. Hashing the packed bytes
		 * would make a town look "changed" by nothing more than which chunks
		 * happened to be loaded when the dawn ran, which is the other half of
		 * the bug this method fixes: the hash must read the same whether a
		 * chunk's content came from memory or from disk. Decoding every block
		 * in the box for the hash costs about what the worker's own full decode
		 * already costs (docs/m0/chunk-reads.md, "decode every block in the 144
		 * box": 1.7 ms), once a dawn, not on the server thread.
		 */
		public WorldSnapshot decode(ServerLevel level) {
			ChunkCopy[] filled = chunks.clone();
			int minSectionY = bounds.minY() >> 4;
			int sectionCount = (bounds.maxY() >> 4) - minSectionY + 1;
			UnloadedReader unloaded = unloadedReaderFor(level);
			int diskFilled = 0;
			for (int cz = 0; cz < chunkCountZ; cz++) {
				for (int cx = 0; cx < chunkCountX; cx++) {
					int i = cz * chunkCountX + cx;
					if (filled[i] != null) {
						continue;
					}
					Optional<UnloadedReader.ChunkColumns> disk =
							unloaded.read(new ChunkPos(chunkMinX + cx, chunkMinZ + cz));
					if (disk.isEmpty()) {
						continue; // never generated: stays absent, reads as OUTSIDE
					}
					UnloadedReader.ChunkColumns cc = disk.get();
					SectionCopy[] sections = new SectionCopy[sectionCount];
					for (int s = 0; s < sectionCount; s++) {
						sections[s] = cc.sectionAt(minSectionY + s);
					}
					filled[i] = new ChunkCopy(chunkMinX + cx, chunkMinZ + cz, minSectionY, sections,
							cc.surfaceArray());
					diskFilled++;
				}
			}
			long hash = contentHash(filled, minSectionY, sectionCount);
			LOG.debug("dawn snapshot at chunk {},{}: {} chunk(s) missing, {} filled from disk, "
							+ "{} never generated", chunkMinX, chunkMinZ, missingChunks, diskFilled,
					missingChunks - diskFilled);
			return new WorldSnapshot(bounds, chunkMinX, chunkMinZ, chunkCountX, chunkCountZ,
					filled, catalog, signs, banners, entities, hash, missingChunks - diskFilled);
		}

		/**
		 * FNV-1a over every block state id in the band, loaded chunks and
		 * disk-filled chunks alike — see {@link #decode(ServerLevel)} for why
		 * this cannot be the packed-byte hash {@link SectionCopy#hash} computes.
		 * A null section (outside the band, or nothing saved there) decodes as
		 * {@link BlockView#UNKNOWN}, the same sentinel either source gives it.
		 */
		private static long contentHash(ChunkCopy[] chunks, int minSectionY, int sectionCount) {
			long hash = 0xcbf29ce484222325L;
			for (ChunkCopy chunk : chunks) {
				if (chunk == null) {
					continue;
				}
				for (int s = 0; s < sectionCount; s++) {
					int baseY = (minSectionY + s) << 4;
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								int id = chunk.stateId(x, baseY + y, z);
								hash = (hash ^ id) * 0x100000001b3L;
							}
						}
					}
				}
			}
			return hash;
		}
	}

	/**
	 * Copy the square of {@code side} columns centred on {@code (centreX, centreZ)}.
	 * Must run on the server thread. Chunks that are not loaded are left out and
	 * counted; their columns read back as {@code NO_SURFACE}, which the Border
	 * rule treats as outside because a seal cannot be proved across ground
	 * nobody has read.
	 */
	public static Copy copy(ServerLevel level, int centreX, int centreZ, int side) {
		return copy(level, centreX, centreZ, side, Integer.MAX_VALUE);
	}

	/**
	 * The same copy, reaching at least down to {@code floorY}.
	 *
	 * <p>The ordinary band is scoped to the surface — {@link #BAND} below the
	 * lowest surface in the box to {@code BAND} above the highest — because
	 * every check but one is about ground people walk on. The one is a mine: a
	 * shaft descends tens of levels and its field is a band of rock around a
	 * depth line further down still (docs/mechanics/13-mines.md, "The shaft is
	 * a road", "The field"), all of it far below a surface band, and all of it
	 * read through this same snapshot — {@code ShaftRules} takes a {@link
	 * ifybi.rules.world.Snapshot} and {@link WorldFieldReader} answers from one
	 * for every column inside its bounds. Read through a surface-only band, a
	 * shaft twenty levels down is {@link ifybi.rules.world.Block#OUTSIDE} at
	 * every step and its field holds no rock at all, so the mine never
	 * certifies and its survey reads "no rock surveyed here". A town holding a
	 * mine Plot therefore copies its chunks' full column height ({@link
	 * ifybi.mod.dawn.DawnLoop} passes {@code level.getMinY()}), which is
	 * cheaper than it sounds: {@link Packing#copy} takes a section's palette
	 * and packed words as they already are, an all-air section is a
	 * single-entry palette and no data at all, and only a town with a mine ever
	 * pays it.
	 */
	public static Copy copy(ServerLevel level, int centreX, int centreZ, int side, int floorY) {
		BlockCatalog catalog = BlockCatalog.get();
		// The same square Box.square makes, so a snapshot's bounds and the
		// Tier's search box are the same 21 columns and not 20.
		int half = side / 2;
		int minX = centreX - half;
		int maxX = centreX + side - 1 - half;
		int minZ = centreZ - half;
		int maxZ = centreZ + side - 1 - half;
		int chunkMinX = minX >> 4;
		int chunkMinZ = minZ >> 4;
		int countX = (maxX >> 4) - chunkMinX + 1;
		int countZ = (maxZ >> 4) - chunkMinZ + 1;

		int levelMinY = level.getMinY();
		int hmBits = Packing.heightmapBits(level.getHeight());

		LevelChunk[] live = new LevelChunk[countX * countZ];
		int[][] surfaces = new int[countX * countZ][];
		int missing = 0;
		int lowest = Integer.MAX_VALUE;
		int highest = Integer.MIN_VALUE;

		for (int cz = 0; cz < countZ; cz++) {
			for (int cx = 0; cx < countX; cx++) {
				int i = cz * countX + cx;
				LevelChunk chunk = level.getChunkSource().getChunkNow(chunkMinX + cx, chunkMinZ + cz);
				if (chunk != null && forcedMissing.contains(new ChunkPos(chunkMinX + cx, chunkMinZ + cz))) {
					chunk = null; // test-only: see forceMissing
				}
				if (chunk == null) {
					missing++;
					continue;
				}
				live[i] = chunk;
				Heightmap heightmap =
						chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES);
				int[] surface = Packing.unpackHeightmap(heightmap.getRawData(), hmBits, levelMinY);
				surfaces[i] = surface;
				for (int value : surface) {
					if (value == BlockView.UNKNOWN) {
						continue;
					}
					lowest = Math.min(lowest, value);
					highest = Math.max(highest, value);
				}
			}
		}
		if (lowest == Integer.MAX_VALUE) {
			// Nothing readable in the box at all.
			Box empty = new Box(minX, levelMinY, minZ, maxX, levelMinY, maxZ);
			return new Copy(empty, chunkMinX, chunkMinZ, countX, countZ,
					new ChunkCopy[countX * countZ], catalog, List.of(), List.of(), List.of(), 0,
					missing, 0);
		}

		int bandMinY = Math.max(level.getMinY(), lowest - BAND);
		if (floorY != Integer.MAX_VALUE) {
			bandMinY = Math.max(level.getMinY(), Math.min(bandMinY, floorY));
		}
		int bandMaxY = Math.min(level.getMaxY(), highest + BAND);
		int minSectionY = bandMinY >> 4;
		int sectionCount = (bandMaxY >> 4) - minSectionY + 1;

		FriendlyByteBuf buf = Packing.scratch();
		ChunkCopy[] copies = new ChunkCopy[countX * countZ];
		List<Sign> signs = new ArrayList<>();
		List<Banner> banners = new ArrayList<>();
		long hash = 0xcbf29ce484222325L;
		int bytes = 0;

		for (int cz = 0; cz < countZ; cz++) {
			for (int cx = 0; cx < countX; cx++) {
				int i = cz * countX + cx;
				LevelChunk chunk = live[i];
				if (chunk == null) {
					continue;
				}
				SectionCopy[] sections = new SectionCopy[sectionCount];
				for (int s = 0; s < sectionCount; s++) {
					int sectionY = minSectionY + s;
					int index = level.getSectionIndexFromSectionY(sectionY);
					if (index < 0 || index >= chunk.getSections().length) {
						continue;
					}
					LevelChunkSection section = chunk.getSection(index);
					DataLayer layer = level.getLightEngine()
							.getLayerListener(LightLayer.BLOCK)
							.getDataLayerData(SectionPos.of(chunk.getPos(), sectionY));
					byte[] light = layer == null || layer.isEmpty() ? null : layer.getData().clone();
					sections[s] = Packing.copy(section.getStates(), buf, light);
					bytes += sections[s].bytes();
					// The change hash of docs/mechanics/02: FNV-1a over the words
					// the copy has just touched, not over decoded blocks.
					hash = sections[s].hash(hash);
				}
				copies[i] = new ChunkCopy(chunkMinX + cx, chunkMinZ + cz, minSectionY, sections,
						surfaces[i]);
				bytes += 256 * 4;
				collectSigns(level, chunk, minX, minZ, maxX, maxZ, bandMinY, bandMaxY, signs);
				collectBanners(chunk, minX, minZ, maxX, maxZ, bandMinY, bandMaxY, banners);
			}
		}

		Box bounds = new Box(minX, bandMinY, minZ, maxX, bandMaxY, maxZ);
		return new Copy(bounds, chunkMinX, chunkMinZ, countX, countZ, copies, catalog,
				List.copyOf(signs), List.copyOf(banners), entities(level, bounds), hash, missing,
				bytes);
	}

	/**
	 * The entities inside the copied box, as the {@link EntitySpot}s of the
	 * Snapshot contract: the furnishings that are not blocks — paintings, item
	 * frames, armour stands — and the yard animals a Butcher or a Shepherd is
	 * counted on (docs/mechanics/03-structures.md, "Grade" and "The work area").
	 * Server thread, like the signs, and for the same reason: an entity list is
	 * not safe to touch off it.
	 *
	 * <p>Only the kinds a checklist asks about are copied, and the block position
	 * is the floor of the entity's coordinates, which is all any check reads. A
	 * claim full of chickens is a few hundred records; a claim full of arrows,
	 * dropped items and Puppets would be thousands and none of it is read.
	 */
	private static List<EntitySpot> entities(ServerLevel level, Box bounds) {
		AABB box = new AABB(bounds.minX(), bounds.minY(), bounds.minZ(),
				bounds.maxX() + 1.0, bounds.maxY() + 1.0, bounds.maxZ() + 1.0);
		List<EntitySpot> out = new ArrayList<>();
		for (Entity entity : level.getEntities((Entity) null, box, SnapshotReader::counted)) {
			String kind = kind(entity.getType());
			if (kind != null) {
				out.add(new EntitySpot(kind, pos(entity.blockPosition())));
			}
		}
		return List.copyOf(out);
	}

	/** The contract's kind for an entity type, or null for one the rules never read. */
	private static String kind(EntityType<?> type) {
		if (type == EntityType.PAINTING) {
			return EntitySpot.PAINTING;
		}
		if (type == EntityType.ITEM_FRAME) {
			return EntitySpot.ITEM_FRAME;
		}
		if (type == EntityType.GLOW_ITEM_FRAME) {
			return EntitySpot.GLOW_ITEM_FRAME;
		}
		if (type == EntityType.ARMOR_STAND) {
			return EntitySpot.ARMOR_STAND;
		}
		// A mooshroom is a cow with a hat on: 03 counts it among the Butcher's.
		if (type == EntityType.COW || type == EntityType.MOOSHROOM) {
			return EntitySpot.COW;
		}
		if (type == EntityType.PIG) {
			return EntitySpot.PIG;
		}
		if (type == EntityType.CHICKEN) {
			return EntitySpot.CHICKEN;
		}
		if (type == EntityType.RABBIT) {
			return EntitySpot.RABBIT;
		}
		if (type == EntityType.SHEEP) {
			return EntitySpot.SHEEP;
		}
		return null;
	}

	private static boolean counted(Entity entity) {
		EntityType<?> type = entity.getType();
		return type == EntityType.PAINTING || type == EntityType.ITEM_FRAME
				|| type == EntityType.GLOW_ITEM_FRAME || type == EntityType.ARMOR_STAND
				|| type == EntityType.COW || type == EntityType.PIG
				|| type == EntityType.CHICKEN || type == EntityType.RABBIT
				|| type == EntityType.MOOSHROOM || type == EntityType.SHEEP;
	}

	/**
	 * Every sign in the box, with the block it is on and the door it stands
	 * beside. Signs are block entities, so they are copied whole rather than
	 * decoded from the packed sections; there are a handful of them in a claim.
	 */
	private static void collectSigns(ServerLevel level, LevelChunk chunk, int minX, int minZ,
			int maxX, int maxZ, int minY, int maxY, List<Sign> out) {
		for (BlockEntity be : chunk.getBlockEntities().values()) {
			if (!(be instanceof SignBlockEntity sign)) {
				continue;
			}
			BlockPos pos = be.getBlockPos();
			if (pos.getX() < minX || pos.getX() > maxX || pos.getZ() < minZ || pos.getZ() > maxZ
					|| pos.getY() < minY || pos.getY() > maxY) {
				continue;
			}
			out.add(read(level, sign, pos));
		}
	}

	/**
	 * Every banner in the box, standing or hanging, with its emblem key ({@link
	 * Emblem#key(BannerBlockEntity)}): a town's flags are the banners among
	 * these whose emblem is the town's own (docs/mechanics/02, "Flags").
	 * Banners are block entities, like signs, so they are copied whole rather
	 * than decoded from the packed sections.
	 */
	private static void collectBanners(LevelChunk chunk, int minX, int minZ, int maxX, int maxZ,
			int minY, int maxY, List<Banner> out) {
		for (BlockEntity be : chunk.getBlockEntities().values()) {
			if (!(be instanceof BannerBlockEntity banner)) {
				continue;
			}
			BlockPos pos = be.getBlockPos();
			if (pos.getX() < minX || pos.getX() > maxX || pos.getZ() < minZ || pos.getZ() > maxZ
					|| pos.getY() < minY || pos.getY() > maxY) {
				continue;
			}
			out.add(new Banner(pos(pos), Emblem.key(banner)));
		}
	}

	/** One sign, as plain strings. Server thread: {@code Component#getString} is not off-thread work. */
	public static Sign read(ServerLevel level, SignBlockEntity sign, BlockPos pos) {
		List<String> lines = new ArrayList<>(4);
		for (net.minecraft.network.chat.Component line : sign.getFrontText().getMessages(false)) {
			lines.add(unquote(line == null ? "" : line.getString()));
		}
		while (lines.size() < 4) {
			lines.add("");
		}
		BlockPos attached = attachedTo(level, pos);
		BlockPos door = adjacentDoor(level, pos);
		return new Sign(pos(pos), lines, pos(attached), door == null ? null : pos(door));
	}

	/**
	 * Strips the stored NBT's own JSON quoting a sign placed by a {@link
	 * net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate}
	 * carries around its text — {@code /ifybi debug stamp} builds every debug
	 * town this way, and without this a stamped town's own {@code [House]}/
	 * {@code [Work]} signs read {@code "\"[House]\""}, never matching {@link
	 * ifybi.rules.world.Sign#isPlot()}. {@code ifybi.mod.world.PlotSigns#line}
	 * strips the identical quoting for sign validation at placement time
	 * (docs/m1/integration-notes.md); this is the same fix for the geometry
	 * reader's own sign list, which a stamped town's every dawn depends on to
	 * find {@code Doors.entryDoorBlocks} at all — a gap invisible until a town
	 * held more than one Plot sharing one street (docs/m2/ui-notes.md, "A
	 * blocking defect found").
	 */
	private static String unquote(String text) {
		text = text.trim();
		if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
			text = text.substring(1, text.length() - 1).trim();
		}
		return text;
	}

	/** The block a sign is on: behind a wall sign, below a standing one. */
	public static BlockPos attachedTo(ServerLevel level, BlockPos signPos) {
		BlockState state = level.getBlockState(signPos);
		if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			return signPos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING)
					.getOpposite());
		}
		return signPos.below();
	}

	/**
	 * The entry door a {@code [House]} sign marks: the nearest door or trapdoor
	 * orthogonally beside the sign, or one block below it, since a sign sits at
	 * head height beside a door whose lower half is a block down.
	 */
	public static BlockPos adjacentDoor(ServerLevel level, BlockPos signPos) {
		BlockCatalog catalog = BlockCatalog.get();
		for (int dy = 0; dy >= -1; dy--) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos at = signPos.relative(d).above(dy);
				BlockState state = level.getBlockState(at);
				ifybi.rules.world.Block b =
						catalog.of(net.minecraft.world.level.block.Block.getId(state));
				if (b.door() || b.trapdoor()) {
					return at;
				}
			}
		}
		return null;
	}

	public static Pos pos(BlockPos p) {
		return new Pos(p.getX(), p.getY(), p.getZ());
	}

	public static BlockPos blockPos(Pos p) {
		return new BlockPos(p.x(), p.y(), p.z());
	}
}
