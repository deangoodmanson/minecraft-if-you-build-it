package ifybi.mod.gametest;

import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.world.PlotSigns;
import ifybi.mod.world.Workplaces;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Tier;
import ifybi.rules.structures.WorkplaceCheck;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;

/**
 * Layer 2 for the six Jobs {@link WorkGameTest#aFarmIsCertifiedWithItsAreaGrade}
 * left at Layer 1 (docs/m2/world-notes.md, "What is unfinished"): the same
 * barn shell {@link Scenes#barn} builds, with each Job's own anchor, and its
 * own work area — a pen for Butcher and Shepherd, a small forest or a pool for
 * Lumberjack and Fisher, furnishings inside the building for Smith and
 * Scholar. Every scene calls {@link Scenes#openSky}, directly or through
 * {@link Scenes#barn}: a yard, a pen, a forest, and a pool are all outdoors
 * (docs/m2/world-notes.md, decision 7).
 */
public class JobsGameTest {

	private static final org.slf4j.Logger LOG =
			org.slf4j.LoggerFactory.getLogger("ifybi/jobs-gametest");

	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:butcher",
			maxTicks = 900, setupTicks = 40)
	public void aButcherIsCertified(GameTestHelper helper) {
		certifyWithPen(helper, Blocks.SMOKER, "butcher", EntityType.COW, 6);
	}

	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:shepherd",
			maxTicks = 900, setupTicks = 40)
	public void aShepherdIsCertified(GameTestHelper helper) {
		certifyWithPen(helper, Blocks.LOOM, "shepherd", EntityType.SHEEP, 6);
	}

	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:lumberjack",
			maxTicks = 900, setupTicks = 40)
	public void aLumberjackIsCertified(GameTestHelper helper) {
		// The shipped structures.workplace.radius.lumberjack (24) reaches past
		// the hamlet's own 25-column plate; a GameTest shrinks it the same way
		// aHamletIsPromotedToVillage shrinks tiers.village.searchBox, and
		// Scenes.forest packs its 24 logs to fit inside the smaller circle.
		Map<String, Object> config = Map.of("structures.workplace.radius.lumberjack", 12);
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		AtomicReference<UUID> plot = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.barn(helper, Blocks.FLETCHING_TABLE, false);
					Scenes.forest(helper, 24);
					plot.set(Scenes.markWork(helper, player, "lumberjack"));
				})
				.thenWaitUntil(() -> {
					ifybi.mod.state.ModConfig.set(ifybi.rules.Config.defaults().with(config));
					Scenes.dawn(helper, day);
					Plot p = Scenes.town(helper).town.plots().get(plot.get());
					helper.assertTrue(p != null && p.certified(),
							Component.literal("the Lumberjack was not certified"));
				})
				.thenExecute(() -> assertCertified(helper, plot.get()))
				.thenSucceed();
	}

	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:fisher",
			maxTicks = 900, setupTicks = 40)
	public void aFisherIsCertified(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};
		AtomicReference<UUID> plot = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.barn(helper, Blocks.BARREL, false);
					Scenes.pool(helper);
					plot.set(Scenes.markWork(helper, player, "fisher"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					reask(helper, player);
					Plot p = Scenes.town(helper).town.plots().get(plot.get());
					WorkplaceCheck c = check(helper, JobKind.FISHER);
					helper.assertTrue(p != null && p.certified(),
							Component.literal("the Fisher was not certified after " + day[0]
									+ " dawn(s): " + c.faults() + " counted=" + c.count()
									+ " areaColumns=" + c.areaColumns()));
				})
				.thenExecute(() -> assertCertified(helper, plot.get()))
				.thenSucceed();
	}

	/**
	 * The Smith is gated on a certified iron Ore Mine (docs/mechanics/06,
	 * "Jobs"), and Ore Mines are M3 (docs/05-roadmap.md), so a town can never
	 * have one yet: every {@code [Work] smith} sign is refused, in as many
	 * words, the moment it is written — before the geometry checklist ever
	 * runs (ifybi.mod.world.PlotSigns#workplace). The Tier is set to Town
	 * directly, the way {@code aHamletIsPromotedToVillage} sets Village-only
	 * fields without a real promotion, so the refusal on show is the gate's
	 * own, not "Hamlet has not unlocked the Smith".
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:smith",
			maxTicks = 900, setupTicks = 40)
	public void aSmithIsRefusedWithoutAnIronMine(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.barn(helper, Blocks.BLAST_FURNACE, false);
					set(helper, 9, 1, 7, Blocks.ANVIL);
					set(helper, 6, 1, 7, Blocks.GRINDSTONE);
					set(helper, 8, 1, 6, Blocks.SMITHING_TABLE);

					TownState town = Scenes.town(helper);
					town.town = town.town.withTier(Tier.TOWN);

					// Not Scenes.sign(): it hands straight to PlotSigns.onSignEdited,
					// which — being gated — refuses and clears the sign right there,
					// leaving nothing for a second, direct PlotSigns.adopt() call to
					// read but a blank sign ("Not a Plot sign: "). Writing the text
					// without going through the mixin's own path is what every
					// stamped town's own adoption does (ifybi.mod.integration.Stamping).
					BlockPos at = helper.absolutePos(Scenes.WORK_SIGN);
					helper.setBlock(Scenes.WORK_SIGN, net.minecraft.world.level.block.Blocks
							.OAK_WALL_SIGN.defaultBlockState()
							.setValue(net.minecraft.world.level.block.WallSignBlock.FACING,
									Direction.SOUTH));
					if (helper.getLevel().getBlockEntity(at)
							instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
						sign.updateText(text -> text.setMessage(0, Component.literal("[Work]"))
								.setMessage(1, Component.literal("Smith")), true);
					}
					String refusal = PlotSigns.adopt(helper.getLevel(), at, town, player.getUUID());
					helper.assertTrue(refusal != null && refusal.contains("iron Ore Mine"),
							Component.literal("the Smith sign was not refused for the iron Ore "
									+ "Mine gate: " + refusal));
					helper.assertTrue(town.town.plots().values().stream()
							.noneMatch(Plot::employs),
							Component.literal("a Smith Workplace was marked despite the refusal"));
				})
				.thenSucceed();
	}

	/**
	 * The Scholar is a City Job (docs/mechanics/09, the ladder); the Tier is
	 * set directly, as {@link #aSmithIsRefusedWithoutAnIronMine} does for
	 * Town, so the sign is accepted without a real four-Tier promotion chain.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:scholar",
			maxTicks = 900, setupTicks = 40)
	public void aScholarIsCertified(GameTestHelper helper) {
		// This test's own Tier (City, set directly below) reads City's own
		// searchBox once the Tier changes, not Hamlet's — Scenes.setUp only
		// scopes Hamlet's. Left at City's shipped default (304, about 361
		// chunks), every dawn below would try to fill the whole periphery
		// nobody has generated from disk (docs/m2/integration-notes.md,
		// "Phase three"), which this one small structure never needs.
		ServerPlayer player = Scenes.setUp(helper, Map.of("tiers.city.searchBox", Scenes.SEARCH_BOX));
		long[] day = {0};
		AtomicReference<UUID> plot = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					TownState town = Scenes.town(helper);
					town.town = town.town.withTier(Tier.CITY);
					Scenes.barn(helper, Blocks.BREWING_STAND, false);
					// Overwrite the barn's own chest, crafting table and lantern
					// (already-occupied floor columns) rather than furnishing new
					// ones: the interior is exactly structures.house.minFloorBlocks
					// (12) once the barn's own 4 furnishings (anchor, chest, table,
					// lantern) are on the floor, so a 5th new column tips it under
					// 12 and "Too small: 12 floor blocks required" fires before the
					// work area is ever reached. Two bookshelves and a lectern, on
					// top of the brewing stand anchor, are 3 distinct categories in
					// spec.furnishings() (structures.house.gradeFurnishings is 3).
					set(helper, 9, 1, 6, Blocks.BOOKSHELF);
					set(helper, 9, 1, 9, Blocks.LECTERN);
					set(helper, 6, 1, 9, Blocks.BOOKSHELF);
					plot.set(Scenes.markWork(helper, player, "scholar"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					Plot p = Scenes.town(helper).town.plots().get(plot.get());
					helper.assertTrue(p != null && p.certified(),
							Component.literal("the Scholar was not certified: "
									+ check(helper, JobKind.SCHOLAR).faults()));
				})
				.thenExecute(() -> assertCertified(helper, plot.get()))
				.thenSucceed();
	}

	// ------------------------------------------------------------- helpers

	/** Butcher and Shepherd: a barn, a fenced pen of animals, certified. */
	private void certifyWithPen(GameTestHelper helper, net.minecraft.world.level.block.Block anchor,
			String job, EntityType<?> animal, int count) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};
		AtomicReference<UUID> plot = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.barn(helper, anchor, false);
					Scenes.door(helper, Scenes.YARD_DOOR, Direction.EAST);
					Scenes.pen(helper, animal, count);
					plot.set(Scenes.markWork(helper, player, job));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					reask(helper, player);
					Plot p = Scenes.town(helper).town.plots().get(plot.get());
					WorkplaceCheck c = check(helper, JobKind.of(job));
					helper.assertTrue(p != null && p.certified(),
							Component.literal("the " + job + " was not certified after "
									+ day[0] + " dawn(s): " + c.faults() + " counted="
									+ c.count() + " areaColumns=" + c.areaColumns()
									+ " countedPos=" + c.counted()));
				})
				.thenExecute(() -> assertCertified(helper, plot.get()))
				.thenSucceed();
	}

	/** Grade at least 1, and the building and area Grades both on the Certification. */
	private static void assertCertified(GameTestHelper helper, UUID plotId) {
		Plot plot = Scenes.town(helper).town.plots().get(plotId);
		Certification cert = plot.certification();
		helper.assertTrue(cert.grade() >= 1,
				Component.literal("Grade " + cert.grade() + ", expected at least 1"));
		helper.assertTrue(cert.graded(), Component.literal("no building/area Grade recorded"));
		helper.assertTrue(cert.buildingGrade() >= 1,
				Component.literal("building Grade " + cert.buildingGrade()));
		helper.assertTrue(cert.areaGrade() >= 1,
				Component.literal("area Grade " + cert.areaGrade()));
	}

	private static void set(GameTestHelper helper, int x, int y, int z,
			net.minecraft.world.level.block.Block block) {
		helper.setBlock(new BlockPos(x, y, z), block);
	}

	/**
	 * Ask again: a first inspection that fails is not retried on its own — the
	 * Inspector only re-checks a Plot that is {@code asked} or already
	 * certified ({@code TownDawn#inspect}, "one request per Plot per day") —
	 * so a scene whose geometry is only right a tick or two after the sign is
	 * first read (a lantern's light has not propagated yet) needs the player
	 * to ask again, the way a real one would come back and re-read the sign.
	 */
	private static void reask(GameTestHelper helper, ServerPlayer player) {
		PlotSigns.requestInspection(helper.getLevel(), helper.absolutePos(Scenes.WORK_SIGN),
				player);
	}

	private static WorkplaceCheck check(GameTestHelper helper, JobKind job) {
		BlockPos hall = helper.absolutePos(Scenes.HALL);
		var snap = SnapshotReader.copy(helper.getLevel(), hall.getX(), hall.getZ(),
				Scenes.SEARCH_BOX).decode();
		BlockPos door = helper.absolutePos(Scenes.BARN_DOOR);
		// Diagnostic for the yard-animal-count defect this test class once hit
		// (docs/m2/world-notes.md, decision 7 and the timing/coordinate notes
		// around Scenes#pen): if a yard is found (areaColumns > 0) but no
		// animals are ever counted, this line is what explains why — an empty
		// raw entity list means the snapshot's copy box or its timing missed
		// the spawn, not that WorkplaceRules miscounted a non-empty one.
		LOG.info("{}: snapshot has {} entities, raw={}", job.key(), snap.entities().size(),
				snap.entities());
		return Workplaces.check(ModConfig.get(), snap, SnapshotReader.pos(door), job);
	}
}
