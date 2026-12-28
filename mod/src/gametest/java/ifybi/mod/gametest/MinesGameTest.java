package ifybi.mod.gametest;

import ifybi.mod.dawn.DawnLoop;
import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.world.Containers;
import ifybi.mod.world.Mines;
import ifybi.mod.world.Wages;
import ifybi.rules.Config;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import ifybi.rules.inspector.WageRules;
import ifybi.rules.mines.MineRules;
import ifybi.rules.residents.JobRules;
import ifybi.rules.structures.MineCheck;
import ifybi.rules.world.Column;
import ifybi.rules.world.FieldReader;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.WallSignBlock;

/**
 * Layer 3 for M3's world half (docs/07-testing.md): Ore Mines — the shaft as
 * a road, certification and the survey, the field sweep, payroll, exhaustion
 * and a new depth line, the mine cap, the weekly re-evaluation, and a family
 * arriving where a School has places.
 *
 * <p>Every test builds its scenery into the {@code ifybi:hamlet} structure
 * with {@link Scenes}, founds the town with a real Charter placement, moves
 * it to Village directly (mines unlock there; promotion itself is M2's own
 * story) and drives dawns by moving the world clock, exactly as {@link
 * WorkGameTest} and {@link M2GameTest} do.
 *
 * <p>The shaft is flat, not a staircase: {@code Walks} allows a level step
 * wherever the floor is standable, so a wide, lit, cobblestone plaza south of
 * the barn's own door certifies exactly as a winding tunnel would, and its
 * depth line is a known, constant value — see {@link Scenes#mineCorridor}.
 * The field sits in the same footprint, 1 to 7 blocks under that floor.
 *
 * <p>A worker for a mine test never waits for the Agent or the server-wide
 * market: {@link Scenes#addWorker} seats a Resident directly in a certified
 * House ("a Lease is not listed until the Agent has called, about a week
 * after certification" — 05), which the next dawn's Jobs phase then employs
 * exactly as an organically-arrived worker would.
 */
public class MinesGameTest {

	// South of Scenes.mineBuilding's own door, east of the House's own east
	// wall — a full stone_bricks run at x=12, z=13..19 the template ships,
	// found the hard way when an earlier, wider rectangle breached it (see
	// docs/m3/world-notes.md). Only the Output chest and the Treasury and
	// Granary barrels fall inside this rectangle, skipped cell by cell.
	private static final int CORRIDOR_X = 13;
	private static final int CORRIDOR_Z = 11;
	private static final int CORRIDOR_WIDTH = 7;
	private static final int CORRIDOR_LENGTH = 9;
	private static final Set<BlockPos> CORRIDOR_SKIP = Set.of(
			// The corridor's own (0,0) cell is exactly the [Mine] sign's own
			// column — without this the corridor's floor-and-headroom clearing
			// wipes the sign out from under the Plot it just marked.
			new BlockPos(Scenes.MINE_SIGN.getX(), 0, Scenes.MINE_SIGN.getZ()),
			new BlockPos(Scenes.OUTPUT_CHEST.getX(), 0, Scenes.OUTPUT_CHEST.getZ()),
			new BlockPos(16, 0, 16), new BlockPos(18, 0, 16));

	private static Map<String, Object> villageConfig(Map<String, Object> extra) {
		Map<String, Object> config = new HashMap<>();
		config.put("tiers.hamlet.searchBox", Scenes.SEARCH_BOX);
		config.put("claims.searchBoxGrowth", 1);
		config.put("tiers.village.searchBox", Scenes.SEARCH_BOX);
		config.putAll(extra);
		return config;
	}

	private static void toVillage(GameTestHelper helper) {
		TownState town = Scenes.town(helper);
		town.town = town.town.withTier(Tier.VILLAGE);
	}

	private static void reload(Map<String, Object> config) {
		ModConfig.set(Config.defaults().with(config));
	}

	/** A ready mine building: walls, door, three furnishings, a smithing table anchor. */
	private static void mineBuilding(GameTestHelper helper) {
		Scenes.mineBuilding(helper);
	}

	/** A fresh {@code Mines.check} against the live world, for a failure message. */
	private static String mineFaults(GameTestHelper helper) {
		Config cfg = ModConfig.get();
		var hall = helper.absolutePos(Scenes.HALL);
		var snap = SnapshotReader.copy(helper.getLevel(), hall.getX(), hall.getZ(),
				Scenes.SEARCH_BOX).decode();
		MineCheck check = Mines.check(cfg, snap,
				SnapshotReader.pos(helper.absolutePos(Scenes.MINE_SIGN)));
		return "mine pass=" + check.pass() + " depthLine=" + check.depthLine()
				+ " tunnelBlocks=" + check.tunnelBlocks() + " faults=" + check.faults();
	}

	/**
	 * Right-click every sign again: "one request per Plot per day" (02) means
	 * this is a no-op once a request already stands, but a spot check only
	 * ever re-examines a Plot that is <em>already</em> certified
	 * (`plot.certified() && dice.chance(...)`) — an uncertified Plot's own
	 * first inspection is the only chance it gets until something asks
	 * again, so a wait loop that might straddle more than one dawn keeps
	 * asking rather than trust the very first request to land.
	 */
	private static void reAsk(GameTestHelper helper, ServerPlayer player, BlockPos... signs) {
		for (BlockPos sign : signs) {
			ifybi.mod.world.PlotSigns.requestInspection(helper.getLevel(),
					helper.absolutePos(sign), player);
		}
	}

	/** A fresh {@code HouseRules.checkFromDoor} against the live world, for a failure message. */
	private static String houseFaults(GameTestHelper helper, BlockPos signPos) {
		Config cfg = ModConfig.get();
		var hall = helper.absolutePos(Scenes.HALL);
		var snap = SnapshotReader.copy(helper.getLevel(), hall.getX(), hall.getZ(),
				Scenes.SEARCH_BOX).decode();
		BlockPos door = SnapshotReader.adjacentDoor(helper.getLevel(), helper.absolutePos(signPos));
		if (door == null) {
			return "house: no door beside the sign";
		}
		// Canonicalized, exactly as HouseRules.check(Sign) does for the real
		// pipeline: the 3-arg checkFromDoor(Config, Snapshot, Pos) this
		// helper used to call skips it, which can make a door position not
		// equal that same door's own canonical entry in plotDoors() — a
		// false "shared space onto itself" this helper reported until fixed.
		var canon = ifybi.rules.structures.Doors.canonical(snap, SnapshotReader.pos(door));
		var check = ifybi.rules.structures.HouseRules.checkFromDoor(cfg, snap, canon);
		return "house pass=" + check.pass() + " faults=" + check.faults();
	}

	/** A fresh {@code Workplaces.check} against the live world, for a failure message. */
	private static String workFaults(GameTestHelper helper, BlockPos signPos, JobKind job) {
		Config cfg = ModConfig.get();
		var hall = helper.absolutePos(Scenes.HALL);
		var snap = SnapshotReader.copy(helper.getLevel(), hall.getX(), hall.getZ(),
				Scenes.SEARCH_BOX).decode();
		BlockPos door = SnapshotReader.adjacentDoor(helper.getLevel(), helper.absolutePos(signPos));
		if (door == null) {
			return "work: no door beside the sign";
		}
		var check = ifybi.mod.world.Workplaces.check(cfg, snap, SnapshotReader.pos(door), job);
		return "work pass=" + check.pass() + " grade=" + check.grade() + " count=" + check.count()
				+ " faults=" + check.faults();
	}

	// ------------------------------------------------------- certification

