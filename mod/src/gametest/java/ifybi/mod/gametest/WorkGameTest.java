package ifybi.mod.gametest;

import ifybi.mod.dawn.Market;
import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.world.Leases;
import ifybi.mod.world.Workplaces;
import ifybi.rules.Config;
import ifybi.rules.agent.AgentRules;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Needs;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.market.Listing;
import ifybi.rules.market.MarketRules;
import ifybi.rules.structures.WorkplaceCheck;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * Layer 2 for M1b's world half (docs/07-testing.md): Workplaces, Jobs, Needs,
 * the server-wide market, goods settlement, and the breach shrink.
 *
 * <p>Every test builds its scenery into the {@code ifybi:hamlet} structure with
 * {@link Scenes}, founds the town with a real Charter placement, and drives
 * dawns by moving the world clock, exactly as {@link WorldGameTest} does.
 */
public class WorkGameTest {

	// -------------------------------------------------------- the Workplace

	/**
	 * A Farmer's Workplace: a barn with a composter and a fenced yard of
	 * hydrated crops. It certifies, and its Grade is the <b>lower</b> of the
	 * building's and the work area's (docs/mechanics/03, "Grade and capacity").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:farm",
			maxTicks = 900, setupTicks = 40)
	public void aFarmIsCertifiedWithItsAreaGrade(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};
		AtomicReference<UUID> farm = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.barn(helper, Blocks.COMPOSTER, true);
					farm.set(Scenes.markWork(helper, player, "farmer"));
				})
				.thenExecute(() -> {
					// The scenery first: a crop that popped off for want of light
					// would look exactly like a work area the reader cannot see.
					helper.assertBlockPresent(Blocks.FARMLAND, new BlockPos(14, 0, 7));
					helper.assertBlockPresent(Blocks.WHEAT, new BlockPos(14, 1, 7));
					// The checklist itself, so the two Grades can be told apart:
					// a Certification carries only the lower of them.
					WorkplaceCheck check = check(helper, JobKind.FARMER);
					helper.assertTrue(check.pass(), Component.literal(
							"the farm failed: " + check.faults()));
					helper.assertTrue(check.count() >= 32, Component.literal(
							"the yard counted " + check.count() + " hydrated crops"));
					helper.assertValueEqual(1, check.areaGrade(),
							Component.literal("work area Grade"));
					helper.assertValueEqual(Math.min(check.buildingGrade(), check.areaGrade()),
							check.grade(), Component.literal("Grade"));
					helper.assertTrue(check.anchor() != null,
							Component.literal("no composter was found inside the barn"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					Plot plot = Scenes.town(helper).town.plots().get(farm.get());
					helper.assertTrue(plot != null && plot.certified(),
							Component.literal("the farm was not certified"));
				})
				.thenExecute(() -> {
					Certification cert = Scenes.town(helper).town.plots().get(farm.get())
							.certification();
					helper.assertValueEqual(1, cert.grade(), Component.literal("Grade"));
					helper.assertValueEqual(1, cert.capacity(),
							Component.literal("workers employed"));
				})
				.thenSucceed();
	}

	/**
	 * "A yard that does not touch the building fails with 'Yard does not touch
	 * the building'" (03, "The work area"). The pen here is sealed and planted
	 * and stands one column clear of the barn.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:farm_yard",
			maxTicks = 900, setupTicks = 40)
	public void aYardThatDoesNotTouchTheBarnIsRefused(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};
		AtomicReference<UUID> farm = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.barn(helper, Blocks.COMPOSTER, false);
					Scenes.detachedPen(helper);
					farm.set(Scenes.markWork(helper, player, "farmer"));
					WorkplaceCheck check = check(helper, JobKind.FARMER);
					helper.assertFalse(check.pass(),
							Component.literal("a detached pen was accepted as a yard"));
					helper.assertTrue(
							check.faults().contains("Yard does not touch the building"),
							Component.literal("the faults were " + check.faults()));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.lastDawn() >= 1,
							Component.literal("no dawn ran"));
				})
				.thenExecute(() -> helper.assertFalse(
						Scenes.town(helper).town.plots().get(farm.get()).certified(),
						Component.literal("the farm was certified with a detached yard")))
				.thenSucceed();
	}

	// ------------------------------------------------------------ the Job

	/**
	 * A worker takes the Farmer's Job by attraction and its Puppet wears the
	 * profession and holds the composter's ticket
	 * (docs/mechanics/06, "Jobs" and "Puppets").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:farm_job",
			maxTicks = 3000, setupTicks = 40)
	public void aWorkerTakesTheJobAndItsPuppetIsAFarmer(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};
		AtomicReference<UUID> house = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.barn(helper, Blocks.COMPOSTER, true);
					Scenes.markWork(helper, player, "farmer");
					house.set(Scenes.markHouse(helper, player));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.plots().get(house.get())
							.certified(), Component.literal("the House was not certified"));
				})
				.thenExecute(() -> Leases.setPrice(Scenes.town(helper), house.get(), 2.0))
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.residentCount() > 0,
							Component.literal("no Household arrived after " + day[0] + " dawns"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					TownState town = Scenes.town(helper);
					Resident worker = town.town.workers().isEmpty() ? null
							: town.town.workers().get(0);
					helper.assertTrue(worker != null && worker.job() == JobKind.FARMER,
							Component.literal("the worker took no Farmer's Job"));
				})
				.thenExecute(() -> {
					TownState town = Scenes.town(helper);
					Resident worker = town.town.workers().get(0);
					UUID entityId = town.puppets.get(worker.id());
					Entity entity = entityId == null ? null : helper.getLevel()
							.getEntity(entityId);
					helper.assertTrue(entity instanceof Villager,
							Component.literal("the worker has no Puppet"));
					Villager villager = (Villager) entity;
					String profession = villager.getVillagerData().profession()
							.unwrapKey().orElseThrow().location().getPath();
					helper.assertValueEqual("farmer", profession,
							Component.literal("the Puppet's profession"));
					helper.assertTrue(town.plotWorlds.get(worker.workplace())
							.workstation() != null,
							Component.literal("the Workplace has no anchor for the ticket"));
					helper.assertValueEqual(helper.absolutePos(Scenes.ANCHOR),
							town.plotWorlds.get(worker.workplace()).workstation(),
							Component.literal("the Puppet's workstation"));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------ the Needs

	/**
	 * The Granary feeds the town from its real contents, and an empty one starts
	 * the hunger clock that takes the Household at three days
	 * (docs/mechanics/07, "Provisions").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:granary",
			maxTicks = 4000, setupTicks = 40)
	public void theGranaryFeedsAndTheHungerClockRuns(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};
		AtomicReference<UUID> house = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					// A Quarrier, not a Farmer: "Farmers deliver food to the
					// Granary in every mode" (12), and a Farmer would restock the
					// larder faster than one adult can eat it.
					Scenes.barn(helper, Blocks.STONECUTTER, false);
					Scenes.markWork(helper, player, "quarrier");
					house.set(Scenes.markHouse(helper, player));
					// Bread is 5 hunger points; an adult eats 4 a day.
					var granary = ifybi.mod.world.Containers.at(helper.getLevel(),
							helper.absolutePos(Scenes.GRANARY));
					ifybi.mod.world.Containers.insert(granary,
							new ItemStack(Items.BREAD, 16));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.plots().get(house.get())
							.certified(), Component.literal("the House was not certified"));
				})
				.thenExecute(() -> Leases.setPrice(Scenes.town(helper), house.get(), 2.0))
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.residentCount() > 0,
							Component.literal("no Household arrived after " + day[0] + " dawns"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(bread(helper) < 16, Component.literal(
							"the Granary still holds all 16 loaves; nobody ate"));
				})
				.thenExecute(() -> {
					for (Resident r : Scenes.town(helper).town.residents().values()) {
						helper.assertValueEqual(0, r.hungryDays(),
								Component.literal("a fed Resident's hunger clock"));
					}
					// Empty the Granary: the hunger clock starts.
					var granary = ifybi.mod.world.Containers.at(helper.getLevel(),
							helper.absolutePos(Scenes.GRANARY));
					granary.clearContent();
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertValueEqual(0, Scenes.town(helper).town.residentCount(),
							Component.literal("the starved Household is still here"));
				})
				.thenSucceed();
	}

	/**
	 * A spot check that fails posts a notice with three days of grace, and the
	 * Certification is revoked at the end of it
	 * (docs/mechanics/04, "Spot checks").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:spot",
			maxTicks = 2000, setupTicks = 40)
	public void aSpotCheckRevokesAfterGrace(GameTestHelper helper) {
		// Every certified Structure is checked every dawn, so the test is about
		// grace and not about a 5% die roll.
		ServerPlayer player = Scenes.setUp(helper, Map.of("inspector.spotCheck.chance", 1.0,
				"inspector.spotCheck.chanceWhenChanged", 1.0));
		long[] day = {0};
		AtomicReference<UUID> house = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> house.set(Scenes.markHouse(helper, player)))
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.plots().get(house.get())
							.certified(), Component.literal("the House was not certified"));
				})
				.thenExecute(() -> {
					// Break the bed: the next spot check finds "No bed".
					helper.setBlock(Scenes.BED, Blocks.AIR);
					helper.setBlock(Scenes.BED.north(), Blocks.AIR);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					Plot plot = Scenes.town(helper).town.plots().get(house.get());
					helper.assertTrue(plot.notice() != null,
							Component.literal("no notice was posted for the failed check"));
					helper.assertTrue(plot.certified(),
							Component.literal("the House was revoked without grace"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					Plot plot = Scenes.town(helper).town.plots().get(house.get());
					helper.assertFalse(plot.certified(), Component.literal(
							"the Certification survived the end of grace"));
				})
				.thenSucceed();
	}

	// ---------------------------------------------------------- the market

	/**
	 * Two towns, one pool: "every arriving Household picks from the pool of all
	 * open Leases on the server that it can afford" (05, "How Households
	 * choose"). The neighbour offers a Grade 3 house against this town's Grade 1
	 * at the top of its range, which this town's own Farmer could not afford, and
	 * the Household goes there.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:market",
			maxTicks = 4000, setupTicks = 40)
	public void aHouseholdChoosesTheBetterValueTown(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};
		AtomicReference<UUID> house = new AtomicReference<>();
		AtomicReference<UUID> neighbour = new AtomicReference<>();
		AtomicReference<Listing> offer = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.barn(helper, Blocks.COMPOSTER, true);
					Scenes.markWork(helper, player, "farmer");
					house.set(Scenes.markHouse(helper, player));
					neighbour.set(neighbour(helper));
					// The neighbour's Lease as it stands before anyone takes it.
					// Taken now, because it is the better value and the Household
					// this test is about may have moved into it by the time this
					// town's own Lease is listed a week later.
					offer.set(Market.listings(ModConfig.get(),
							Towns.get(neighbour.get()).town).get(0));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.plots().get(house.get())
							.certified(), Component.literal("the House was not certified"));
				})
				.thenExecute(() -> {
					// The top of the Grade 1 Hamlet range: 4 marks a day, which a
					// Grade 1 Farmer on 6 marks cannot afford at the 50% share.
					String refusal = Leases.setPrice(Scenes.town(helper), house.get(), 4.0);
					helper.assertTrue(refusal == null,
							Component.literal("the price was refused: " + refusal));
				})
				.thenWaitUntil(() -> {
					// A Lease is not listed until the Agent has called, about a
					// week after certification (05, "Opening a Lease"). The value
					// comparison happens here, in the same tick the listing is
					// read: a dawn runs between every step of a sequence, and a
					// Lease taken in that dawn is no longer listed.
					Scenes.dawn(helper, day);
					Config cfg = ModConfig.get();
					List<Listing> here = Market.listings(cfg, Scenes.town(helper).town);
					helper.assertFalse(here.isEmpty(),
							Component.literal("this town listed no open Lease"));
					helper.assertTrue(MarketRules.value(cfg, offer.get())
									> MarketRules.value(cfg, here.get(0)),
							Component.literal("the neighbour's Lease is not better value"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Towns.get(neighbour.get()).town.residentCount() > 0,
							Component.literal("nobody moved to the neighbour after "
									+ day[0] + " dawns"));
				})
				.thenExecute(() -> helper.assertValueEqual(0,
						Scenes.town(helper).town.residentCount(),
						Component.literal("residents in the dearer town")))
				.thenSucceed();
	}

	/**
	 * A second Town on the server, held in memory only: a Village with a Grade 3
	 * Quarrier and a Grade 3 house priced at the bottom of its range. It never
	 * runs a dawn of its own, which is exactly what a neighbour whose members are
	 * all offline looks like to this town's market (12, "Exploits").
	 *
	 * <p>Saying "no member is online" is what a real server does; a GameTest
	 * turns that rule off for the duration ({@link Scenes#setUp}), so the
	 * neighbour is put in a dimension this server has not loaded and
	 * {@code DawnLoop} skips it. Without that it runs a dawn of its own between
	 * every step of this test, and the Household that has just moved in is
	 * overwritten by a dawn that started before it arrived — the arrival is
	 * logged, the Town is written back without it, and the test waits for a
	 * resident that keeps disappearing.
	 */
	private static UUID neighbour(GameTestHelper helper) {
		Config cfg = ModConfig.get();
		UUID id = UUID.randomUUID();
		Town town = Town.founded(id, "Elsewhere", 1, Claim.sealed(400, 1),
				Link.connected(0, 1.0, 1), RoadQuality.NONE, Needs.of(100, 1000, 100), 100)
				.withTier(Tier.VILLAGE);
		UUID workId = UUID.randomUUID();
		town = town.withPlot(Plot.workplace(workId, JobKind.QUARRIER,
				Certification.workplace(3, 4, 1)));
		UUID houseId = UUID.randomUUID();
		var appraisal = AgentRules.appraise(cfg, AgentRules.bookOnCertification(cfg, 1), 50, 1,
				"");
		Plot house = Plot.house(houseId,
				Certification.house(3, 4, RentRules.baseRange(cfg, Tier.VILLAGE, 3), 1),
				appraisal);
		town = town.withPlot(house.withLease(Lease.priced(
				RentRules.baseRange(cfg, Tier.VILLAGE, 3).min(), 1)));

		TownState state = new TownState(id);
		state.town = town;
		state.founder = UUID.randomUUID();
		state.dimension = "ifybi:elsewhere";
		// Far enough away that its Claim can never overlap this one; it is an
		// abstract Claim in any case, so it contains no column at all.
		state.hall = helper.absolutePos(Scenes.HALL).offset(2000, 0, 2000);
		// No Granary: a town that never runs a dawn never eats, so the Household
		// that moves in stays put and the assertion has someone to find.
		Towns.add(state);
		return id;
	}

