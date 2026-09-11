package ifybi.mod.integration;

import ifybi.mod.world.Charter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A pair of chests holding everything a person needs to test the mod by hand:
 * a Charter, signs, beds, doors, fences and gates, lights, road blocks, wall
 * materials for the variety rule, furnishings, containers, tools, food, and
 * diamonds. {@code /ifybi debug stamp} drops one beside the Town Hall it
 * founds, and {@code /ifybi debug kit} drops one at the player's feet.
 *
 * <p>Debug only: it exists so that manual testing (docs/07-testing.md, Layer
 * 4) does not start with an hour of gathering. Nothing here is reachable
 * unless {@code debug.enabled} is set.
 */
public final class TestKit {

	private TestKit() {
	}

	/** Two chests' worth, 54 stacks at most; the second chest takes the overflow. */
	public static List<ItemStack> contents() {
		List<ItemStack> out = new ArrayList<>();
		// Founding and marking.
		out.add(Charter.of("Testtown", "minecraft:white_banner"));
		out.add(stack(Items.OAK_SIGN, 64));
		out.add(stack(Items.WHITE_BANNER, 4));
		out.add(stack(Items.LECTERN, 1));
		// Houses: the pass table.
		out.add(stack(Items.RED_BED, 8));
		out.add(stack(Items.OAK_DOOR, 16));
		out.add(stack(Items.OAK_TRAPDOOR, 8));
		out.add(stack(Items.LADDER, 32));
		out.add(stack(Items.LANTERN, 64));
		out.add(stack(Items.TORCH, 64));
		out.add(stack(Items.GLASS, 64));
		out.add(stack(Items.GLASS_PANE, 64));
		// Walls in several materials, for the exterior variety rule.
		out.add(stack(Items.OAK_PLANKS, 64));
		out.add(stack(Items.OAK_PLANKS, 64));
		out.add(stack(Items.SPRUCE_PLANKS, 64));
		out.add(stack(Items.OAK_LOG, 64));
		out.add(stack(Items.STONE_BRICKS, 64));
		out.add(stack(Items.BRICKS, 64));
		out.add(stack(Items.COBBLESTONE, 64));
		out.add(stack(Items.COBBLESTONE, 64));
		out.add(stack(Items.OAK_STAIRS, 64));
		out.add(stack(Items.OAK_SLAB, 64));
		// Roads: the palette, and the half-steps a road may climb by.
		out.add(stack(Items.DIRT_PATH, 64));
		out.add(stack(Items.GRAVEL, 64));
		out.add(stack(Items.COBBLESTONE_SLAB, 64));
		out.add(stack(Items.COBBLESTONE_STAIRS, 64));
		// Borders.
		out.add(stack(Items.OAK_FENCE, 64));
		out.add(stack(Items.OAK_FENCE, 64));
		out.add(stack(Items.OAK_FENCE_GATE, 8));
		out.add(stack(Items.COBBLESTONE_WALL, 64));
		out.add(stack(Items.WATER_BUCKET, 1));
		out.add(stack(Items.WATER_BUCKET, 1));
		// Furnishings, one of each kind the Grade counts.
		out.add(stack(Items.CRAFTING_TABLE, 4));
		out.add(stack(Items.FURNACE, 4));
		out.add(stack(Items.CHEST, 8));
		out.add(stack(Items.BARREL, 8));
		out.add(stack(Items.BOOKSHELF, 8));
		out.add(stack(Items.FLOWER_POT, 4));
		out.add(stack(Items.WHITE_CARPET, 32));
		out.add(stack(Items.PAINTING, 4));
		// Workplaces, for M1b and the yards.
		out.add(stack(Items.COMPOSTER, 2));
		out.add(stack(Items.STONECUTTER, 2));
		out.add(stack(Items.HAY_BLOCK, 16));
		out.add(stack(Items.WHEAT_SEEDS, 64));
		// Money and food.
		out.add(stack(Items.DIAMOND, 64));
		out.add(stack(Items.BREAD, 64));
		out.add(stack(Items.COOKED_BEEF, 32));
		out.add(stack(Items.GOLDEN_CARROT, 16));
		// Tools.
		out.add(stack(Items.DIAMOND_PICKAXE, 1));
		out.add(stack(Items.DIAMOND_AXE, 1));
		out.add(stack(Items.DIAMOND_SHOVEL, 1));
		out.add(stack(Items.SHEARS, 1));
		out.add(stack(Items.WRITABLE_BOOK, 2));
		return out;
	}

	/**
	 * Places the two chests at {@code pos} and the block east of it, facing the
	 * direction given, and fills them. Returns false if either block is not air.
	 */
	public static boolean place(ServerLevel level, BlockPos pos, Direction facing) {
		BlockPos second = pos.relative(facing.getClockWise());
		if (!level.getBlockState(pos).isAir() || !level.getBlockState(second).isAir()) {
			return false;
		}
		BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing);
		level.setBlock(pos, chest, 3);
		level.setBlock(second, chest, 3);
		List<ItemStack> items = contents();
		fill(level, pos, items.subList(0, Math.min(27, items.size())));
		if (items.size() > 27) {
			fill(level, second, items.subList(27, Math.min(54, items.size())));
		}
		return true;
	}

	/**
	 * Finds a free spot within a few blocks of the Town Hall and places the kit
	 * there: standing room on solid ground, two blocks wide, not on the Hall.
	 */
	public static BlockPos placeNear(ServerLevel level, BlockPos hall) {
		for (int r = 2; r <= 5; r++) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos p = hall.relative(d, r);
				BlockPos q = p.relative(d.getClockWise());
				if (standingRoom(level, p) && standingRoom(level, q)
						&& place(level, p, d.getOpposite())) {
					return p;
				}
			}
		}
		return null;
	}

	private static boolean standingRoom(ServerLevel level, BlockPos p) {
		return level.getBlockState(p).isAir()
				&& level.getBlockState(p.above()).isAir()
				&& !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty();
	}

	private static void fill(ServerLevel level, BlockPos pos, List<ItemStack> items) {
		if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
			for (int i = 0; i < items.size(); i++) {
				chest.setItem(i, items.get(i).copy());
			}
			chest.setChanged();
		}
	}

	private static ItemStack stack(Item item, int count) {
		return new ItemStack(item, count);
	}
}
