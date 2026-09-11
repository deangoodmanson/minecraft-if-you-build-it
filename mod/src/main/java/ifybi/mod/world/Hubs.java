package ifybi.mod.world;

import ifybi.rules.Config;
import ifybi.rules.world.Column;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The road link's hubs (docs/mechanics/03-structures.md, "Road link"):
 * {@code roads.hubs}, or the world spawn when that list is empty.
 */
public final class Hubs {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private Hubs() {
	}

	/**
	 * Every configured hub in {@code level}'s own dimension, as a Column. Empty
	 * config means "the world spawn" (03: "default to the world spawn").
	 */
	public static List<Column> of(ServerLevel level, Config cfg) {
		List<String> entries = cfg.list("roads.hubs");
		if (entries.isEmpty()) {
			BlockPos spawn = level.getSharedSpawnPos();
			return List.of(new Column(spawn.getX(), spawn.getZ()));
		}
		String dimension = level.dimension().location().toString();
		String dimensionPath = level.dimension().location().getPath();
		List<Column> out = new ArrayList<>();
		for (String entry : entries) {
			Column c = parse(entry, dimension, dimensionPath);
			if (c != null) {
				out.add(c);
			}
		}
		return out;
	}

	/** {@code "world:x,y,z"}: dimension, then a block position. Y is ignored. */
	private static Column parse(String entry, String dimension, String dimensionPath) {
		String[] parts = entry.split(":", 2);
		String dim;
		String coords;
		if (parts.length == 2) {
			dim = parts[0].trim();
			coords = parts[1].trim();
		} else {
			// No dimension prefix at all: assume it names this level.
			dim = dimension;
			coords = entry.trim();
		}
		if (!dim.equals(dimension) && !dim.equals(dimensionPath) && !dim.equalsIgnoreCase("world")) {
			return null;
		}
		String[] xyz = coords.split(",");
		if (xyz.length < 2) {
			LOG.warn("roads.hubs entry \"{}\" does not parse as \"world:x,y,z\"; skipped", entry);
			return null;
		}
		try {
			int x = Integer.parseInt(xyz[0].trim());
			// xyz.length == 3 is "x,y,z"; a bare "x,z" is also accepted.
			int z = Integer.parseInt(xyz[xyz.length - 1].trim());
			return new Column(x, z);
		} catch (NumberFormatException e) {
			LOG.warn("roads.hubs entry \"{}\" does not parse as \"world:x,y,z\"; skipped", entry);
			return null;
		}
	}
}
