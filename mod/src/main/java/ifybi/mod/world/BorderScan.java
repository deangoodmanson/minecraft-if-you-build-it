package ifybi.mod.world;

import ifybi.mod.reader.BlockCatalog;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.ui.Lang;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.domain.Town;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * {@code /town scan}: a 30-second, player-only preview of the Border. When
 * sealed, the ground a walker reaches from the Town Hall lights up gold, on the
 * very surface the rule walked, and so do the fences, walls and gates that stop
 * it; tree trunks, building walls and roofs are left alone, so gold never
 * floats over a canopy. When open, the walker's whole route from the search
 * box edge to the Town Hall lights up orange, with a tall red marker on the gap
 * it came through, so the player sees the way in rather than one column of it.
 * Fake block-update packets only: the world itself is untouched and other
 * players see nothing.
 */
public final class BorderScan {

	private static final int DURATION_TICKS = 20 * 30;
	/** How tall the red leak marker rises above the surface. */
	private static final int LEAK_MARKER_HEIGHT = 5;
	private static final BlockState GOLD = Blocks.GOLD_BLOCK.defaultBlockState();
	private static final BlockState RED = Blocks.RED_CONCRETE.defaultBlockState();
	private static final BlockState ROUTE = Blocks.ORANGE_CONCRETE.defaultBlockState();
	/** The edge of the Tier's search box: where the outside walker starts. */
	private static final BlockState EDGE = Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
	/** A flag line: the columns a town's own banners close (02, "Flags"). */
	private static final BlockState FLAG = Blocks.WHITE_CONCRETE.defaultBlockState();
	/** Past this many Claim columns only the Border ring is painted, not the fill. */
	private static final int FILL_LIMIT = 4096;

	private static final Map<UUID, Session> ACTIVE = new HashMap<>();

