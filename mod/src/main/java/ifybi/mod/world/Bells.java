package ifybi.mod.world;

import ifybi.mod.state.TownState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BellBlockEntity;

/**
 * "If a bell is within 8 blocks of the Town Hall, it rings at dawn whenever a
 * need crosses into red. Optional and satisfying."
 * (docs/mechanics/07-basic-needs.md, "Monitoring").
 *
 * <p>A crossing, not a state: a town that has been red for a week is not rung at
 * every dawn, or the bell becomes noise and stops meaning anything. The
 * crossing is decided from {@code TownState.lastNeedLevel}.
 */
public final class Bells {

	/** "within 8 blocks of the Town Hall". */
	public static final int RADIUS = 8;

	private Bells() {
	}

	/** Ring the nearest bell to the Town Hall, if there is one. True when it rang. */
	public static boolean ring(ServerLevel level, TownState state) {
		BlockPos bell = find(level, state.hall);
		if (bell == null) {
			return false;
		}
		if (level.getBlockEntity(bell) instanceof BellBlockEntity be) {
			be.onHit(Direction.NORTH);
			level.levelEvent(null, 1035, bell, 0);
			return true;
		}
		return false;
	}

	private static BlockPos find(ServerLevel level, BlockPos hall) {
		if (hall == null) {
			return null;
		}
		for (BlockPos pos : BlockPos.betweenClosed(hall.offset(-RADIUS, -RADIUS, -RADIUS),
				hall.offset(RADIUS, RADIUS, RADIUS))) {
			if (level.getBlockEntity(pos) instanceof BellBlockEntity) {
				return pos.immutable();
			}
		}
		return null;
	}
}
