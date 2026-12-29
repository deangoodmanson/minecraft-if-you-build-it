package ifybi.mod.gametest;

import ifybi.mod.integration.Stamping;
import ifybi.mod.reader.BlockCatalog;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.Towns;
import ifybi.mod.ui.TownAccess.Outcome;
import ifybi.mod.world.Founding;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.domain.Tier;
import ifybi.rules.structures.RoadRules;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The {@code ballfield} template (docs/specs/ballfield-tourism.md, Phase 1a),
 * stamped through the same code as {@code /ifybi debug stamp ballfield}.
 *
 * <p>{@code ifybi:ballfield_plot} is a bare 61-block plot. Each test lays a
 * grass floor over it and stamps the 51-block field five blocks in from every
 * side, one block above that floor, as it lands on flat ground in play.
 */
public class BallfieldGameTest {

	private static final int PLOT = 61;
	private static final int SIZE = 51;
	private static final int HEIGHT = 7;
	private static final int MARGIN = 5;
	/** Long enough for a plant with no water to break, or loose water to spread. */
	private static final int SETTLE = 60;

	private static final BlockPos HOME = new BlockPos(10, 1, 40);
	private static final List<BlockPos> PLATES = List.of(HOME, new BlockPos(24, 1, 40),
			new BlockPos(24, 1, 26), new BlockPos(10, 1, 26), new BlockPos(16, 1, 34));

	/** Everything Dean asked for is where the spec says, and it stays there. */
	@GameTest(structure = "ifybi:ballfield_plot", environment = "ifybi:ballfield_layout",
			maxTicks = 300, setupTicks = 20)
	public void theFieldIsLaidOutAndSettles(GameTestHelper helper) {
		stamp(helper);
		int cane = count(helper, s -> s.is(Blocks.SUGAR_CANE));
		int water = count(helper, s -> s.is(Blocks.WATER));

		helper.startSequence()
				.thenIdle(SETTLE)
				.thenExecute(() -> {
					for (BlockPos plate : PLATES) {
						helper.assertBlockPresent(Blocks.WHITE_CARPET, field(plate));
						helper.assertBlockPresent(Blocks.COARSE_DIRT, field(plate.below()));
					}
					// Grass inside the diamond and beyond it.
					helper.assertBlockPresent(Blocks.GRASS_BLOCK, field(new BlockPos(20, 0, 30)));
					helper.assertBlockPresent(Blocks.GRASS_BLOCK, field(new BlockPos(30, 0, 20)));
					same(helper, 44, count(helper, s -> s.is(Blocks.IRON_BARS)), "backstop bars");
					same(helper, 33, count(helper, s -> s.is(Blocks.OAK_STAIRS)), "bleacher seats");
					same(helper, 7, count(helper, s -> s.is(Blocks.LANTERN)), "lanterns");
					helper.assertBlockPresent(Blocks.OAK_WALL_SIGN, field(new BlockPos(4, 3, 44)));
					helper.assertBlockPresent(Blocks.OAK_DOOR, field(new BlockPos(7, 1, 47)));

					helper.assertTrue(cane > 1000, Component.literal("only " + cane + " cane"));
					// Cane may grow while the test waits; it must never break.
					int now = count(helper, s -> s.is(Blocks.SUGAR_CANE));
					helper.assertTrue(now >= cane,
							Component.literal("cane broke: " + cane + " became " + now));
					everywhere((x, y, z) -> {
						BlockPos at = field(new BlockPos(x, y, z));
						BlockState state = helper.getBlockState(at);
						helper.assertTrue(state.canSurvive(helper.getLevel(), helper.absolutePos(at)),
								Component.literal(state + " cannot stand at " + x + " " + y + " " + z));
					});
					same(helper, water, count(helper, s -> s.is(Blocks.WATER)), "water blocks");
					same(helper, water, count(helper, s -> s.getFluidState().isSource()),
							"water sources");
				})
				.thenSucceed();
	}

	/**
	 * No fence, nothing read as road, nothing a villager would claim, and a
	 * walker on home plate can reach every open block, the crops included.
	 */
	@GameTest(structure = "ifybi:ballfield_plot", environment = "ifybi:ballfield_open",
			maxTicks = 300, setupTicks = 20)
	public void theFieldIsOpenAndClaimsNothing(GameTestHelper helper) {
		stamp(helper);

		same(helper, 0, count(helper, s -> s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS)
				|| s.is(BlockTags.FENCE_GATES)), "fences, walls and gates");
		same(helper, 0, count(helper, s -> PoiTypes.forState(s).isPresent()),
				"beds and workstations");
		same(helper, 0, count(helper, s -> RoadRules.isRoad(ModConfig.get(),
				BlockCatalog.get().of(Block.getId(s)))), "road blocks");

