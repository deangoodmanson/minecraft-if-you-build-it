package ifybi.mod.world;

import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.reader.WorldSnapshot;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.rules.structures.Anchor;
import ifybi.rules.structures.Doors;
import ifybi.rules.structures.HouseRules;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Snapshot;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Apartments: "A second {@code [House]} sign on another door of the same
 * enclosure joins that Plot; a sign inside another Plot's enclosure is otherwise
 * rejected" (docs/mechanics/02-towns-and-plots.md, "Plots and signs").
 *
 * <p>M1a joined a second sign only when it was on the <em>same door</em>,
 * because the enclosure test needs a snapshot and a snapshot was a tick away
 * from a sign edit (docs/m1/world-notes.md, note 10). It does not have to be: a
 * sign edit is a rare player action, the box a doorway needs is small, and the
 * fill is bounded at {@code structures.house.fillLimit}. So the copy is taken
 * on the server thread and decoded and filled inline, and the player is told
 * what happened in the same tick they finished typing.
 *
 * <p>The enclosure itself is {@link HouseRules#enclosureOf}, in the rules
 * module: the same fill the House checklist runs over, so a sign joins exactly
 * the Plot the Inspector would put it in. What is left here is the world's own
 * half — taking the copy, and matching an enclosure against the Plots this Town
 * already holds (docs/m1b/integration-notes.md).
 */
public final class Apartments {

	/**
	 * Columns copied around a sign for the join test. A dwelling large enough to
	 * hold 4,096 interior blocks and still be one enclosure fits inside this;
	 * anything bigger is not one unit of an apartment block.
	 */
	public static final int BOX = 48;

	private Apartments() {
	}

	/**
	 * The Plot a new {@code [House]} sign joins, or null for a new Plot: the one
	 * whose entry door's own bed-side interior is <b>the same set of cells</b>
	 * as this door's (docs/mechanics/02-towns-and-plots.md, "Plots and signs":
	 * "a second [House] sign on another door of the same enclosure joins that
	 * Plot" — a geometric test, not a proximity one).
	 *
	 * <p>Two doors merely reaching into each other used to be enough (a shared
	 * side cell), which let a second House's own outdoor doorstep — the open
	 * street between it and an earlier House, itself a bounded fill once both
	 * doors stand on it — read as "touching" the earlier House's interior, and
	 * silently merge two separate dwellings into one Plot
	 * (docs/m2/ui-notes.md, "A blocking defect found"). Comparing the whole
	 * enclosure, cell for cell, is immune to that: two distinct interiors are
	 * never equal as sets, however close their doors stand, and {@link
	 * HouseRules#enclosureOf} itself no longer ever hands back the outdoors
	 * (see {@link ifybi.rules.structures.Fill#outdoor()}).
	 */
	public static PlotWorld joins(ServerLevel level, TownState town, BlockPos door) {
		Snapshot snap = around(level, door);
		Set<Pos> mine = enclosure(snap, SnapshotReader.pos(door));
		if (mine.isEmpty()) {
			return null;
		}
		for (PlotWorld plot : town.plotWorlds.values()) {
			if (!plot.isHouse() || plot.anchor() == null || plot.anchor().equals(door)) {
				continue;
			}
			Set<Pos> theirs = enclosure(snap, SnapshotReader.pos(plot.anchor()));
			if (!theirs.isEmpty() && mine.equals(theirs)) {
				return plot;
			}
		}
		return null;
	}

	/** True when two entry doors' bed-side interiors are the same set of cells. */
	public static boolean sameEnclosure(ServerLevel level, BlockPos a, BlockPos b) {
		Snapshot snap = around(level, a);
		Set<Pos> mine = enclosure(snap, SnapshotReader.pos(a));
		Set<Pos> theirs = enclosure(snap, SnapshotReader.pos(b));
		return !mine.isEmpty() && mine.equals(theirs);
	}

	/**
	 * The bounded interior behind a door, as the checklist fills it
	 * ({@link HouseRules#enclosureOf}): the two fills, one per side, and the side
	 * that holds a bed. A door that leads nowhere has an empty enclosure and is a
	 * Plot of its own (docs/m1b/geometry-notes.md, note 15).
	 */
	private static Set<Pos> enclosure(Snapshot snap, Pos door) {
		if (!snap.block(door).doorLike()) {
			return Set.of();
		}
		return HouseRules.enclosureOf(ModConfig.get(), snap, Doors.canonical(snap, door),
				Anchor.BED);
	}

	/** A small copy around one door, on the server thread. */
	private static WorldSnapshot around(ServerLevel level, BlockPos at) {
		return SnapshotReader.copy(level, at.getX(), at.getZ(), BOX).decode();
	}
}
