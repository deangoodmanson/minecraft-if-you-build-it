package ifybi.mod.state;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Every Town the server is running, in memory, and the Player membership index
 * beside them (docs/02-domain-model.md).
 *
 * <p>Loaded before the first tick from {@link TownStore}, saved on change and
 * at dawn. "On change" means {@link #markDirty}: the record is queued and the
 * queue is flushed at the end of the tick, so a dawn that touches a town twenty
 * times writes it once.
 */
public final class Towns {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/state");

	private static final Map<UUID, TownState> BY_ID = new LinkedHashMap<>();
	private static final Map<UUID, List<UUID>> BY_PLAYER = new LinkedHashMap<>();
	private static final Set<UUID> DIRTY = new LinkedHashSet<>();
	private static boolean indexDirty;

	private static MinecraftServer server;
	/** This server's own id for the rating service (docs/06-rating-service.md, "server"). */
	private static UUID serverId;

	private Towns() {
	}

	/** Registered once from the entrypoint. */
	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(Towns::load);
		ServerTickEvents.END_SERVER_TICK.register(s -> flush());
		ServerLifecycleEvents.SERVER_STOPPING.register(Towns::saveAllNow);
	}

	public static MinecraftServer server() {
		return server;
	}

	/** Generated once and persisted; see {@link TownStore#loadOrCreateServerId}. */
	public static UUID serverId() {
		return serverId;
	}

	static void load(MinecraftServer s) {
		server = s;
		serverId = TownStore.loadOrCreateServerId(s);
		BY_ID.clear();
		BY_PLAYER.clear();
		List<TownState> loaded = TownStore.loadAll(s);
		for (TownState town : loaded) {
			BY_ID.put(town.id, town);
		}
		// Copied into mutable lists on purpose: reindex() removes from them, and
		// the decoded index arrives as immutable lists. Without this a server
		// that restarts with any Player index at all throws
		// UnsupportedOperationException the next time a town is founded.
		TownStore.loadIndex(s, loaded).townsByPlayer()
				.forEach((player, towns) -> BY_PLAYER.put(player, new ArrayList<>(towns)));
		LOG.info("loaded {} town(s) and a Player index of {} entries", BY_ID.size(),
				BY_PLAYER.size());
	}

	/** For a GameTest, which starts with whatever the last test left behind. */
	public static void reset(MinecraftServer s) {
		server = s;
		serverId = TownStore.loadOrCreateServerId(s);
		BY_ID.clear();
		BY_PLAYER.clear();
		DIRTY.clear();
	}

	public static Collection<TownState> all() {
		return List.copyOf(BY_ID.values());
	}

	public static TownState get(UUID id) {
		return BY_ID.get(id);
	}

	public static void add(TownState town) {
		BY_ID.put(town.id, town);
		reindex(town);
		markDirty(town);
	}

	public static void remove(UUID id) {
		TownState town = BY_ID.remove(id);
		if (town == null) {
			return;
		}
		for (UUID player : town.everyMember()) {
			List<UUID> towns = BY_PLAYER.get(player);
			if (towns != null) {
				towns.remove(id);
			}
		}
		indexDirty = true;
		DIRTY.remove(id);
		if (server != null) {
			TownStore.delete(server, id);
		}
	}

	public static void markDirty(TownState town) {
		DIRTY.add(town.id);
	}

	public static void reindex(TownState town) {
		for (List<UUID> towns : BY_PLAYER.values()) {
			towns.remove(town.id);
		}
		for (UUID player : town.everyMember()) {
			BY_PLAYER.computeIfAbsent(player, p -> new ArrayList<>()).add(town.id);
		}
		indexDirty = true;
	}

	/** Server thread: write everything that changed this tick. */
	public static void flush() {
		if (server == null || (DIRTY.isEmpty() && !indexDirty)) {
			return;
		}
		for (UUID id : DIRTY) {
			TownState town = BY_ID.get(id);
			if (town != null) {
				TownStore.save(server, town);
			}
		}
		DIRTY.clear();
		if (indexDirty) {
			TownStore.saveIndex(server, new TownStore.PlayerIndex(BY_PLAYER));
			indexDirty = false;
		}
	}

	static void saveAllNow(MinecraftServer s) {
		for (TownState town : BY_ID.values()) {
			TownStore.saveNow(s, town);
		}
		TownStore.saveIndex(s, new TownStore.PlayerIndex(BY_PLAYER));
	}

	// ---- lookups --------------------------------------------------------

	/** The Town whose Claim holds this column in this level, or null. */
	public static TownState at(ServerLevel level, int x, int z) {
		String dimension = level.dimension().location().toString();
		for (TownState town : BY_ID.values()) {
			if (dimension.equals(town.dimension) && town.claims(x, z)) {
				return town;
			}
		}
		return null;
	}

	public static TownState at(ServerLevel level, BlockPos pos) {
		return at(level, pos.getX(), pos.getZ());
	}

	/** The Town whose Town Hall is this block, or null. */
	public static TownState hallAt(ServerLevel level, BlockPos pos) {
		String dimension = level.dimension().location().toString();
		for (TownState town : BY_ID.values()) {
			if (dimension.equals(town.dimension) && pos.equals(town.hall)) {
				return town;
			}
		}
		return null;
	}

	/** Towns this player holds any role in; the cap of docs/mechanics/02 is three. */
	public static List<UUID> townsOf(UUID player) {
		return List.copyOf(BY_PLAYER.getOrDefault(player, List.of()));
	}

	public static int foundedBy(UUID player) {
		int n = 0;
		for (TownState town : BY_ID.values()) {
			if (town.isFounder(player)) {
				n++;
			}
		}
		return n;
	}

	/** Is any member of this Town online? Rule 12: no member, no dawn. */
	public static boolean anyMemberOnline(MinecraftServer s, TownState town) {
		for (ServerPlayer player : s.getPlayerList().getPlayers()) {
			if (town.isMember(player.getUUID())) {
				return true;
			}
		}
		return false;
	}
}