	private BorderScan() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BorderScan::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				ACTIVE.remove(handler.getPlayer().getUUID()));
	}

	/**
	 * Re-surveys the town's Border from the live world and shows that result to
	 * {@code player} for thirty seconds — never the Claim remembered from the
	 * last dawn. Safe to call again mid-scan: the previous overlay is restored
	 * first.
	 */
	public static void start(ServerPlayer player, Town town) {
		TownState state = Towns.get(town.id());
		if (state == null || state.hall == null) {
			player.sendSystemMessage(Lang.text("ifybi.cmd.towngone"));
			return;
		}
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (!state.dimension.equals(level.dimension().location().toString())) {
			player.sendSystemMessage(Lang.text("ifybi.cmd.scan.wrongdim", town.name()));
			return;
		}

		player.sendSystemMessage(Lang.text("ifybi.cmd.scan.working", town.name()));
		UUID playerId = player.getUUID();
		Founding.survey(level, state.hall, town.tier(), state.searchBox, state.emblem, border -> {
			// A survey that had to grow the box grows it for the dawn too.
			state.searchBox = Math.max(state.searchBox, border.box().sizeX());
			ServerPlayer still = level.getServer().getPlayerList().getPlayer(playerId);
			if (still == null) {
				return;
			}
			show(still, level, border);
		});
	}

	private static void show(ServerPlayer player, ServerLevel level, BorderCheck border) {
		clear(level.getServer(), player.getUUID());

		List<BlockPos> painted = new ArrayList<>();
		// Live survey only: when open, BorderRules leaves columns empty, so gold
		// is absent and the red leak is the whole answer — painting the dawn's
		// remembered Claim here made a fresh gap look like the old footprint.
		if (border.sealed() && border.area() > 0) {
			BitSet columns = border.columns();
			Box box = border.box();
			boolean fill = border.area() <= FILL_LIMIT;
			BlockCatalog catalog = BlockCatalog.get();
			for (int i = columns.nextSetBit(0); i >= 0; i = columns.nextSetBit(i + 1)) {
				Column c = box.columnAt(i);
				BlockPos ground = ground(level, border, c);
				if (ground == null) {
					continue;
				}
				boolean walked = border.walkable(c.x(), c.z());
				// The Claim's edge is painted only where it is a Border block a
				// player put there; a wall top, a roof or a tree trunk is not.
				if (!walked && !catalog.of(Block.getId(level.getBlockState(ground))).barrier()) {
					continue;
				}
				// A big Claim is too many packets to fill; its ring — every
				// Claim column with a non-Claim neighbour — still shows the extent.
				if (!fill && !onRing(border, c)) {
					continue;
				}
				paint(player, ground, GOLD, painted);
			}
		}

		// Flag lines paint white in the same pass, sealed or open: a flag closes
		// its columns on its own, whether or not the rest of the Border does
		// (02, "Flags").
		BitSet flagged = border.flags();
		if (!flagged.isEmpty()) {
			Box box = border.box();
			for (int i = flagged.nextSetBit(0); i >= 0; i = flagged.nextSetBit(i + 1)) {
				BlockPos ground = ground(level, border, box.columnAt(i));
				if (ground != null) {
					paint(player, ground, FLAG, painted);
				}
			}
		}

		Column leak = border.sealed() ? null : border.leak();
		Integer leakY = null;
		if (leak != null) {
			// The search box edge in glass, every fourth column: the walker starts
			// here, so a wall past this line is the world's. A town that reads
			// open with its walls intact has usually built across it.
			Box box = border.box();
			for (int x = box.minX(); x <= box.maxX(); x++) {
				if ((x - box.minX()) % 4 == 0 || x == box.maxX()) {
					paintEdge(player, level, border, new Column(x, box.minZ()), painted);
					paintEdge(player, level, border, new Column(x, box.maxZ()), painted);
				}
			}
			for (int z = box.minZ() + 1; z < box.maxZ(); z++) {
				if ((z - box.minZ()) % 4 == 0) {
					paintEdge(player, level, border, new Column(box.minX(), z), painted);
					paintEdge(player, level, border, new Column(box.maxX(), z), painted);
				}
			}
			// The whole way in, edge to Hall, in orange; the gap itself in red
			// with a tall marker so it reads from a distance.
			for (Column c : border.route()) {
				if (c.equals(leak)) {
					continue;
				}
				BlockPos surface = ground(level, border, c);
				if (surface != null) {
					paint(player, surface, ROUTE, painted);
				}
			}
			BlockPos surface = ground(level, border, leak);
			if (surface != null) {
				leakY = surface.getY();
				paint(player, surface, RED, painted);
				for (int dy = 1; dy <= LEAK_MARKER_HEIGHT; dy++) {
					BlockPos at = surface.above(dy);
					if (level.isOutsideBuildHeight(at)) {
						break;
					}
					paint(player, at, RED, painted);
				}
			}
		}

		if (painted.isEmpty()) {
			player.sendSystemMessage(Lang.text("ifybi.cmd.scan.empty"));
			return;
		}

		ACTIVE.put(player.getUUID(), new Session(player.getUUID(), level.dimension(),
				painted, DURATION_TICKS));

		if (leak != null && leakY != null) {
			if (border.noBorder()) {
				player.sendSystemMessage(Lang.text("ifybi.cmd.scan.noborder",
						border.openFrom(), border.route().get(0).x(), border.route().get(0).z()));
			} else if (border.openGate()) {
				player.sendSystemMessage(Lang.text("ifybi.cmd.scan.opengate",
						leak.x(), leakY, leak.z()));
			} else {
				player.sendSystemMessage(Lang.text("ifybi.cmd.scan.open",
						leak.x(), leakY, leak.z()));
			}
			Column from = border.route().get(0);
			player.sendSystemMessage(Lang.text("ifybi.cmd.scan.open.edge", from.x(), from.z(),
					border.box().sizeX() / 2, border.tierName()));
			player.sendSystemMessage(Lang.text("ifybi.cmd.scan.open.hint"));
		} else {
			player.sendSystemMessage(Lang.text("ifybi.cmd.scan.sealed", border.area()));
		}
		if (!flagged.isEmpty()) {
			player.sendSystemMessage(Lang.text("ifybi.cmd.scan.flags", flagged.cardinality()));
		}
	}

	private static void paintEdge(ServerPlayer player, ServerLevel level, BorderCheck border,
			Column c, List<BlockPos> painted) {
		BlockPos ground = ground(level, border, c);
		if (ground != null && !level.isOutsideBuildHeight(ground.above())) {
			paint(player, ground.above(), EDGE, painted);
		}
	}

	private static boolean onRing(BorderCheck border, Column c) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if ((dx != 0 || dz != 0) && !border.contains(c.x() + dx, c.z() + dz)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * The block the rule stood on at this column, from the check's own ground
	 * map; the live heightmap only as a fallback for a check built without one.
	 */
	private static BlockPos ground(ServerLevel level, BorderCheck border, Column c) {
		int y = border.groundY(c.x(), c.z());
		if (y != ifybi.rules.world.Snapshot.NO_SURFACE) {
			return new BlockPos(c.x(), y, c.z());
		}
		return surface(level, c.x(), c.z());
	}

	private static BlockPos surface(ServerLevel level, int x, int z) {
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		if (y < level.getMinY()) {
			return null;
		}
		return new BlockPos(x, y, z);
	}

	private static void paint(ServerPlayer player, BlockPos pos, BlockState fake,
			List<BlockPos> painted) {
		player.connection.send(new ClientboundBlockUpdatePacket(pos, fake));
		painted.add(pos.immutable());
	}

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Session>> it = ACTIVE.entrySet().iterator();
		while (it.hasNext()) {
			Session session = it.next().getValue();
			session.ticksLeft--;
			if (session.ticksLeft > 0) {
				continue;
			}
			it.remove();
			restore(server, session);
		}
	}

	private static void clear(MinecraftServer server, UUID playerId) {
		Session previous = ACTIVE.remove(playerId);
		if (previous != null) {
			restore(server, previous);
		}
	}

	private static void restore(MinecraftServer server, Session session) {
		ServerPlayer player = server.getPlayerList().getPlayer(session.playerId);
		if (player == null) {
			return;
		}
		ServerLevel level = server.getLevel(session.dimension);
		if (level == null) {
			return;
		}
		for (BlockPos pos : session.positions) {
			player.connection.send(new ClientboundBlockUpdatePacket(level, pos));
		}
	}

	private static final class Session {
		final UUID playerId;
		final ResourceKey<Level> dimension;
		final List<BlockPos> positions;
		int ticksLeft;

		Session(UUID playerId, ResourceKey<Level> dimension, List<BlockPos> positions,
				int ticksLeft) {
			this.playerId = playerId;
			this.dimension = dimension;
			this.positions = positions;
			this.ticksLeft = ticksLeft;
		}
	}
}
