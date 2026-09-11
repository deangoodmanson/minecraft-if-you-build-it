package ifybi.mod.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Where a Town lives on disk.
 *
 * <p>The M0 spike proved world-attached saved data is the right home and found
 * one gap: vanilla writes saved data <b>in place</b>, so a crash inside the
 * 67-111 ms of {@code NbtIo.writeCompressed} truncates the file, and a
 * truncated Town is a disaster rather than a reset
 * (docs/m0/saved-data.md, "What was not proved, and one risk"). This store
 * therefore writes each Town itself, to a temporary file that is then renamed
 * over the old one, which the filesystem does atomically; a crash mid-write
 * leaves the previous Town intact and loses only the change being written.
 *
 * <p>The costs the spike measured are kept: the server thread pays only the
 * encode, about 200 µs for a City-sized record, and the gzip and the write go
 * to the io pool. One file per town, so a write is proportional to the town
 * that changed and not to how many towns the server has.
 *
 * <p>Files are {@code <world>/data/ifybi/town-<uuid>.dat} and, for the Player
 * membership index of docs/02-domain-model.md, {@code players.dat}.
 */
public final class TownStore {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/state");

	/** Bumped when the shape of a Town file changes; migrated on read. */
	public static final int SCHEMA = 1;

	private static final String PREFIX = "town-";
	private static final String SUFFIX = ".dat";
	private static final String PLAYERS = "players.dat";
	private static final String SERVER_ID = "server.dat";

	private TownStore() {
	}

	public static Path directory(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("ifybi");
	}

	// ---- reading --------------------------------------------------------