	/**
	 * The whole Ore Mine checklist, certified with its own survey: the
	 * entrance building with a smithing table, the Output and Supplies
	 * chests, a flat road-palette shaft with 70 lit blocks (over the 60
	 * {@code mines.tunnelBlocks.g1} needs), and a field of stone with iron
	 * ore at a known density right under it. The survey samples the whole
	 * field ({@code mines.surveyColumns} raised to cover it), so its own "1
	 * in K" matches the placed density exactly, not merely within a third.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_survey",
			maxTicks = 900, setupTicks = 40)
	public void aMineIsCertifiedWithItsSurvey(GameTestHelper helper) {
		Map<String, Object> config = villageConfig(Map.of("mines.surveyColumns", 500));
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		AtomicReference<UUID> mine = new AtomicReference<>();
		int oreCount = 30;
		long[] placed = {0, 0}; // {rock, ore} actually placed, read back live

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					mineBuilding(helper);
					Scenes.mineChests(helper, player);
					mine.set(Scenes.markMine(helper, player, "iron"));
					helper.assertTrue(mine.get() != null,
							Component.literal("the [Mine] sign marked no Plot"));
					// The shaft and tunnel first, then the field laid around
					// them: CORRIDOR_SKIP's four columns (the sign's own
					// cell, the Output chest, the Treasury, the Granary)
					// are excluded from the field too, not only the
					// corridor's own floor, so ore is never buried under a
					// fixture nothing will ever sweep. This rectangle's own
					// built cell count is a few short of its full area, but
					// the sign's own cell is still reachable — mineBuilding's
					// own spur already gave it a road-palette floor and it
					// is naturally lit; the actual tunnel count the
					// checklist reads runs comfortably over 60 once the
					// door's own approach is counted too. This is a loose
					// sanity floor, not the real pass/fail test.
					int cells = Scenes.mineCorridor(helper, CORRIDOR_X, CORRIDOR_Z,
							CORRIDOR_WIDTH, CORRIDOR_LENGTH, CORRIDOR_SKIP);
					helper.assertTrue(cells >= 50, Component.literal(
							"only " + cells + " tunnel cells were laid; need close to 60"));
					long[] result = Scenes.mineField(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, CORRIDOR_SKIP, Blocks.IRON_ORE, oreCount);
					placed[0] = result[0];
					placed[1] = result[1];
				})
				.thenWaitUntil(() -> {
					reload(config);
					reAsk(helper, player, Scenes.MINE_SIGN);
					Scenes.dawn(helper, day);
					Plot plot = Scenes.town(helper).town.plots().get(mine.get());
					helper.assertTrue(plot != null && plot.certified(), Component.literal(
							"the Mine was not certified after " + day[0] + " dawn(s): "
									+ mineFaults(helper)));
				})
				.thenExecute(() -> {
					Config cfg = ModConfig.get();
					TownState town = Scenes.town(helper);
					Plot plot = town.town.plots().get(mine.get());
					helper.assertValueEqual(Product.IRON, plot.product(),
							Component.literal("product"));
					helper.assertTrue(plot.mine() != null,
							Component.literal("no survey was recorded on the mine"));

					// The ground truth: every column of the Claim, the same
					// band the survey itself reads, counted directly rather
					// than predicted — the Claim reaches past the placed
					// field, and the plate under the rest of it is real rock
					// too, so a hand-derived column count is not the number
					// to check against.
					var hall = helper.absolutePos(Scenes.HALL);
					var snap = SnapshotReader.copy(helper.getLevel(), hall.getX(), hall.getZ(),
							Scenes.SEARCH_BOX).decode();
					MineCheck check = Mines.check(cfg, snap,
							SnapshotReader.pos(helper.absolutePos(Scenes.MINE_SIGN)));
					helper.assertTrue(check.pass(),
							Component.literal("the mine no longer checks out: " + check.faults()));
					long[] truth = groundTruth(helper, snap, town.town.claim(), check.depthLine(),
							Product.IRON, cfg);
					long rock = truth[0];
					long ore = truth[1];
					// Against what mineField actually placed (read back live,
					// right after it ran), not the request: a fixture's own
					// column can shift exactly how many of oreCount's marks
					// land as real, scannable ore.
					helper.assertValueEqual(placed[1], ore,
							Component.literal("placed iron ore blocks found by a direct scan"));
					double density = rock == 0 ? 0 : (double) ore / rock;
					long expectedOneIn = MineRules.oneIn(density);
					long actualOneIn = MineRules.oneIn(plot.mine().surveyDensity());
					helper.assertTrue(Math.abs(actualOneIn - expectedOneIn)
									<= Math.max(1, expectedOneIn / 3),
							Component.literal("survey 1 in " + actualOneIn + ", the ground truth "
									+ "gives 1 in " + expectedOneIn));
					helper.assertValueEqual(rock, plot.mine().rockBlocks(),
							Component.literal("the field's own rock"));
					var expectedRange = WageRules.mineRange(cfg, Tier.VILLAGE, Product.IRON,
							plot.grade());
					helper.assertValueEqual(expectedRange, plot.certification().wageRange(),
							Component.literal("the wage range for iron"));
					helper.assertValueEqual(expectedRange.min(), plot.mine().wage(),
							Component.literal("a fresh mine's wage"));
				})
				.thenSucceed();
	}

	/** Every claim column's band, rock and product counted directly: {rock, ore}. */
	private static long[] groundTruth(GameTestHelper helper, ifybi.rules.world.Snapshot snap,
			Claim claim, int depthLine, Product product, Config cfg) {
		FieldReader reader = FieldReader.of(snap);
		int half = (MineRules.bandLevels(cfg) - 1) / 2;
		long rock = 0;
		long ore = 0;
		var bits = claim.columns();
		for (int i = bits.nextSetBit(0); i >= 0; i = bits.nextSetBit(i + 1)) {
			Column c = claim.box().columnAt(i);
			for (int y = depthLine - half; y <= depthLine + half; y++) {
				var b = reader.block(c.x(), y, c.z());
				if (!b.rock()) {
					continue;
				}
				rock++;
				if (b.product() == product) {
					ore++;
				}
			}
		}
		return new long[] {rock, ore};
	}