	/**
	 * Goods settlement: in {@code goods} mode a Quarrier's rent arrives in the
	 * Treasury as cobblestone at mark-table prices
	 * (docs/mechanics/12, "Settlement modes"; 06, "The mark table").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:goods",
			maxTicks = 4000, setupTicks = 40)
	public void goodsSettlementDeliversCobblestoneForAQuarrier(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper, Map.of("currency.mode", "goods"));
		long[] day = {0};
		AtomicReference<UUID> house = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					// A quarry office: the stone plate around it is the work area.
					Scenes.barn(helper, Blocks.STONECUTTER, false);
					Scenes.markWork(helper, player, "quarrier");
					house.set(Scenes.markHouse(helper, player));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.plots().get(house.get())
							.certified(), Component.literal("the House was not certified"));
				})
				.thenExecute(() -> Leases.setPrice(Scenes.town(helper), house.get(), 2.0))
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.residentCount() > 0,
							Component.literal("no Household arrived after " + day[0] + " dawns"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertContainerContains(Scenes.TREASURY, Items.COBBLESTONE);
				})
				.thenExecute(() -> helper.assertValueEqual(0L,
						Scenes.town(helper).town.ledger().treasuryUnits(),
						Component.literal("currency items in a goods-mode Treasury")))
				.thenSucceed();
	}

	// ----------------------------------------------------------- the Claim

	/**
	 * "After three days still open, the Claim shrinks to the sealed area that
	 * still contains the Town Hall ... Plots outside it lose their Certification"
	 * (docs/mechanics/02, "Breach").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:breach",
			maxTicks = 2500, setupTicks = 40)
	public void aBreachShrinksTheClaimAfterThreeDawns(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};
		AtomicReference<UUID> house = new AtomicReference<>();
		int[] sealed = {0};

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> house.set(Scenes.markHouse(helper, player)))
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.plots().get(house.get())
							.certified(), Component.literal("the House was not certified"));
				})
				.thenExecute(() -> {
					sealed[0] = Scenes.town(helper).town.claim().area();
					helper.setBlock(Scenes.FENCE_GAP, Blocks.AIR);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.claim().breached(),
							Component.literal("the open Border was not noticed"));
				})
				.thenExecute(() -> helper.assertValueEqual(sealed[0],
						Scenes.town(helper).town.claim().area(),
						Component.literal("the Claim shrank before its three days of grace")))
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.claim().area() < sealed[0],
							Component.literal("the Claim never shrank; it is still "
									+ Scenes.town(helper).town.claim().area() + " columns"));
				})
				.thenExecute(() -> helper.assertFalse(
						Scenes.town(helper).town.plots().get(house.get()).certified(),
						Component.literal("a Plot outside the shrunken Claim kept its "
								+ "Certification")))
				.thenSucceed();
	}

	// ------------------------------------------------------------- helpers

	private static WorkplaceCheck check(GameTestHelper helper, JobKind job) {
		BlockPos hall = helper.absolutePos(Scenes.HALL);
		var snap = SnapshotReader.copy(helper.getLevel(), hall.getX(), hall.getZ(),
				Scenes.SEARCH_BOX).decode();
		BlockPos door = helper.absolutePos(Scenes.BARN_DOOR);
		return Workplaces.check(ModConfig.get(), snap, SnapshotReader.pos(door), job);
	}

	private static int bread(GameTestHelper helper) {
		var granary = ifybi.mod.world.Containers.at(helper.getLevel(),
				helper.absolutePos(Scenes.GRANARY));
		int n = 0;
		for (int slot = 0; slot < granary.getContainerSize(); slot++) {
			ItemStack stack = granary.getItem(slot);
			if (stack.is(Items.BREAD)) {
				n += stack.getCount();
			}
		}
		return n;
	}
}