		Set<BlockPos> reached = new HashSet<>(Set.of(HOME));
		ArrayDeque<BlockPos> queue = new ArrayDeque<>(reached);
		while (!queue.isEmpty()) {
			BlockPos at = queue.remove();
			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos next = at.relative(side);
				if (inside(next) && clear(helper, next) && reached.add(next)) {
					queue.add(next);
				}
			}
		}
		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				BlockPos at = new BlockPos(x, 1, z);
				boolean indoors = x > 1 && x < 7 && z > 45 && z < 49;
				if (!indoors && clear(helper, at)) {
					helper.assertTrue(reached.contains(at),
							Component.literal("closed off from home plate at " + x + " " + z));
				}
			}
		}
		helper.succeed();
	}

	/** A town whose Border goes round the outside holds the whole field. */
	@GameTest(structure = "ifybi:ballfield_plot", environment = "ifybi:ballfield_claim",
			maxTicks = 300, setupTicks = 20)
	public void aTownAroundTheFieldClaimsAllOfIt(GameTestHelper helper) {
		stamp(helper, Map.of("tiers.hamlet.searchBox", PLOT));
		int fence = 2;
		for (int i = fence; i < PLOT - fence; i++) {
			for (BlockPos post : List.of(new BlockPos(i, 1, fence), new BlockPos(i, 1, PLOT - 1 - fence),
					new BlockPos(fence, 1, i), new BlockPos(PLOT - 1 - fence, 1, i))) {
				helper.setBlock(post, Blocks.COBBLESTONE_WALL);
			}
		}

		// The survey is centred on the hall, so it stands mid-outfield here.
		BlockPos hall = helper.absolutePos(new BlockPos(PLOT / 2, 2, PLOT / 2));
		BorderCheck border = Founding.surveyNow(helper.getLevel(), hall, Tier.HAMLET,
				"minecraft:white_banner");
		helper.assertTrue(border.sealed(), Component.literal(Founding.surveyLine(border)));
		int side = PLOT - 2 * fence;
		same(helper, side * side, border.area(), "claimed columns");
		helper.succeed();
	}

	// ------------------------------------------------------------------ help

	private static void stamp(GameTestHelper helper) {
		stamp(helper, Map.of());
	}

	private static void stamp(GameTestHelper helper, Map<String, Object> config) {
		ServerPlayer player = Scenes.setUp(helper, config);
		for (int x = 0; x < PLOT; x++) {
			for (int z = 0; z < PLOT; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
				for (int y = 1; y <= HEIGHT; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		BlockPos corner = helper.absolutePos(field(BlockPos.ZERO));
		player.snapTo(corner.getX() + 0.5, corner.getY(), corner.getZ() + 0.5);

		Outcome outcome = Stamping.stamp(player, "ballfield", Tier.HAMLET);
		helper.assertTrue(outcome.ok(), outcome.message());
		helper.assertTrue(Towns.at(helper.getLevel(), corner) == null,
				Component.literal("stamping the field founded a town"));
	}

	/** Field position to structure position. */
	private static BlockPos field(BlockPos at) {
		return at.offset(MARGIN, 1, MARGIN);
	}

	private static boolean inside(BlockPos at) {
		return at.getX() >= 0 && at.getX() < SIZE && at.getZ() >= 0 && at.getZ() < SIZE;
	}

	private static boolean clear(GameTestHelper helper, BlockPos at) {
		for (BlockPos part : List.of(at, at.above())) {
			BlockPos rel = field(part);
			BlockState state = helper.getBlockState(rel);
			// A carpet is stepped over.
			if (!state.is(BlockTags.WOOL_CARPETS) && !state.getCollisionShape(helper.getLevel(),
					helper.absolutePos(rel)).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private interface Visit {
		void at(int x, int y, int z);
	}

	private static void everywhere(Visit visit) {
		for (int y = 0; y < HEIGHT; y++) {
			for (int x = 0; x < SIZE; x++) {
				for (int z = 0; z < SIZE; z++) {
					visit.at(x, y, z);
				}
			}
		}
	}

	private static int count(GameTestHelper helper, Predicate<BlockState> wanted) {
		int[] found = {0};
		everywhere((x, y, z) -> {
			if (wanted.test(helper.getBlockState(field(new BlockPos(x, y, z))))) {
				found[0]++;
			}
		});
		return found[0];
	}

	private static void same(GameTestHelper helper, int expected, int actual, String what) {
		helper.assertValueEqual(expected, actual, Component.literal(what));
	}
}