	/**
	 * "A ladder is not a shaft" (13, "The shaft is a road"): {@code Walks}
	 * lets a walker climb a ladder, but the road-palette floor test still
	 * runs at every step, and a ladder shaft has no road-palette floor below
	 * it anywhere — the walk cannot get past the door's own spur, so the
	 * checklist fails on too few tunnel blocks.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_ladder",
			maxTicks = 400, setupTicks = 40)
	public void aLadderShaftIsRefused(GameTestHelper helper) {
		Map<String, Object> config = villageConfig(Map.of());
		ServerPlayer player = Scenes.setUp(helper, config);
		AtomicReference<UUID> mine = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					mineBuilding(helper);
					Scenes.mineChests(helper, player);
					mine.set(Scenes.markMine(helper, player, "iron"));
					helper.assertTrue(mine.get() != null,
							Component.literal("the [Mine] sign marked no Plot"));
					// A vertical ladder shaft, ten levels down, right where the
					// spur ends (13,0,11): never a road, however far it climbs.
					for (int y = 0; y >= -10; y--) {
						helper.setBlock(new BlockPos(14, y, 12), Blocks.STONE);
						helper.setBlock(new BlockPos(13, y, 12), Blocks.LADDER.defaultBlockState()
								.setValue(LadderBlock.FACING, Direction.EAST));
					}
				})
				.thenExecute(() -> {
					Config cfg = ModConfig.get();
					var hall = helper.absolutePos(Scenes.HALL);
					var snap = SnapshotReader.copy(helper.getLevel(), hall.getX(), hall.getZ(),
							Scenes.SEARCH_BOX).decode();
					MineCheck check = Mines.check(cfg, snap,
							SnapshotReader.pos(helper.absolutePos(Scenes.MINE_SIGN)));
					helper.assertFalse(check.pass(), Component.literal(
							"a ladder shaft was accepted with " + check.tunnelBlocks()
									+ " tunnel blocks"));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------- sweep

	/**
	 * Forty iron ore blocks in the field; staffed with one worker over three
	 * dawns; the Output chest holds what was actually swept, at the derived
	 * boost, and every swept ore block is now plain stone
	 * (docs/mechanics/13-mines.md, "The field").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_sweep",
			maxTicks = 4000, setupTicks = 40)
	public void theSweepDeliversWhatTheGroundHolds(GameTestHelper helper) {
		Map<String, Object> config = villageConfig(Map.of("mines.surveyColumns", 500));
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		AtomicReference<UUID> mine = new AtomicReference<>();
		AtomicReference<UUID> house = new AtomicReference<>();
		int oreCount = 40;
		int[] targetDay = {0};
		long[] placed = {0, 0}; // {rock, ore} actually placed, read back live

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					mineBuilding(helper);
					Scenes.mineChests(helper, player);
					mine.set(Scenes.markMine(helper, player, "iron"));
					Scenes.mineCorridor(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, CORRIDOR_SKIP);
					// The field laid around the shaft/tunnel, not under it:
					// CORRIDOR_SKIP's own four columns excluded here too.
					long[] result = Scenes.mineField(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, CORRIDOR_SKIP, Blocks.IRON_ORE, oreCount);
					placed[0] = result[0];
					placed[1] = result[1];
					house.set(Scenes.markHouse(helper, player));
				})
				.thenWaitUntil(() -> {
					reload(config);
					reAsk(helper, player, Scenes.MINE_SIGN, Scenes.HOUSE_SIGN);
					Scenes.dawn(helper, day);
					TownState town = Scenes.town(helper);
					Plot minePlot = town.town.plots().get(mine.get());
					Plot housePlot = town.town.plots().get(house.get());
					helper.assertTrue(minePlot != null && minePlot.certified()
							&& housePlot != null && housePlot.certified(), Component.literal(
							"not both certified after " + day[0] + " dawn(s): "
									+ mineFaults(helper) + "; " + houseFaults(helper, Scenes.HOUSE_SIGN)));
				})
				.thenExecute(() -> Scenes.addWorker(helper, house.get()))
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					helper.assertFalse(Scenes.town(helper).town.workers().isEmpty(),
							Component.literal("no worker resident found"));
					Resident r = Scenes.town(helper).town.workers().get(0);
					helper.assertTrue(r.job() == JobKind.MINE_WORKER, Component.literal(
							"the worker took " + r.job() + " after " + day[0] + " dawn(s)"));
					targetDay[0] = Scenes.town(helper).town.lastDawn() + 3;
				})
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.lastDawn() >= targetDay[0],
							Component.literal("fewer than 3 dawns of sweeping ran"));
				})
				.thenExecute(() -> {
					Config cfg = ModConfig.get();
					int remainingOre = 0;
					int stoneCount = 0;
					for (int dx = 0; dx < CORRIDOR_WIDTH; dx++) {
						for (int dz = 0; dz < CORRIDOR_LENGTH; dz++) {
							for (int y = -7; y <= -1; y++) {
								var st = helper.getBlockState(
										new BlockPos(CORRIDOR_X + dx, y, CORRIDOR_Z + dz));
								if (st.is(Blocks.IRON_ORE)) {
									remainingOre++;
								} else if (st.is(Blocks.STONE)) {
									stoneCount++;
								}
							}
						}
					}
					// Against what mineField actually placed (read back live,
					// right after it ran), not a computed constant: the
					// field is laid around the shaft/tunnel now, so the
					// four CORRIDOR_SKIP columns hold no field cells at all,
					// and this loop still scans every column in the
					// rectangle, skip included.
					helper.assertValueEqual(placed[0], (long) (remainingOre + stoneCount),
							Component.literal("every field cell should be ore or stone"));
					helper.assertTrue(remainingOre < placed[1],
							Component.literal("no ore was swept to stone"));
					long swept = placed[1] - remainingOre;
					double boost = Economy.outputBoost(cfg, Product.IRON);
					double expected = swept * Product.IRON.itemsPerBlock(cfg)
							* Product.IRON.recovery(cfg) * boost * cfg.d("mines.outputMultiplier");
					var chest = Containers.at(helper.getLevel(),
							helper.absolutePos(Scenes.OUTPUT_CHEST));
					int chestIron = Containers.count(chest, Items.RAW_IRON);
					helper.assertTrue(Math.abs(chestIron - Math.floor(expected)) <= 1,
							Component.literal("Output chest has " + chestIron + " raw iron, "
									+ swept + " ore swept, expected about " + expected));
				})
				.thenSucceed();
	}

	/**
	 * An Output chest already full of other goods loses the day's delivery
	 * and posts the {@code outputFull} notice, at the chest's own position
	 * ({@code EffectApplier}); the mine keeps sweeping regardless.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_full_output",
			maxTicks = 3000, setupTicks = 40)
	public void aFullOutputChestPostsANotice(GameTestHelper helper) {
		Map<String, Object> config = villageConfig(Map.of("mines.surveyColumns", 500));
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		AtomicReference<UUID> mine = new AtomicReference<>();
		AtomicReference<UUID> house = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					mineBuilding(helper);
					Scenes.mineChests(helper, player);
					mine.set(Scenes.markMine(helper, player, "iron"));
					Scenes.mineCorridor(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, CORRIDOR_SKIP);
					Scenes.mineField(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, Blocks.IRON_ORE, 20);
					house.set(Scenes.markHouse(helper, player));
				})
				.thenWaitUntil(() -> {
					reload(config);
					reAsk(helper, player, Scenes.MINE_SIGN, Scenes.HOUSE_SIGN);
					Scenes.dawn(helper, day);
					TownState town = Scenes.town(helper);
					helper.assertTrue(town.town.plots().get(mine.get()).certified()
									&& town.town.plots().get(house.get()).certified(),
							Component.literal("not both certified after " + day[0] + " dawn(s): "
							+ mineFaults(helper) + "; " + houseFaults(helper, Scenes.HOUSE_SIGN)));
				})
				.thenExecute(() -> {
					Scenes.addWorker(helper, house.get());
					// Fill the Output chest completely with something else,
					// so any delivery this dawn onward has nowhere to go.
					var chest = Containers.at(helper.getLevel(),
							helper.absolutePos(Scenes.OUTPUT_CHEST));
					for (int slot = 0; slot < chest.getContainerSize(); slot++) {
						chest.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
					}
				})
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					helper.assertFalse(Scenes.town(helper).town.workers().isEmpty(),
							Component.literal("no worker resident found"));
					Resident r = Scenes.town(helper).town.workers().get(0);
					helper.assertTrue(r.job() == JobKind.MINE_WORKER, Component.literal(
							"the worker took " + r.job() + " after " + day[0] + " dawn(s)"));
				})
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					Plot plot = Scenes.town(helper).town.plots().get(mine.get());
					helper.assertTrue(plot.mine().sweptBlocks() > 0, Component.literal(
							"no sweeping happened after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					var chest = Containers.at(helper.getLevel(),
							helper.absolutePos(Scenes.OUTPUT_CHEST));
					helper.assertValueEqual(0, Containers.count(chest, Items.RAW_IRON),
							Component.literal("raw iron reached a full Output chest"));
					helper.assertValueEqual(27 * 64,
							Containers.count(chest, Items.COBBLESTONE),
							Component.literal("the chest's own cobblestone was disturbed"));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------ payroll

	/**
	 * A wage at the ceiling and a Treasury of two diamonds: payroll fails
	 * inside three dawns, the worker quits, and the mine keeps standing,
	 * unstaffed (docs/mechanics/13, "Payroll").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_overpay",
			maxTicks = 4000, setupTicks = 40)
	public void anOverpaidMineEmptiesTheTreasuryAndLosesItsWorkers(GameTestHelper helper) {
		Map<String, Object> config = villageConfig(Map.of("mines.surveyColumns", 500));
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		AtomicReference<UUID> mine = new AtomicReference<>();
		AtomicReference<UUID> house = new AtomicReference<>();
		AtomicReference<UUID> workerId = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					mineBuilding(helper);
					Scenes.mineChests(helper, player);
					mine.set(Scenes.markMine(helper, player, "iron"));
					Scenes.mineCorridor(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, CORRIDOR_SKIP);
					Scenes.mineField(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, Blocks.IRON_ORE, 10);
					house.set(Scenes.markHouse(helper, player));
				})
				.thenWaitUntil(() -> {
					reload(config);
					reAsk(helper, player, Scenes.MINE_SIGN, Scenes.HOUSE_SIGN);
					Scenes.dawn(helper, day);
					TownState town = Scenes.town(helper);
					helper.assertTrue(town.town.plots().get(mine.get()).certified()
									&& town.town.plots().get(house.get()).certified(),
							Component.literal("not both certified after " + day[0] + " dawn(s): "
							+ mineFaults(helper) + "; " + houseFaults(helper, Scenes.HOUSE_SIGN)));
				})
				.thenExecute(() -> workerId.set(Scenes.addWorker(helper, house.get())))
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					Resident r = Scenes.town(helper).town.residents().get(workerId.get());
					helper.assertTrue(r != null && r.job() == JobKind.MINE_WORKER, Component.literal(
							"the worker took " + (r == null ? "no job (Household left)" : r.job())
									+ " after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState town = Scenes.town(helper);
					// The ceiling: Wages.setWage clamps anything above it down
					// to the range's own maximum.
					String refusal = Wages.setWage(town, mine.get(), Double.MAX_VALUE);
					helper.assertTrue(refusal == null,
							Component.literal("the wage was refused: " + refusal));
					// The chest is the source of truth (13, "Payroll"): two
					// diamonds in the barrel itself, and an empty ledger.
					town.town = town.town.withLedger(town.town.ledger().withMarks(0));
					net.minecraft.world.Container barrel = ifybi.mod.world.Containers.at(
							helper.getLevel(), helper.absolutePos(Scenes.TREASURY));
					helper.assertTrue(barrel != null, Component.literal("no Treasury barrel"));
					ifybi.mod.world.Containers.insert(barrel,
							new net.minecraft.world.item.ItemStack(
									net.minecraft.world.item.Items.DIAMOND, 2));
				})
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					Resident r = Scenes.town(helper).town.residents().get(workerId.get());
					// unemployedLeaveDays can take the whole Household out of
					// the town after it quits the mine; gone is as unstaffed
					// as unemployed is, for this assertion's own purpose.
					helper.assertTrue(r == null || r.workplace() == null, Component.literal(
							"the worker still holds the mine job after " + day[0] + " dawn(s), "
									+ "unpaidDays=" + (r == null ? -1 : r.unpaidDays())));
				})
				.thenExecute(() -> {
					Plot plot = Scenes.town(helper).town.plots().get(mine.get());
					helper.assertTrue(plot.certified(),
							Component.literal("the mine itself was decertified, not just unstaffed"));
				})
				.thenSucceed();
	}

	// --------------------------------------------------------- exhaustion

	/**
	 * An inflated dig rate sweeps the whole Claim's rock in one dawn, so the
	 * field halts as exhausted without needing a genuinely tiny Claim;
	 * extending the shaft and re-inspecting opens a fresh band
	 * (docs/mechanics/13, "The field": "extend the shaft to a new depth
	 * line, which opens a fresh band").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_exhaust",
			maxTicks = 3000, setupTicks = 40)
	public void aSweptOutFieldHaltsAndANewDepthReopensIt(GameTestHelper helper) {
		Map<String, Object> config = villageConfig(Map.of(
				"mines.surveyColumns", 500, "mines.digRate.village", 1_000_000));
		// The inflated dig rate above is what exhausts the first band in one
		// dawn without a genuinely tiny Claim; kept for the re-inspection
		// step it would also exhaust the freshly reopened band in the very
		// same dawn it un-halts, before this test's own next check ever
		// sees "halted() == null" — so the last phase reloads with the
		// ordinary dig rate instead, same as every other mine scene's own.
		Map<String, Object> reopenedConfig = villageConfig(Map.of("mines.surveyColumns", 500));
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		AtomicReference<UUID> mine = new AtomicReference<>();
		AtomicReference<UUID> house = new AtomicReference<>();
		int[] oldDepth = {0};
		int[] newDepth = {0};
		int[] targetDay = {0};
		int[] oldSweptSize = {0};

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					mineBuilding(helper);
					Scenes.mineChests(helper, player);
					mine.set(Scenes.markMine(helper, player, "iron"));
					Scenes.mineCorridor(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, CORRIDOR_SKIP);
					Scenes.mineField(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, Blocks.IRON_ORE, 10);
					house.set(Scenes.markHouse(helper, player));
				})
				.thenWaitUntil(() -> {
					reload(config);
					reAsk(helper, player, Scenes.MINE_SIGN, Scenes.HOUSE_SIGN);
					Scenes.dawn(helper, day);
					TownState town = Scenes.town(helper);
					helper.assertTrue(town.town.plots().get(mine.get()).certified()
									&& town.town.plots().get(house.get()).certified(),
							Component.literal("not both certified after " + day[0] + " dawn(s): "
							+ mineFaults(helper) + "; " + houseFaults(helper, Scenes.HOUSE_SIGN)));
				})
				.thenExecute(() -> Scenes.addWorker(helper, house.get()))
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					Plot plot = Scenes.town(helper).town.plots().get(mine.get());
					helper.assertTrue(plot.mine() != null
									&& plot.mine().halted() == ifybi.rules.domain.OreMine.HaltReason.EXHAUSTED,
							Component.literal("the mine did not halt as exhausted after "
									+ day[0] + " dawn(s): "
									+ (plot.mine() == null ? "no mine" : plot.mine().halted())));
					oldDepth[0] = plot.mine().depthLine();
					oldSweptSize[0] = plot.mine().swept().size();
				})
				.thenExecute(() -> {
					// "Extend the shaft to a new depth line" (13, "The
					// field"), for real: two more free one-block drops south
					// of the flat corridor's own last row, then a fresh
					// request. ShaftRules.checkFromDoor now reads the depth
					// line as the shaft's lowest walked block (fixed —
					// docs/m3/rules-notes.md, "5.5"), so this actually
					// exercises the re-dig-and-reinspect path the M3 world
					// notes could not drive before that fix landed.
					int relativeY = Scenes.mineCorridorDeeper(helper, CORRIDOR_X,
							CORRIDOR_Z + CORRIDOR_LENGTH, 2);
					// mineCorridorDeeper answers in the structure's own
					// relative coordinates, the same as every other Scenes
					// builder; depthLine is always absolute (ShaftRules
					// reads real Snapshot y), so this converts once here
					// rather than leaving the two compared apples to oranges.
					newDepth[0] = relativeY + helper.absolutePos(BlockPos.ZERO).getY();
					reAsk(helper, player, Scenes.MINE_SIGN);
					targetDay[0] = Scenes.town(helper).town.lastDawn() + 1;
				})
				.thenWaitUntil(() -> {
					// Exactly one dawn, not an open-ended wait: with the
					// ordinary dig rate the reopened band is genuinely large
					// (the whole Claim, since deepened() clears swept), so
					// waiting on "halted() == null" directly risks looping
					// hundreds of dawns past the very one it un-halts on —
					// long enough at any real dig rate to sweep the band
					// back out and halt it again, which is what a first
					// version of this check did, unboundedly, until it
					// failed at whatever day the field happened to
					// re-exhaust on.
					reload(reopenedConfig);
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.lastDawn() >= targetDay[0],
							Component.literal("no dawn ran after the re-request"));
				})
				.thenExecute(() -> {
					Plot plot = Scenes.town(helper).town.plots().get(mine.get());
					helper.assertTrue(plot.mine() != null && plot.mine().halted() == null,
							Component.literal("still halted the first dawn after re-inspection: "
									+ mineFaults(helper) + " certified=" + plot.certified()
									+ " mine.depthLine="
									+ (plot.mine() == null ? "null" : plot.mine().depthLine())
									+ " mine.bandDepth="
									+ (plot.mine() == null ? "null" : plot.mine().bandDepth())
									+ " mine.swept.size="
									+ (plot.mine() == null ? "null" : plot.mine().swept().size())
									+ " oldDepth=" + oldDepth[0] + " newDepth=" + newDepth[0]));
					helper.assertValueEqual(newDepth[0], plot.mine().depthLine(),
							Component.literal("the depth line did not move to the new bottom"));
					helper.assertTrue(plot.mine().depthLine() < oldDepth[0], Component.literal(
							"the new depth line (" + plot.mine().depthLine()
									+ ") is not lower than the old one (" + oldDepth[0] + ")"));
					helper.assertValueEqual(plot.mine().depthLine(), plot.mine().bandDepth(),
							Component.literal("bandDepth did not move with the new depth line"));
					// Not "swept is empty": the same dawn that re-certifies
					// also sweeps (8.5 runs after 4, docs/m3/world-notes.md,
					// "The dawn order"), so a freshly reopened band already
					// has this one dawn's own progress in it. What deepened()
					// promises is that the old (exhausted) band's own swept
					// columns are gone, which one dawn's worth of the new
					// band being far smaller than the whole old, fully-swept
					// one demonstrates without needing an empty set.
					helper.assertTrue(plot.mine().swept().size() < oldSweptSize[0], Component.literal(
							"swept still carries as much as the old (halted) band's own "
									+ oldSweptSize[0] + " columns: " + plot.mine().swept().size()));
				})
				.thenSucceed();
	}

	// ----------------------------------------------------------- the cap

	/**
	 * "Cap ... 1 at Village" (13): a second {@code [Mine]} sign in the same
	 * Village-tier town, a fresh door elsewhere, is refused and creates no
	 * second Plot.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_cap",
			maxTicks = 400, setupTicks = 40)
	public void theMineCapRefusesASecondSponsorMine(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper, villageConfig(Map.of()));

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					mineBuilding(helper);
					Scenes.mineChests(helper, player);
					UUID first = Scenes.markMine(helper, player, "iron");
					helper.assertTrue(first != null,
							Component.literal("the first mine sign was refused"));

					// A second door and [Mine] sign, well clear of the first —
					// where the ordinary barn's own door would be, unused by
					// any mine scene now that Scenes.mineBuilding has its own
					// separate spot.
					Scenes.door(helper, new BlockPos(7, 1, 8), Direction.SOUTH);
					helper.setBlock(new BlockPos(7, 2, 9), Blocks.OAK_WALL_SIGN.defaultBlockState()
							.setValue(WallSignBlock.FACING, Direction.SOUTH));
					Scenes.sign(helper, player, new BlockPos(7, 2, 9), "[Mine]", "coal");

					TownState town = Scenes.town(helper);
					helper.assertValueEqual(1, town.town.minePlots().size(), Component.literal(
							"a second Mine Plot was created despite the cap"));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------- reevaluation

	/**
	 * A worker on a floor-wage mine, the only Job in town at first; a Grade
	 * 5 Farmer appears, injected directly the way a second Town's own
	 * residents are elsewhere (no real barn needed a second time — this
	 * tests the re-evaluation, not a second building's own checklist); the
	 * worker switches within the week and picks up the cooldown
	 * (docs/mechanics/13, "How workers choose").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_switch",
			maxTicks = 4000, setupTicks = 40)
	public void aWorkerSwitchesToABetterJobAfterAWeek(GameTestHelper helper) {
		Map<String, Object> config = villageConfig(
				Map.of("mines.surveyColumns", 500, "mines.reevaluateDays", 1));
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		AtomicReference<UUID> mine = new AtomicReference<>();
		AtomicReference<UUID> house = new AtomicReference<>();
		AtomicReference<UUID> workerId = new AtomicReference<>();
		AtomicReference<UUID> farm = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					mineBuilding(helper);
					Scenes.mineChests(helper, player);
					mine.set(Scenes.markMine(helper, player, "iron"));
					Scenes.mineCorridor(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, CORRIDOR_SKIP);
					Scenes.mineField(helper, CORRIDOR_X, CORRIDOR_Z, CORRIDOR_WIDTH,
							CORRIDOR_LENGTH, Blocks.IRON_ORE, 10);
					house.set(Scenes.markHouse(helper, player));
				})
				.thenWaitUntil(() -> {
					reload(config);
					reAsk(helper, player, Scenes.MINE_SIGN, Scenes.HOUSE_SIGN);
					Scenes.dawn(helper, day);
					TownState town = Scenes.town(helper);
					helper.assertTrue(town.town.plots().get(mine.get()).certified()
									&& town.town.plots().get(house.get()).certified(),
							Component.literal("not both certified after " + day[0] + " dawn(s): "
							+ mineFaults(helper) + "; " + houseFaults(helper, Scenes.HOUSE_SIGN)));
				})
				.thenExecute(() -> workerId.set(Scenes.addWorker(helper, house.get())))
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					Resident r = Scenes.town(helper).town.residents().get(workerId.get());
					helper.assertTrue(r != null && r.job() == JobKind.MINE_WORKER, Component.literal(
							"the worker took " + (r == null ? "no job (Household left)" : r.job())
									+ " after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState town = Scenes.town(helper);
					Config cfg = ModConfig.get();
					UUID farmId = UUID.randomUUID();
					Certification cert = Certification.workplace(5, 5, town.town.lastDawn());
					Plot farmPlot = Plot.workplace(farmId, JobKind.FARMER, cert);
					town.town = town.town.withPlot(farmPlot);
					farm.set(farmId);

					Plot minePlot = town.town.plots().get(mine.get());
					double mineAttraction = JobRules.attraction(cfg, minePlot);
					double farmAttraction = JobRules.attraction(cfg, farmPlot);
					helper.assertTrue(JobRules.worthSwitching(cfg, mineAttraction, farmAttraction),
							Component.literal("the injected Farmer (" + farmAttraction
									+ ") is not 25% better than the mine (" + mineAttraction + ")"));
				})
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					Resident r = Scenes.town(helper).town.residents().get(workerId.get());
					helper.assertTrue(r != null && r.job() == JobKind.FARMER, Component.literal(
							"after " + day[0] + " dawn(s) the worker is still "
									+ (r == null ? "gone (Household left)" : r.job())));
				})
				.thenExecute(() -> {
					TownState town = Scenes.town(helper);
					Resident r = town.town.residents().get(workerId.get());
					helper.assertValueEqual(farm.get(), r.workplace(),
							Component.literal("workplace"));
					helper.assertTrue(r.moveCooldownUntil() > town.town.lastDawn(),
							Component.literal("no cooldown was set after switching"));
				})
				.thenSucceed();
	}

	// -------------------------------------------------------- re-matching

	/**
	 * "On arrival, and each dawn while unemployed, a Household's worker
	 * takes a Job" (06, "Jobs") — read literally: a worker who arrives
	 * before any Workplace exists is not stuck unemployed forever once one
	 * is. {@code TownDawn.assignJobs} (step 7) already loops over every
	 * currently-unemployed worker each dawn, not only the newly arrived
	 * one, so this is a regression test for that behaviour rather than a
	 * fix — the screens half's own finding (docs/m3/ui-notes.md, "A
	 * second, unrelated finding") does not reproduce against the merged
	 * world half's own {@code TownDawn}, and this pins it down.
	 *
	 * <p>The Household is seated directly ({@link Scenes#addWorker}, the
	 * same bypass {@link #aWorkerSwitchesToABetterJobAfterAWeek} uses) so
	 * this tests the re-match, not the market's own Lease-choosing path;
	 * the Workplace is injected the same way that test's own Farmer is,
	 * timed two dawns after the worker is seated rather than certified
	 * from the start.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_rematch",
			maxTicks = 2000, setupTicks = 40)
	public void anUnemployedWorkerTakesAJobCertifiedLater(GameTestHelper helper) {
		Map<String, Object> config = villageConfig(Map.of());
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		AtomicReference<UUID> house = new AtomicReference<>();
		AtomicReference<UUID> workerId = new AtomicReference<>();
		AtomicReference<UUID> farm = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					house.set(Scenes.markHouse(helper, player));
				})
				.thenWaitUntil(() -> {
					reload(config);
					reAsk(helper, player, Scenes.HOUSE_SIGN);
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.plots().get(house.get()).certified(),
							Component.literal("the House was not certified after " + day[0]
									+ " dawn(s): " + houseFaults(helper, Scenes.HOUSE_SIGN)));
				})
				.thenExecute(() -> workerId.set(Scenes.addWorker(helper, house.get())))
				.thenWaitUntil(() -> {
					// No Workplace exists in the town at all yet: the worker
					// has to stay unemployed, not merely jobless at a Job
					// that has no room.
					reload(config);
					Scenes.dawn(helper, day);
					Resident r = Scenes.town(helper).town.residents().get(workerId.get());
					helper.assertTrue(r != null && r.job() == null, Component.literal(
							"the worker already holds a job with no Workplace in town: "
									+ (r == null ? "gone (Household left)" : r.job())));
				})
				.thenExecute(() -> {
					// "A Workplace is certified two dawns later": injected
					// directly, the same way aWorkerSwitchesToABetterJobAfterAWeek's
					// own Farmer is — this is the Jobs step's own re-match,
					// not a second building's checklist.
					TownState town = Scenes.town(helper);
					UUID farmId = UUID.randomUUID();
					Certification cert = Certification.workplace(1, 1, town.town.lastDawn());
					Plot farmPlot = Plot.workplace(farmId, JobKind.FARMER, cert);
					town.town = town.town.withPlot(farmPlot);
					farm.set(farmId);
				})
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					Resident r = Scenes.town(helper).town.residents().get(workerId.get());
					helper.assertTrue(r != null && farm.get().equals(r.workplace()),
							Component.literal("the worker did not take the newly certified Job "
									+ "after " + day[0] + " dawn(s): "
									+ (r == null ? "gone (Household left)" : r.job())));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------ family

	// East of the Town Hall's own column (12), clear of the House cluster
	// (whose walls and door run through x 7..12, z 13..14). Wide enough
	// (walls at 13 and 21) that the Treasury barrel at (16,1,16) and the
	// Granary barrel at (18,1,16) — the signs standing on them, which the
	// Teacher's own markHouse call still needs intact to write
	// "[Treasury]"/"[Granary]" on — both fall inside the room as obstacles
	// rather than sitting on a wall a leaky skip would have to patch
	// around; only those two columns' own bottom two blocks are left
	// alone. All four beds sit in the one row nearest the north wall (z
	// 13/14, foot then head), well clear of the door's own threshold at z
	// 17/18 — a bed placed foot-at-16-facing-south once landed its head
	// at z 17, right against the door, which blocked the Fill that
	// {@code HouseRules} walks from the door's inner side and made the
	// whole checklist pick the unbounded *outdoor* side instead (the
	// "Opens onto shared space"/"Not enclosed"/"No bed" faults this scene
	// used to fail with all traced back to that one cell, not to distance
	// from the School or the Teacher's House at all).
	private static final BlockPos FAMILY_DOOR = new BlockPos(15, 1, 18);
	private static final BlockPos FAMILY_SIGN = new BlockPos(15, 2, 19);

	private static void familyHouse(GameTestHelper helper) {
		for (int x = 13; x <= 21; x++) {
			for (int z = 12; z <= 18; z++) {
				boolean obstacle = z == 16 && (x == 16 || x == 18);
				boolean wall = x == 13 || x == 21 || z == 12 || z == 18;
				for (int y = 1; y <= 3; y++) {
					if (obstacle && y <= 2) {
						continue; // the Treasury/Granary barrels, and their signs, stand here
					}
					helper.setBlock(new BlockPos(x, y, z),
							wall ? Blocks.STONE_BRICKS : Blocks.AIR);
				}
				helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE_BRICKS);
			}
		}
		helper.setBlock(new BlockPos(15, 4, 13), Blocks.GLOWSTONE);
		helper.setBlock(new BlockPos(19, 4, 13), Blocks.GLOWSTONE);
		helper.setBlock(new BlockPos(15, 4, 17), Blocks.GLOWSTONE);
		helper.setBlock(new BlockPos(19, 4, 17), Blocks.GLOWSTONE);
		// One row, four beds, foot then head, north wall to south: z 13 is
		// the foot, z 14 the head, x 14/15/16/17 one bed each.
		Scenes.bed(helper, new BlockPos(14, 1, 13), Direction.SOUTH);
		Scenes.bed(helper, new BlockPos(15, 1, 13), Direction.SOUTH);
		Scenes.bed(helper, new BlockPos(16, 1, 13), Direction.SOUTH);
		Scenes.bed(helper, new BlockPos(17, 1, 13), Direction.SOUTH);
		Scenes.door(helper, FAMILY_DOOR, Direction.SOUTH);
		// A road within the door's own 32-block reach (03, "Reachability"):
		// the door faces south, away from the template's own street at
		// z~11/12, so a straight walk out the door never finds one on its
		// own — a short cobblestone spur west along the door's own row,
		// then north along the wall, back to that street.
		for (int x = 12; x <= 15; x++) {
			helper.setBlock(new BlockPos(x, 0, 19), Blocks.COBBLESTONE);
		}
		for (int z = 11; z <= 19; z++) {
			helper.setBlock(new BlockPos(12, 0, z), Blocks.COBBLESTONE);
		}
	}

	/**
	 * A Village with a certified Grade 1 School, a Teacher hired at the
	 * wage floor, and a four-bed House open: a Household forced to
	 * {@code familyTwoChildren} arrives through {@link
	 * DawnLoop#arriveNowBlocking} the dawn after the School is staffed, and
	 * its two children hold School places the very next dawn — their
	 * Puppets, baby villagers, sleep in the House's beds at night
	 * (docs/mechanics/06, "Puppets"; "A School with no Teacher on staff has
	 * no places").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_family",
			maxTicks = 6000, setupTicks = 40)
	public void aFamilyArrivesTheDawnAfterASchoolIsStaffed(GameTestHelper helper) {
		Map<String, Object> config = villageConfig(Map.of(
				"agent.arrivalDays", 1,
				"households.mix.single", 0.0,
				"households.mix.couple", 0.0,
				"households.mix.familyOneChild", 0.0,
				"households.mix.familyTwoChildren", 1.0,
				// This scene builds one Workplace, the Grade 1 School, whose
				// own single Teacher slot the teacherHouse's own worker
				// already holds by the time the family arrives (the
				// javadoc's own "the dawn after a School is staffed"). "A
				// Household arrives only if its worker can find a Job" (06),
				// so the arriving family's own worker needs a second, free
				// Teacher place at the very Grade 1 the scene is about — a
				// second Workplace built purely to give it one would test
				// nothing the School doesn't already; raising this one
				// config number keeps the School Grade 1 exactly as the
				// javadoc says while giving its own capacity room for both.
				"structures.workplace.capacity.g1", 2));
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		AtomicReference<UUID> school = new AtomicReference<>();
		AtomicReference<UUID> teacherHouse = new AtomicReference<>();
		AtomicReference<UUID> famHouse = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					toVillage(helper);
					schoolBuilding(helper);
					school.set(Scenes.markWork(helper, player, "teacher"));
					helper.assertTrue(school.get() != null,
							Component.literal("the [School] sign marked no Plot"));
					teacherHouse.set(Scenes.markHouse(helper, player));
					familyHouse(helper);
					helper.setBlock(FAMILY_SIGN, Blocks.OAK_SIGN);
					Scenes.sign(helper, player, FAMILY_SIGN, "[House]", "Family House");
				})
				.thenWaitUntil(() -> {
					reload(config);
					reAsk(helper, player, Scenes.HOUSE_SIGN, Scenes.WORK_SIGN, FAMILY_SIGN);
					Scenes.dawn(helper, day);
					TownState town = Scenes.town(helper);
					famHouse.set(famHousePlotId(town, teacherHouse.get()));
					boolean ready = town.town.plots().get(school.get()).certified()
							&& town.town.plots().get(teacherHouse.get()).certified()
							&& famHouse.get() != null && town.town.plots().get(famHouse.get())
									.certified();
					helper.assertTrue(ready, Component.literal(
							"not everything certified after " + day[0] + " dawn(s): school="
									+ workFaults(helper, Scenes.WORK_SIGN, JobKind.TEACHER)
									+ " teacherHouse="
									+ houseFaults(helper, Scenes.HOUSE_SIGN)
									+ " famHouse=" + (famHouse.get() == null ? "no Plot found"
											: houseFaults(helper, FAMILY_SIGN))));
				})
				.thenExecute(() -> {
					ifybi.mod.world.Leases.setPrice(Scenes.town(helper), famHouse.get(), 2.0);
					Scenes.addWorker(helper, teacherHouse.get());
				})
				.thenWaitUntil(() -> {
					reload(config);
					Scenes.dawn(helper, day);
					helper.assertFalse(Scenes.town(helper).town.workers().isEmpty(),
							Component.literal("no worker resident found"));
					Resident r = Scenes.town(helper).town.workers().get(0);
					helper.assertTrue(r.job() == JobKind.TEACHER, Component.literal(
							"the worker took " + r.job() + " after " + day[0] + " dawn(s)"));
				})
				.thenWaitUntil(() -> {
					// The Agent's own visit, sped up (agent.arrivalDays=1),
					// before the family House is biddable at all (05).
					reload(config);
					Scenes.dawn(helper, day);
					Plot fam = Scenes.town(helper).town.plots().get(famHouse.get());
					helper.assertTrue(fam.appraisal() != null && fam.appraisal().appraised(),
							Component.literal("the family House was not appraised after "
									+ day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					int before = Scenes.town(helper).town.residentCount();
					var result = DawnLoop.arriveNowBlocking(helper.getLevel().getServer(),
							Scenes.town(helper), 1);
					helper.assertTrue(result != null && result.arrived() == 1, Component.literal(
							"arriveNowBlocking did not place the family: "
									+ (result == null ? "null result" : result.stop())));
					helper.assertValueEqual(before + 4, Scenes.town(helper).town.residentCount(),
							Component.literal("residents after the family arrived"));
				})
				.thenWaitUntil(() -> {
					// "The dawn after a School is staffed": school places are
					// assigned the next real dawn, not by arriveNowBlocking
					// itself.
					reload(config);
					Scenes.dawn(helper, day);
					TownState town = Scenes.town(helper);
					long placed = town.town.residents().values().stream()
							.filter(Resident::isChild)
							.filter(r -> school.get().equals(r.workplace()))
							.count();
					helper.assertTrue(placed >= 2, Component.literal(
							placed + " of 2 children hold a School place after " + day[0]
									+ " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState town = Scenes.town(helper);
					long householdsOfFour = town.town.households().values().stream()
							.filter(h -> h.shape() == HouseholdShape.FAMILY_TWO_CHILDREN)
							.count();
					helper.assertValueEqual(1L, householdsOfFour,
							Component.literal("households of four (worker, partner, two children)"));
				})
				.thenExecute(() -> helper.setDayTime(13000))
				.thenWaitUntil(() -> {
					TownState town = Scenes.town(helper);
					long asleep = 0;
					for (Resident r : town.town.residents().values()) {
						if (!r.isChild()) {
							continue;
						}
						UUID entityId = town.puppets.get(r.id());
						if (entityId == null) {
							continue;
						}
						var entity = helper.getLevel().getEntity(entityId);
						if (entity instanceof Villager v && v.isSleeping()) {
							asleep++;
						}
					}
					helper.assertTrue(asleep >= 2, Component.literal(
							asleep + " of 2 children's Puppets are asleep at night"));
				})
				.thenSucceed();
	}

	/**
	 * {@code Scenes.barn}'s own 4x4 interior (walls 5..10) sits at exactly
	 * {@code structures.house.minFloorBlocks} (12) once its own four
	 * furnishings (anchor, chest, crafting table, lantern) are subtracted —
	 * zero slack for anything more. A School's own five bookshelves (over
	 * {@code structures.workplace.count.teacher.g1}'s 2) pushed it under
	 * that floor, failing "Too small" outright. This is the same building,
	 * widened east (walls 5 and 13, not 5 and 10) so the extra furnishings
	 * have room: {@code BARN_DOOR}/{@code WORK_SIGN} are unmoved.
	 */
	private static void schoolBuilding(GameTestHelper helper) {
		Scenes.openSky(helper);
		for (int x = 5; x <= 13; x++) {
			for (int z = 5; z <= 10; z++) {
				for (int y = 1; y <= 3; y++) {
					boolean wall = x == 5 || x == 13 || z == 5 || z == 10;
					helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE_BRICKS : Blocks.AIR);
				}
				helper.setBlock(new BlockPos(x, 4, z), Blocks.STONE_BRICKS);
			}
		}
		helper.setBlock(new BlockPos(7, 4, 7), Blocks.GLOWSTONE);
		helper.setBlock(new BlockPos(8, 4, 8), Blocks.GLOWSTONE);
		helper.setBlock(new BlockPos(11, 4, 7), Blocks.GLOWSTONE);
		helper.setBlock(new BlockPos(11, 4, 8), Blocks.GLOWSTONE);
		helper.setBlock(new BlockPos(Scenes.ANCHOR.getX(), Scenes.ANCHOR.getY(), Scenes.ANCHOR.getZ()),
				Blocks.LECTERN);
		int[][] shelves = {{9, 1, 6}, {10, 1, 6}, {11, 1, 6}, {12, 1, 6}, {9, 1, 7}};
		for (int[] p : shelves) {
			helper.setBlock(new BlockPos(p[0], p[1], p[2]), Blocks.BOOKSHELF);
		}
		Scenes.door(helper, Scenes.BARN_DOOR, Direction.SOUTH);
		helper.setBlock(new BlockPos(7, 0, 11), Blocks.COBBLESTONE);
		helper.setBlock(new BlockPos(7, 0, 12), Blocks.COBBLESTONE);
		helper.setBlock(new BlockPos(6, 1, 11), Blocks.LANTERN);
	}

	/**
	 * The reader a dawn hands the field sweep sees the ground a mine actually
	 * works: a block twenty levels below the plate reads as that block, not as
	 * {@link ifybi.rules.world.Block#OUTSIDE} (docs/mechanics/13-mines.md,
	 * "The field").
	 *
	 * <p>The defect this pins down: {@code SnapshotReader.copy} copied only
	 * {@link SnapshotReader#BAND} levels either side of the surface, and
	 * {@link ifybi.mod.reader.WorldFieldReader} answers from that copy for
	 * every column inside its box, so a mine's own field — a band of rock
	 * around a depth line twenty levels down — read OUTSIDE at every block:
	 * not rock, not ore, no survey ("no iron found in the sample here") and
	 * nothing for the sweep to dig. A town holding a mine Plot now copies its
	 * chunks' full column height ({@link ifybi.mod.dawn.DawnLoop}, {@code
	 * floorY}).
	 *
	 * <p>Both halves are shown here, but the OUTSIDE half is shown against a
	 * <em>narrowed</em> view of the same snapshot rather than against a real
	 * shallow copy: the Fabric gametest world puts every structure on the
	 * world floor surrounded by ungenerated columns whose heightmap reads
	 * {@code minY - 1}, so the ordinary band's own bottom is already the world
	 * floor in this world and no copy taken here can be too shallow. The
	 * narrowed snapshot is the same band arithmetic a live town's copy does
	 * (docs/m3/integration-notes.md, "Close").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:mine_survey",
			maxTicks = 400, setupTicks = 20)
	public void theFieldReaderSeesTwentyLevelsDown(GameTestHelper helper) {
		// Deliberately not Scenes.setUp: that resets every Town on the server
		// so a scene starts clean, and GameTests in one environment run side
		// by side — this scene, which founds no town at all and only needs
		// the config, would take the town out from under whichever mine scene
		// happened to be mid-sequence beside it. (Twice in six runs, before
		// this, `aMineIsCertifiedWithItsSurvey` died on a null Town and took
		// the whole game-test server down with it.)
		reload(villageConfig(Map.of()));
		// A plate over the whole search box, and one block of ore twenty
		// levels under it: the mine template's own geometry (a 20-level
		// shaft down to the depth line), lifted clear of the world floor
		// this test world's own structure sits on.
		int plateY = 26;
		int oreY = plateY - 20;
		helper.startSequence()
				.thenExecute(() -> {
					for (int x = 0; x < 25; x++) {
						for (int z = 0; z < 25; z++) {
							helper.setBlock(new BlockPos(x, plateY, z), Blocks.STONE);
						}
					}
					helper.setBlock(new BlockPos(Scenes.HALL.getX(), oreY, Scenes.HALL.getZ()),
							Blocks.IRON_ORE);
				})
				.thenExecute(() -> {
					var level = helper.getLevel();
					BlockPos hall = helper.absolutePos(Scenes.HALL);
					BlockPos ore = helper.absolutePos(
							new BlockPos(Scenes.HALL.getX(), oreY, Scenes.HALL.getZ()));
					BlockPos plate = helper.absolutePos(new BlockPos(Scenes.HALL.getX(), plateY,
							Scenes.HALL.getZ()));

					// Exactly what DawnLoop asks for once a town holds a mine Plot.
					var snap = SnapshotReader.copy(level, hall.getX(), hall.getZ(),
									Scenes.SEARCH_BOX, level.getMinY())
							.decode(level);
					helper.assertValueEqual(level.getMinY(), snap.bounds().minY(),
							Component.literal("the copied band's floor"));

					FieldReader reader =
							new ifybi.mod.reader.WorldFieldReader(level, snap);
					helper.assertTrue(reader.known(ore.getX(), ore.getZ()),
							Component.literal("the field reader calls the column unknown"));
					helper.assertValueEqual("minecraft:iron_ore",
							reader.block(ore.getX(), ore.getY(), ore.getZ()).id(),
							Component.literal("the block twenty levels below the plate, read "
									+ "through the reader the dawn hands the sweep"));
					helper.assertTrue(reader.block(ore.getX(), ore.getY(), ore.getZ()).rock(),
							Component.literal("that block is not read as rock"));

					// The same snapshot, narrowed to the surface band a copy
					// takes when nothing asks for more: the block is OUTSIDE.
					var band = new Narrowed(snap, plate.getY() - SnapshotReader.BAND);
					helper.assertTrue(FieldReader.of(band)
									.block(ore.getX(), ore.getY(), ore.getZ()).isOutside(),
							Component.literal("a surface-band snapshot was expected to read the "
									+ "field as OUTSIDE; the band starts at " + band.bounds().minY()
									+ " and the block is at " + ore.getY()));
				})
				.thenSucceed();
	}

	/** The same snapshot with a shallower floor: the surface band, for the test above. */
	private record Narrowed(ifybi.rules.world.Snapshot inner, int floor)
			implements ifybi.rules.world.Snapshot {

		@Override
		public ifybi.rules.world.Box bounds() {
			var b = inner.bounds();
			return new ifybi.rules.world.Box(b.minX(), Math.max(b.minY(), floor), b.minZ(),
					b.maxX(), b.maxY(), b.maxZ());
		}

		@Override
		public ifybi.rules.world.Block block(int x, int y, int z) {
			return bounds().contains(x, y, z) ? inner.block(x, y, z)
					: ifybi.rules.world.Block.OUTSIDE;
		}

		@Override
		public int blockLight(int x, int y, int z) {
			return bounds().contains(x, y, z) ? inner.blockLight(x, y, z) : 0;
		}

		@Override
		public int surfaceY(int x, int z) {
			return inner.surfaceY(x, z);
		}

		@Override
		public java.util.List<ifybi.rules.world.Sign> signs() {
			return inner.signs();
		}

		@Override
		public long changeHash() {
			return inner.changeHash();
		}
	}

	/** The House Plot that is not {@code exclude} — the family's, not the Teacher's. */
	private static UUID famHousePlotId(TownState town, UUID exclude) {
		for (var plot : town.plotWorlds.values()) {
			if (plot.isHouse() && !plot.plotId().equals(exclude)) {
				return plot.plotId();
			}
		}
		return null;
	}
}
