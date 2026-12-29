package ifybi.mod.visitor;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Where a Visitor first appears and is last seen
 * (docs/specs/ballfield-tourism.md, "Coming and going").
 *
 * <p>Found by walking a straight line outward from the place it leads to, one
 * column at a time, so nobody starts behind a wall they cannot get round.
 */
final class Entrances {

	/** Turns off the wanted line to try when that one is blocked, in degrees. */
	private static final int[] TURNS = {0, 15, -15, 30, -30, 60, -60};
	/** How far to either side of the line's end to look for cane. */
	private static final int BESIDE = 2;

	private Entrances() {
	}

	/** Inside the first sugar cane on the way to {@code aim}, or as far that way as one can walk. */
	static BlockPos inTheCane(ServerLevel level, BlockPos from, BlockPos aim, Predicate<BlockPos> allowed) {
		return find(level, from, aim, Math.sqrt(from.distSqr(aim)), true, allowed);
	}

	/** Up to {@code range} blocks toward {@code aim}, on open ground. */
	static BlockPos toward(ServerLevel level, BlockPos from, BlockPos aim, double range,
			Predicate<BlockPos> allowed) {
		return find(level, from, aim, range, false, allowed);
	}

	private static BlockPos find(ServerLevel level, BlockPos from, BlockPos aim, double range,
			boolean cane, Predicate<BlockPos> allowed) {
		Vec3 line = new Vec3(aim.getX() - from.getX(), 0, aim.getZ() - from.getZ()).normalize();
		BlockPos best = from;
		for (int turn : TURNS) {
			BlockPos end = walk(level, from, line.yRot((float) Math.toRadians(turn)), range, cane, allowed);
			if (cane) {
				BlockPos hidden = caneBeside(level, end, allowed);
				if (hidden != null) {
					return hidden;
				}
			}
			// A turn has to earn it: the straight way is where they are expected.
			if (from.distSqr(end) > from.distSqr(best) * 1.5) {
				best = end;
			}
		}
		return best;
	}

	private static BlockPos walk(ServerLevel level, BlockPos from, Vec3 line, double range,
			boolean cane, Predicate<BlockPos> allowed) {
		BlockPos at = from;
		for (double gone = 0.5; gone <= range; gone += 0.5) {
			int x = from.getX() + (int) Math.round(line.x * gone);
			int z = from.getZ() + (int) Math.round(line.z * gone);
			if (x == at.getX() && z == at.getZ()) {
				continue;
			}
			BlockPos next = step(level, new BlockPos(x, at.getY(), z), allowed);
			if (next == null) {
				return at;
			}
			at = next;
			if (cane && level.getBlockState(at).is(Blocks.SUGAR_CANE)) {
				return at;
			}
		}
		return at;
	}

	/** This column at this height or one either way, if a villager could stand there dry. */
	private static BlockPos step(ServerLevel level, BlockPos at, Predicate<BlockPos> allowed) {
		for (BlockPos next : new BlockPos[] {at, at.above(), at.below()}) {
			if (level.isLoaded(next) && standable(level, next)
					&& level.getFluidState(next).isEmpty() && level.getFluidState(next.below()).isEmpty()
					&& allowed.test(next)) {
				return next;
			}
		}
		return null;
	}

	private static BlockPos caneBeside(ServerLevel level, BlockPos end, Predicate<BlockPos> allowed) {
		BlockPos best = null;
		for (int x = -BESIDE; x <= BESIDE; x++) {
			for (int z = -BESIDE; z <= BESIDE; z++) {
				BlockPos at = step(level, end.offset(x, 0, z), allowed);
				if (at != null && level.getBlockState(at).is(Blocks.SUGAR_CANE)
						&& (best == null || at.distSqr(end) < best.distSqr(end))) {
					best = at;
				}
			}
		}
		return best;
	}

	/** Room for a villager, with something under it. */
	static boolean standable(ServerLevel level, BlockPos at) {
		return level.noCollision(EntityType.VILLAGER.getSpawnAABB(
						at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5))
				&& !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty();
	}
}
