package ifybi.mod.gametest;

import ifybi.mod.integration.Stamping;
import ifybi.mod.reader.BlockCatalog;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.Towns;
import ifybi.mod.ui.TownAccess.Outcome;
import ifybi.mod.visitor.Visitors;
import ifybi.mod.world.Founding;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.domain.Tier;
import ifybi.rules.structures.RoadRules;
import java.util.ArrayDeque;
import java.util.ArrayList;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;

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

	/**
	 * The prototype's whole question: do villagers stay on an open field, and
	 * leave a free bed and a free workstation beside them alone? Two minutes of
	 * day, looked at on every tick.
	 */
	@GameTest(structure = "ifybi:ballfield_plot", environment = "ifybi:ballfield_visitors",
			maxTicks = 3600, setupTicks = 20)
	public void visitorsStayOnTheFieldAndTakeNothing(GameTestHelper helper) {
		helper.setDayTime(2000);
		stamp(helper);
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(field(BlockPos.ZERO));
		// Bait within a few steps of the shortstop and of first base.
		BlockPos bed = field(new BlockPos(19, 1, 22));
		BlockPos composter = field(new BlockPos(26, 1, 36));
		helper.setBlock(bed, Blocks.WHITE_BED.defaultBlockState()
				.setValue(BedBlock.PART, BedPart.HEAD).setValue(BedBlock.FACING, Direction.NORTH));
		helper.setBlock(bed.south(), Blocks.WHITE_BED.defaultBlockState()
				.setValue(BedBlock.PART, BedPart.FOOT).setValue(BedBlock.FACING, Direction.NORTH));
		helper.setBlock(composter, Blocks.COMPOSTER);
		Set<Villager> moved = new HashSet<>();
		List<Villager> first = new ArrayList<>();

		helper.startSequence()
				.thenWaitUntil(() -> same(helper, Visitors.SPOTS.size(),
						Visitors.at(level, corner).size(), "Visitors"))
				.thenExecute(() -> first.addAll(Visitors.at(level, corner)))
				.thenExecuteFor(2400, () -> {
					List<Villager> now = Visitors.at(level, corner);
					helper.assertTrue(now.equals(first),
							Component.literal("a Visitor was lost or replaced"));
					for (int i = 0; i < now.size(); i++) {
						Villager villager = now.get(i);
						Visitors.Spot spot = Visitors.SPOTS.get(i);
						double away = away(villager, corner.offset(spot.at()));
						helper.assertTrue(away <= spot.roam() + 1.5, Component.literal(
								"Visitor " + i + " is " + away + " from its spot"));
						if (away > 0.9) {
							moved.add(villager);
						}
						helper.assertFalse(villager.getBrain().hasMemoryValue(MemoryModuleType.HOME)
										|| villager.getBrain().hasMemoryValue(MemoryModuleType.JOB_SITE)
										|| villager.getBrain().hasMemoryValue(MemoryModuleType.POTENTIAL_JOB_SITE),
								Component.literal("Visitor " + i + " claimed a bed or a job"));
						helper.assertFalse(villager.canBreed(),
								Component.literal("Visitor " + i + " can breed"));
					}
				})
				.thenExecute(() -> {
					helper.assertTrue(moved.size() >= 5, Component.literal(
							"only " + moved.size() + " Visitors moved about"));
					for (BlockPos bait : List.of(bed, composter)) {
						same(helper, 1, level.getPoiManager().getFreeTickets(helper.absolutePos(bait)),
								"free places at the bait");
					}
				})
				.thenSucceed();
	}

	/** A shoved Visitor walks back, dusk empties the field, and strays are removed. */
	@GameTest(structure = "ifybi:ballfield_plot", environment = "ifybi:ballfield_day",
			maxTicks = 1600, setupTicks = 20)
	public void visitorsComeBackAndGoHome(GameTestHelper helper) {
		helper.setDayTime(2000);
		stamp(helper);
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(field(BlockPos.ZERO));
		BlockPos far = corner.offset(30, 1, 30);
		Visitors.Spot shortstop = Visitors.SPOTS.get(3);

		helper.startSequence()
				.thenWaitUntil(() -> same(helper, Visitors.SPOTS.size(),
						Visitors.at(level, corner).size(), "Visitors"))
				.thenExecute(() -> Visitors.at(level, corner).get(3)
						.snapTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5))
				// Ten seconds: long enough to walk 14 blocks, too short to be put back.
				.thenExecuteAfter(200, () -> {
					double away = away(Visitors.at(level, corner).get(3), corner.offset(shortstop.at()));
					helper.assertTrue(away <= shortstop.roam() + 3,
							Component.literal("still " + away + " blocks from its spot"));
				})
				// One is killed: its place stays empty for the day.
				.thenExecute(() -> Visitors.at(level, corner).get(4).kill(level))
				.thenExecuteAfter(100, () -> same(helper, Visitors.SPOTS.size() - 1,
						Visitors.at(level, corner).size(), "Visitors after a death"))
				.thenExecute(() -> helper.setDayTime(12000))
				.thenExecuteAfter(40, () -> same(helper, 0, tagged(level, corner), "Visitors at dusk"))
				// What a crash would leave behind: a tagged villager nobody holds.
				.thenExecute(() -> {
					Villager stray = EntityType.VILLAGER.create(level, EntitySpawnReason.COMMAND);
					stray.addTag(Visitors.TAG);
					stray.snapTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5);
					level.addFreshEntity(stray);
				})
				.thenExecuteAfter(5, () -> same(helper, 0, tagged(level, corner), "strays"))
				.thenExecute(() -> helper.setDayTime(26000))
				.thenWaitUntil(() -> same(helper, Visitors.SPOTS.size(),
						Visitors.at(level, corner).size(), "Visitors the next morning"))
				// Without its home plate it is not a field any more.
				.thenExecute(() -> helper.setBlock(field(HOME), Blocks.AIR))
				.thenExecuteAfter(40, () -> same(helper, 0, tagged(level, corner),
						"Visitors on a removed field"))
				.thenSucceed();
	}

	/** What players and weather can do to one: a boat, a pillar, a wall, a blow, lightning. */
	@GameTest(structure = "ifybi:ballfield_plot", environment = "ifybi:ballfield_trouble",
			maxTicks = 1200, setupTicks = 20)
	public void visitorsSurviveTrouble(GameTestHelper helper) {
		helper.setDayTime(2000);
		ServerPlayer player = stamp(helper);
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(field(BlockPos.ZERO));
		BlockPos far = corner.offset(30, 1, 30);
		BlockPos plate = corner.offset(Visitors.SPOTS.get(1).at());
		BlockPos firstBase = corner.offset(Visitors.SPOTS.get(2).at());
		BlockPos cell = corner.offset(34, 1, 34);
		BlockPos pillar = corner.offset(Visitors.SPOTS.get(0).at()).offset(2, 0, 0);
		int all = Visitors.SPOTS.size();
		List<Villager> first = new ArrayList<>();

		helper.startSequence()
				.thenWaitUntil(() -> same(helper, all, Visitors.at(level, corner).size(), "Visitors"))
				.thenExecute(() -> {
					first.addAll(Visitors.at(level, corner));
					// The pitcher is left on a pillar too high to climb down from.
					for (int y = 0; y < 8; y++) {
						level.setBlockAndUpdate(pillar.above(y), Blocks.STONE.defaultBlockState());
					}
					put(first.get(0), pillar.above(8));
					// The catcher is put in a boat, a long way from the plate.
					Boat boat = EntityType.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
					boat.snapTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5);
					level.addFreshEntity(boat);
					put(first.get(1), far);
					helper.assertTrue(first.get(1).startRiding(boat, true),
							Component.literal("the catcher would not board"));
					// First base is walled in, and its own spot is built over.
					for (int y = 0; y < 2; y++) {
						level.setBlockAndUpdate(firstBase.above(y), Blocks.STONE.defaultBlockState());
						for (Direction side : Direction.Plane.HORIZONTAL) {
							level.setBlockAndUpdate(cell.relative(side).above(y),
									Blocks.STONE.defaultBlockState());
						}
					}
					put(first.get(2), cell);
					// A stranger hits the shortstop.
					Villager shortstop = first.get(3);
					shortstop.hurtServer(level, level.damageSources().playerAttack(player), 5F);
					helper.assertTrue(shortstop.getHealth() == shortstop.getMaxHealth(),
							Component.literal("a player hurt a Visitor"));
					// Lightning turns a villager into a witch, and copies its tags.
					Difficulty before = level.getDifficulty();
					level.getServer().setDifficulty(Difficulty.NORMAL, true);
					LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level, EntitySpawnReason.COMMAND);
					first.get(4).thunderHit(level, bolt);
					level.getServer().setDifficulty(before, true);
					helper.assertTrue(first.get(4).isRemoved(),
							Component.literal("lightning did nothing, so this proves nothing"));
				})
				.thenExecuteAfter(5, () -> same(helper, 0, level.getEntitiesOfClass(Witch.class,
						new AABB(corner).inflate(PLOT + 20)).size(), "witches"))
				// Longer than a lost Visitor is left to find its own way.
				.thenExecuteAfter(400, () -> {
					helper.assertTrue(away(first.get(1), plate) <= 4 && !first.get(1).isPassenger(),
							Component.literal("the catcher is still in the boat"));
					helper.assertTrue(first.get(0).getY() < pillar.getY() + 2,
							Component.literal("the pitcher is still on the pillar"));
					helper.assertTrue(first.get(2).isRemoved(),
							Component.literal("first base was put back inside the wall, or left in the cell"));
					same(helper, all - 1, Visitors.at(level, corner).size(), "Visitors with a spot built over");
					for (int y = 0; y < 2; y++) {
						level.setBlockAndUpdate(firstBase.above(y), Blocks.AIR.defaultBlockState());
					}
				})
				.thenExecuteAfter(60, () -> {
					same(helper, all, Visitors.at(level, corner).size(), "Visitors once it is clear");
					for (int y = 0; y < 8; y++) {
						level.setBlockAndUpdate(pillar.above(y), Blocks.AIR.defaultBlockState());
					}
					Visitors.reset();
				})
				.thenSucceed();
	}

	/** An explosion that hurts a Resident is a Safety incident; one that hurts a Visitor is not. */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:ballfield_safety",
			maxTicks = 400, setupTicks = 40)
	public void harmToAVisitorIsNotTheTownsFault(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		ServerLevel level = helper.getLevel();
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					// Tagged once it is in the world: a tagged arrival nobody holds is removed.
					Villager visitor = helper.spawn(EntityType.VILLAGER, Scenes.HALL.above(2));
					visitor.addTag(Visitors.TAG);
					visitor.hurtServer(level, level.damageSources().explosion(null, null), 1F);
					helper.assertTrue(visitor.getHealth() < visitor.getMaxHealth(),
							Component.literal("the explosion did nothing, so this proves nothing"));
					same(helper, 0, Scenes.town(helper).incidents.size(), "incidents from a Visitor");
					Villager other = helper.spawn(EntityType.VILLAGER, Scenes.HALL.above(2));
					other.hurtServer(level, level.damageSources().explosion(null, null), 1F);
					same(helper, 1, Scenes.town(helper).incidents.size(), "incidents from anyone else");
					visitor.discard();
					other.discard();
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------------ help

	private static void put(Villager villager, BlockPos at) {
		villager.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
	}

	private static double away(Villager villager, BlockPos spot) {
		return Math.max(Math.abs(villager.getX() - spot.getX() - 0.5),
				Math.abs(villager.getZ() - spot.getZ() - 0.5));
	}

	private static int tagged(ServerLevel level, BlockPos corner) {
		return level.getEntities((Entity) null, new AABB(corner).inflate(PLOT + 20),
				Visitors::isVisitor).size();
	}

	private static ServerPlayer stamp(GameTestHelper helper) {
		return stamp(helper, Map.of());
	}

	private static ServerPlayer stamp(GameTestHelper helper, Map<String, Object> config) {
		Visitors.reset();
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
		return player;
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