	/**
	 * Every Town on disk. Called from {@code ServerWorldEvents.LOAD}, which the
	 * spike measured as firing before the server's first tick of the level, so
	 * nothing has to go looking for a Town later.
	 */
	public static List<TownState> loadAll(MinecraftServer server) {
		Path dir = directory(server);
		List<TownState> out = new ArrayList<>();
		if (!Files.isDirectory(dir)) {
			return out;
		}
		try (Stream<Path> files = Files.list(dir)) {
			for (Path file : files.toList()) {
				String name = file.getFileName().toString();
				if (!name.startsWith(PREFIX) || !name.endsWith(SUFFIX)) {
					continue;
				}
				TownState state = read(file);
				if (state != null) {
					out.add(state);
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Cannot list " + dir, e);
		}
		return out;
	}

	private static TownState read(Path file) {
		try {
			CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
			int schema = tag.getIntOr("schema", 0);
			if (schema > SCHEMA) {
				LOG.error("{} was written by a newer If You Build It (schema {}); not loading it",
						file.getFileName(), schema);
				return null;
			}
			Tag body = tag.get("town");
			if (body == null) {
				LOG.error("{} has no town in it; not loading it", file.getFileName());
				return null;
			}
			return TownState.CODEC.parse(NbtOps.INSTANCE, body).getOrThrow();
		} catch (Exception e) {
			// A Town that will not parse must be loud, not silently absent.
			LOG.error("Cannot read the Town in {}: {}", file, e.toString());
			return null;
		}
	}

	// ---- writing --------------------------------------------------------

	/**
	 * Encode on the calling (server) thread, gzip and write on the io pool. The
	 * spike's numbers: 8-34 µs to encode a City-sized record, 67-111 ms to write
	 * it. Never block the server thread on the second number.
	 */
	public static void save(MinecraftServer server, TownState state) {
		CompoundTag tag = encode(state);
		Path dir = directory(server);
		Path target = dir.resolve(PREFIX + state.id + SUFFIX);
		net.minecraft.Util.ioPool().execute(() -> writeAtomically(dir, target, tag));
	}

	/** The same, on this thread. Shutdown only. */
	public static void saveNow(MinecraftServer server, TownState state) {
		Path dir = directory(server);
		writeAtomically(dir, dir.resolve(PREFIX + state.id + SUFFIX), encode(state));
	}

	public static CompoundTag encode(TownState state) {
		Tag body = TownState.CODEC.encodeStart(NbtOps.INSTANCE, state).getOrThrow();
		CompoundTag tag = new CompoundTag();
		tag.putInt("schema", SCHEMA);
		tag.put("town", body);
		return tag;
	}

	public static void delete(MinecraftServer server, UUID id) {
		Path file = directory(server).resolve(PREFIX + id + SUFFIX);
		net.minecraft.Util.ioPool().execute(() -> {
			try {
				Files.deleteIfExists(file);
			} catch (IOException e) {
				LOG.error("Cannot delete {}: {}", file, e.toString());
			}
		});
	}

	/**
	 * Write by temporary file and rename, which is the whole point of this class
	 * (docs/m0/saved-data.md). {@code ATOMIC_MOVE} is what makes the swap
	 * indivisible; a filesystem that refuses it falls back to a plain replace
	 * with a warning, because a rename that is merely fast is still far better
	 * than writing over a live Town.
	 */
	private static void writeAtomically(Path dir, Path target, CompoundTag tag) {
		try {
			Files.createDirectories(dir);
			Path temp = Files.createTempFile(dir, target.getFileName().toString(), ".tmp");
			try {
				NbtIo.writeCompressed(tag, temp);
				try {
					Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE,
							StandardCopyOption.REPLACE_EXISTING);
				} catch (AtomicMoveNotSupportedException e) {
					LOG.warn("{} does not support atomic renames; a crash mid-write can still "
							+ "truncate a Town", dir);
					Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
				}
			} finally {
				Files.deleteIfExists(temp);
			}
		} catch (IOException e) {
			LOG.error("Cannot write {}: {}", target, e.toString());
		}
	}

	// ---- the Player membership index ------------------------------------

	/**
	 * docs/02-domain-model.md: the Server holds a Player index and no balances.
	 * It is derivable from the Town files, and is rebuilt from them when it is
	 * missing, but it is written so that the "how many towns is this player in"
	 * cap can be answered without decoding every Town.
	 */
	public record PlayerIndex(Map<UUID, List<UUID>> townsByPlayer) {

		public static final Codec<PlayerIndex> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, UUIDUtil.CODEC.listOf())
						.fieldOf("towns").forGetter(PlayerIndex::townsByPlayer))
				.apply(i, PlayerIndex::new));
	}

	public static PlayerIndex loadIndex(MinecraftServer server, List<TownState> towns) {
		Path file = directory(server).resolve(PLAYERS);
		if (Files.isRegularFile(file)) {
			try {
				CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
				return PlayerIndex.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
			} catch (Exception e) {
				LOG.warn("Cannot read the Player index; rebuilding it from the Towns: {}",
						e.toString());
			}
		}
		return rebuildIndex(towns);
	}

	public static PlayerIndex rebuildIndex(List<TownState> towns) {
		Map<UUID, List<UUID>> out = new LinkedHashMap<>();
		for (TownState town : towns) {
			for (UUID player : town.everyMember()) {
				out.computeIfAbsent(player, p -> new ArrayList<>()).add(town.id);
			}
		}
		return new PlayerIndex(out);
	}

	public static void saveIndex(MinecraftServer server, PlayerIndex index) {
		Tag body = PlayerIndex.CODEC.encodeStart(NbtOps.INSTANCE, index).getOrThrow();
		if (!(body instanceof CompoundTag tag)) {
			return;
		}
		Path dir = directory(server);
		net.minecraft.Util.ioPool().execute(() -> writeAtomically(dir, dir.resolve(PLAYERS), tag));
	}

	// ---- the server's own id (docs/06-rating-service.md, "server") ------

	/**
	 * The UUID this server sends as {@code server} in every rating-service
	 * request: generated once, on first use, and persisted beside the Towns so
	 * every Review and Appraisal on this server carries the same id (06, "A
	 * Review's metadata.json carries the town id" — {@code server} is this
	 * id's counterpart, one per server rather than one per town). A fresh id
	 * is written and returned if the file is missing or will not parse, which
	 * only costs the service its cross-town caching for one server, never a
	 * crash.
	 */
	public static UUID loadOrCreateServerId(MinecraftServer server) {
		Path file = directory(server).resolve(SERVER_ID);
		if (Files.isRegularFile(file)) {
			try {
				CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
				return UUIDUtil.CODEC.parse(NbtOps.INSTANCE, tag.get("id")).getOrThrow();
			} catch (Exception e) {
				LOG.warn("Cannot read {}; a new server id is generated: {}", SERVER_ID,
						e.toString());
			}
		}
		UUID id = UUID.randomUUID();
		Tag body = UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, id).getOrThrow();
		CompoundTag tag = new CompoundTag();
		tag.put("id", body);
		Path dir = directory(server);
		writeAtomically(dir, file, tag);
		return id;
	}
}
