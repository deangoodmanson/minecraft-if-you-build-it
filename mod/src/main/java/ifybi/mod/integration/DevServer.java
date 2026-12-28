package ifybi.mod.integration;

import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.state.ModConfig;
import ifybi.mod.ui.Lang;
import ifybi.mod.world.Founding;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.domain.Tier;
import ifybi.rules.world.Block;
import ifybi.rules.world.Box;
import ifybi.rules.world.Fluid;
import ifybi.rules.world.Snapshot;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Conveniences for the development server only ({@code ./gradlew :mod:runServer}):
 * every joining player is made an operator so the debug commands work without
 * editing ops.json, and is told what to type; and with {@code IFYBI_PROBE} set
 * the server surveys a copied world on start and halts. All gated on Fabric's
 * development-environment flag (the welcome on {@code debug.enabled} too), so
 * a shipped jar never does any of it.
 */
public final class DevServer {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/dev");

	private DevServer() {
	}

	public static void register() {
		if (!FabricLoader.getInstance().isDevelopmentEnvironment()) {
			return;
		}
		// IFYBI_PROBE=x,z,side: survey a copied world on start, log the verdict
		// and halt (docs/07-testing.md, "Probing a real world"). What settled
		// Minas Caladren's sixteen thousand columns when the baked fixture read
		// the same chunks and sealed: the reader itself is the truth.
		String probe = System.getenv("IFYBI_PROBE");
		if (probe != null) {
			ServerLifecycleEvents.SERVER_STARTED.register(server -> probe(server, probe));
		}
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (!ModConfig.get().bool("debug.enabled", false)) {
				return;
			}
			var profile = handler.player.getGameProfile();
			if (!server.getPlayerList().isOp(profile)) {
				server.getPlayerList().op(profile);
				LOG.info("dev server: made {} an operator", profile.getName());
			}
			handler.player.sendSystemMessage(Lang.text("ifybi.dev.welcome"));
		});
	}

	private static void probe(net.minecraft.server.MinecraftServer server, String spec) {
		String[] p = spec.split(",");
		int x = Integer.parseInt(p[0]);
		int z = Integer.parseInt(p[1]);
		int side = Integer.parseInt(p[2]);
		ServerLevel level = server.overworld();
		loadBox(level, x, z, side);
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		LOG.info("probe: hall {}, {}, {} over {}", x, y, z, side);
		// IFYBI_PROBE_EMBLEM names the emblem to open flag lines for; a probe
		// of a real world usually has no Charter to read one from, so null
		// (no flags) is the ordinary case.
		String emblem = System.getenv("IFYBI_PROBE_EMBLEM");
		Founding.survey(level, new BlockPos(x, y, z), Tier.HAMLET, side, emblem, border -> {
			LOG.info("probe: {} — {} columns, {} walked, box {}",
					border.sealed() ? "sealed" : border.surveyText(), border.area(),
					border.walked().cardinality(), border.box());
			String out = System.getenv("IFYBI_PROBE_OUT");
			if (out != null) {
				loadBox(level, x, z, side);
				writeWalk(border, Path.of(out));
				writeBlocks(SnapshotReader.copy(level, x, z, side).decode(),
						Path.of(out + ".blocks"));
			}
			server.halt(false);
		});
	}

	/** The reader copies only loaded chunks; a fresh server has loaded none. */
	private static void loadBox(ServerLevel level, int x, int z, int side) {
		int half = side / 2 + 1;
		for (int cz = (z - half) >> 4; cz <= (z + half) >> 4; cz++) {
			for (int cx = (x - half) >> 4; cx <= (x + half) >> 4; cx++) {
				level.getChunk(cx, cz);
			}
		}
	}

	/** One line per column: x z w|c|. groundY — walked, claimed, or neither. */
	private static void writeWalk(BorderCheck border, Path out) {
		Box box = border.box();
		try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(out))) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int x = box.minX(); x <= box.maxX(); x++) {
					char c = border.walkable(x, z) ? 'w' : border.contains(x, z) ? 'c' : '.';
					w.println(x + " " + z + " " + c + " " + border.groundY(x, z));
				}
			}
		} catch (IOException e) {
			LOG.error("probe: writing {}", out, e);
		}
	}

	/**
	 * The snapshot in the terrain fixture's own letters, one column a line
	 * after an origin line, for a diff against tools/border/terrain.py's bake.
	 */
	private static void writeBlocks(Snapshot snap, Path out) {
		Box b = snap.bounds();
		try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(out))) {
			w.println("origin " + b.minX() + " " + b.minZ() + " " + b.minY() + " " + b.sizeX());
			for (int z = b.minZ(); z <= b.maxZ(); z++) {
				for (int x = b.minX(); x <= b.maxX(); x++) {
					StringBuilder col = new StringBuilder();
					for (int y = b.minY(); y <= b.maxY(); y++) {
						Block blk = snap.block(x, y, z);
						col.append(blk.fluid() == Fluid.WATER ? '~'
								: blk.fluid() == Fluid.LAVA ? '!'
								: blk.doorLike() ? (blk.open() ? 'g' : 'G')
								: blk.barrier() ? 'F'
								: blk.leaves() ? '^'
								: blk.blocksWalk() ? '#' : '.');
					}
					w.println(x + " " + z + " " + col);
				}
			}
		} catch (IOException e) {
			LOG.error("probe: writing {}", out, e);
		}
	}
}
