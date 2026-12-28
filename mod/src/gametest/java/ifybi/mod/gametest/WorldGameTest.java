package ifybi.mod.gametest;

import ifybi.mod.dawn.DawnLoop;
import ifybi.mod.puppet.Puppets;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.world.Founding;
import ifybi.mod.world.Leases;
import ifybi.mod.world.PlotSigns;
import ifybi.mod.world.WorldModule;
import ifybi.rules.Config;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Tier;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;

/**
 * Layer 2 for the world half of M1a (docs/07-testing.md).
 *
 * <p>One structure, {@code ifybi:hamlet}, carries all five tests: a 25-block
 * stone plate, a 17-block fence square with a gate, a small stone-brick house
 * with a door, a bed, a lit roof and a wall sign beside the door, and a barrel
 * for the Treasury. The Hamlet search box is set to 21 columns for the duration
 * of a test so the whole survey sits on the plate; on a real server it is the
 * 80 of {@code config/ifybi.toml}.
 *
 * <p>Dawns are driven by setting the world time, as a real dawn is: the test
 * moves the clock forward a day and the mod's own tick handler notices.
 */
public class WorldGameTest {

	// Structure-relative; they must match hamlet.snbt.
	private static final BlockPos HALL = new BlockPos(12, 1, 12);
	private static final BlockPos HOUSE_SIGN = new BlockPos(9, 2, 12);
	private static final BlockPos BED = new BlockPos(8, 1, 15);
	private static final BlockPos BARREL = new BlockPos(16, 1, 16);
	private static final BlockPos TREASURY_SIGN = new BlockPos(16, 2, 16);
	private static final BlockPos FENCE_GAP = new BlockPos(8, 1, 4);
	/**
	 * The template's gate (x = 12, z = 4) is a passage for everyone now; the
	 * town's flag stands on its east fence post so every test founded here
	 * still seals (see {@link Scenes#GATE_FLAG}).
	 */
	private static final BlockPos GATE_FLAG = new BlockPos(13, 2, 4);
	/** The emblem key {@link #GATE_FLAG}'s banner carries; matches every test's Charter. */
	private static final String PLAIN_EMBLEM = "minecraft:white_banner";

	/**
	 * The fence encloses 15 by 15 columns, and the Claim is "the sealed region
	 * holding the Town Hall plus the Border it is sealed by", so all 64 fence
	 * columns — including the four corner posts — count.
	 */
	private static final int SEALED_COLUMNS = 225 + 64;
	private static final int SEARCH_BOX = 21;

	// ------------------------------------------------------------ founding

	/**
	 * A sealed Border and a Charter make a Hamlet, and the Claim is the fence's
	 * interior — 225 columns, not the whole search box
	 * (docs/mechanics/02-towns-and-plots.md, "Claim").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:hamlet_border",
			maxTicks = 400, setupTicks = 40)
	public void aSealedBorderMakesAHamlet(GameTestHelper helper) {
		ServerPlayer player = setUp(helper);
		BlockPos hall = helper.absolutePos(HALL);

		helper.startSequence()
				.thenExecute(() -> WorldModule.place(helper.getLevel(), player,
						InteractionHand.MAIN_HAND, hall))
				.thenWaitUntil(() -> {
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					helper.assertTrue(town != null,
							Component.literal("no Town was founded inside the fence"));
					helper.assertValueEqual(SEALED_COLUMNS, town.town.claim().area(),
							Component.literal("claim area"));
					helper.assertTrue(town.town.claim().sealed(),
							Component.literal("the Claim is not sealed"));
					helper.assertTrue(town.isFounder(player.getUUID()),
							Component.literal("the player who placed the Charter is not Founder"));
					helper.assertTrue(town.claims(hall),
							Component.literal("the Claim does not contain its own Town Hall"));
					helper.assertBlockPresent(Blocks.LECTERN, HALL);
				})
				.thenSucceed();
	}

	/**
	 * One block out of the fence and the survey refuses the Charter, naming the
	 * gap in the Inspector's words: "Open at x, z".
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:hamlet_gap",
			maxTicks = 400, setupTicks = 40)
	public void aGapInTheBorderIsRefused(GameTestHelper helper) {
		ServerPlayer player = setUp(helper);
		helper.setBlock(FENCE_GAP, Blocks.AIR);
		BlockPos hall = helper.absolutePos(HALL);
		BlockPos gap = helper.absolutePos(FENCE_GAP);

		AtomicReference<BorderCheck> survey = new AtomicReference<>();
		AtomicReference<String> refusal = new AtomicReference<>();

		helper.startSequence()
				// The plain-banner emblem, matching the Charter in hand and the
				// flag already standing at GATE_FLAG: without it the gate reads
				// open too, and the reported leak is no longer the deliberate gap.
				.thenExecute(() -> Founding.survey(helper.getLevel(), hall, Tier.HAMLET,
						PLAIN_EMBLEM, s -> {
							survey.set(s);
							refusal.set(
									Founding.refusal(helper.getLevel(), player.getUUID(), hall, s));
						}))
				.thenWaitUntil(() -> helper.assertTrue(survey.get() != null,
						Component.literal("the survey never came back")))
				.thenExecute(() -> {
					BorderCheck s = survey.get();
					helper.assertFalse(s.sealed(),
							Component.literal("a Border with a hole in it read as sealed"));
					helper.assertTrue(refusal.get() != null
									&& refusal.get().startsWith("Open at"),
							Component.literal("refusal was: " + refusal.get()));
					int away = Math.abs(s.leak().x() - gap.getX())
							+ Math.abs(s.leak().z() - gap.getZ());
					helper.assertTrue(away <= 2, Component.literal("the leak was reported at "
							+ s.leak() + ", but the gap is at " + gap.getX() + ", " + gap.getZ()));
					helper.assertTrue(Towns.hallAt(helper.getLevel(), hall) == null,
							Component.literal("a Town was founded inside an open Border"));
				})
				.thenSucceed();
	}

	/**
	 * A flag closes a gap only when it carries the town's own emblem (02,
	 * "Flags"): a plain white banner planted beside a 3-wide gap in the fence
	 * seals it, exactly as the fence itself would; a red banner in the same
	 * spot leaves the gap open, because it is not this town's flag.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:hamlet_border",
			maxTicks = 400, setupTicks = 40)
	public void aFlagClosesAGapOnlyInTheTownsOwnColour(GameTestHelper helper) {
		setUp(helper);
		BlockPos hall = helper.absolutePos(HALL);
		// A 3-wide gap in the north fence (x = 7..9, z = 4), well clear of the
		// template's own gate at x = 12; x = 10 and 11 stay fenced, so the flag's
		// own east ray has a real obstacle to reach within 9 columns.
		for (int x = 7; x <= 9; x++) {
			helper.setBlock(new BlockPos(x, 1, 4), Blocks.AIR);
		}
		helper.setBlock(new BlockPos(6, 1, 4), Blocks.WHITE_BANNER);

		AtomicReference<BorderCheck> sealed = new AtomicReference<>();
		AtomicReference<BorderCheck> open = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> Founding.survey(helper.getLevel(), hall, Tier.HAMLET,
						PLAIN_EMBLEM, sealed::set))
				.thenWaitUntil(() -> helper.assertTrue(sealed.get() != null,
						Component.literal("the first survey never came back")))
				.thenExecute(() -> helper.assertTrue(sealed.get().sealed(),
						Component.literal("a matching flag beside a 3-wide gap did not seal it: "
								+ sealed.get().surveyText())))
				// The same gap, a banner of another colour: no longer this town's flag.
				.thenExecute(() -> helper.setBlock(new BlockPos(6, 1, 4), Blocks.RED_BANNER))
				.thenExecute(() -> Founding.survey(helper.getLevel(), hall, Tier.HAMLET,
						PLAIN_EMBLEM, open::set))
				.thenWaitUntil(() -> helper.assertTrue(open.get() != null,
						Component.literal("the second survey never came back")))
				.thenExecute(() -> {
					// A 3-wide opening is wider than the leak-naming heuristic's own
					// narrow-gap pinch point, so the survey may report it as "Open
					// at" the gap or, finding nothing narrower on the route at all,
					// as "Open from" a compass side (BorderCheck#noBorder) — either
					// way it is refused, which is all this test is about.
					helper.assertFalse(open.get().sealed(),
							Component.literal("a red banner closed a white town's gap"));
					helper.assertTrue(!open.get().surveyText().isEmpty(),
							Component.literal("a red banner's gap passed the survey with no refusal"));
				})
				.thenSucceed();
	}

	// --------------------------------------------------------- inspection

	/**
	 * A [House] sign marks a Plot, a requested inspection runs at the next dawn,
	 * and the house passes at Grade 1 with nothing on the fault list
	 * (docs/mechanics/03-structures.md, docs/mechanics/04-inspector.md).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:hamlet_house",
			maxTicks = 800, setupTicks = 40)
	public void aHouseIsCertifiedAtTheNextDawn(GameTestHelper helper) {
		ServerPlayer player = setUp(helper);
		BlockPos hall = helper.absolutePos(HALL);
		long[] day = {0};
		AtomicReference<UUID> plotId = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> WorldModule.place(helper.getLevel(), player,
						InteractionHand.MAIN_HAND, hall))
				.thenWaitUntil(() -> helper.assertTrue(
						Towns.hallAt(helper.getLevel(), hall) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					markSign(helper, player, HOUSE_SIGN, "[House]");
					helper.assertValueEqual(1, town.plotWorlds.size(),
							Component.literal("House Plots marked"));
					PlotWorld plot = town.plotWorlds.values().iterator().next();
					plotId.set(plot.plotId());
					helper.assertTrue(PlotSigns.requestInspection(helper.getLevel(),
									helper.absolutePos(HOUSE_SIGN), player),
							Component.literal("the inspection request was not taken"));
				})
				.thenWaitUntil(() -> {
					dawn(helper, day);
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					Plot plot = town.town.plots().get(plotId.get());
					helper.assertTrue(plot != null && plot.certified(),
							Component.literal("the House was not certified"));
				})
				.thenExecute(() -> {
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					Certification cert = town.town.plots().get(plotId.get()).certification();
					helper.assertTrue(cert.faults().isEmpty(),
							Component.literal("faults on a pass: " + cert.faults()));
					helper.assertValueEqual(1, cert.grade(), Component.literal("Grade"));
					helper.assertValueEqual(1, cert.capacity(), Component.literal("capacity"));
					helper.assertTrue(cert.rentRange() != null,
							Component.literal("no rent range on a certified House"));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------ the loop

	/**
	 * The whole M1a loop, at the pace the mechanics give it: certify, wait out
	 * the Agent, price the Lease, a Household arrives, and rent reaches the
	 * Treasury as a whole currency item (docs/mechanics/12-economy.md).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:hamlet_rent",
			maxTicks = 3000, setupTicks = 40)
	public void rentReachesTheTreasuryAsADiamond(GameTestHelper helper) {
		ServerPlayer player = setUp(helper);
		BlockPos hall = helper.absolutePos(HALL);
		long[] day = {0};
		AtomicReference<UUID> plotId = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> found(helper, player, hall))
				.thenWaitUntil(() -> helper.assertTrue(
						Towns.hallAt(helper.getLevel(), hall) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> plotId.set(markHouseAndTreasury(helper, player, hall)))
				.thenWaitUntil(() -> {
					dawn(helper, day);
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					helper.assertTrue(town.town.plots().get(plotId.get()).certified(),
							Component.literal("the House was not certified"));
				})
				.thenExecute(() -> {
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					// Inside the Grade 1 Hamlet range of 2 to 4 marks a day.
					String refusal = Leases.setPrice(town, plotId.get(), 3.0);
					helper.assertTrue(refusal == null,
							Component.literal("the price was refused: " + refusal));
				})
				.thenWaitUntil(() -> {
					dawn(helper, day);
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					helper.assertTrue(town.town.ledger().treasuryUnits() >= 1,
							Component.literal("no currency reached the Treasury after "
									+ day[0] + " dawns; ledger holds "
									+ town.town.ledger().marks() + " marks, "
									+ town.town.residentCount() + " resident(s)"));
				})
				.thenExecute(() -> helper.assertContainerContains(BARREL,
						net.minecraft.world.item.Items.DIAMOND))
				.thenSucceed();
	}

	/**
	 * A Household that moves in gets its Puppet, bound to a bed of the House it
	 * leases (docs/mechanics/06-residents-and-jobs.md, "Puppets").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:hamlet_puppet",
			maxTicks = 3000, setupTicks = 40)
	public void aPuppetArrivesInTheHousesBed(GameTestHelper helper) {
		ServerPlayer player = setUp(helper);
		BlockPos hall = helper.absolutePos(HALL);
		long[] day = {0};
		AtomicReference<UUID> plotId = new AtomicReference<>();

		helper.startSequence()
				.thenExecute(() -> found(helper, player, hall))
				.thenWaitUntil(() -> helper.assertTrue(
						Towns.hallAt(helper.getLevel(), hall) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> plotId.set(markHouseAndTreasury(helper, player, hall)))
				.thenWaitUntil(() -> {
					dawn(helper, day);
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					helper.assertTrue(town.town.plots().get(plotId.get()).certified(),
							Component.literal("the House was not certified"));
				})
				.thenExecute(() -> Leases.setPrice(Towns.hallAt(helper.getLevel(), hall),
						plotId.get(), 3.0))
				.thenWaitUntil(() -> {
					dawn(helper, day);
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					helper.assertTrue(!town.puppets.isEmpty(),
							Component.literal("no Household had arrived after " + day[0]
									+ " dawns"));
				})
				.thenExecute(() -> {
					TownState town = Towns.hallAt(helper.getLevel(), hall);
					helper.assertValueEqual(1, town.town.residentCount(),
							Component.literal("residents"));
					UUID entityId = town.puppets.values().iterator().next();
					var entity = helper.getLevel().getEntity(entityId);
					helper.assertTrue(entity != null,
							Component.literal("the Resident has no Puppet in the world"));
					helper.assertTrue(Puppets.isPuppet(entity),
							Component.literal("the villager is not tagged as a Puppet"));
					helper.assertTrue(entity.blockPosition().distSqr(helper.absolutePos(BED)) <= 36,
							Component.literal("the Puppet spawned away from its bed: "
									+ entity.blockPosition()));
					helper.assertEntityPresent(EntityType.VILLAGER);
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------- helpers

	/**
	 * A fresh, empty server for each test, a Hamlet search box that fits on the
	 * structure's plate, and a Founder with a Charter in hand.
	 */
	private static ServerPlayer setUp(GameTestHelper helper) {
		Towns.reset(helper.getLevel().getServer());
		// GameTests have no real players, so rule 12 — no member online, no
		// dawn — is turned off for the duration rather than faked.
		DawnLoop.requireMemberOnline(false);
		// A test drives dawns, not hours; the hourly Safety measure of
		// docs/mechanics/07 would otherwise queue work between them.
		ifybi.mod.dawn.SafetyClock.enabled(false);
		// The fixed box: the plate stands proud of the flat test world, so a
		// grown box has no outside that can climb onto it (Scenes.setUp).
		ModConfig.set(Config.defaults().with(Map.of(
				"tiers.hamlet.searchBox", SEARCH_BOX,
				"claims.searchBoxGrowth", 1)));
		// Deprecated for removal in 1.21.8 with no supported replacement: the
		// only other mock is makeMockPlayer(GameType), which returns a plain
		// Player and not a ServerPlayer, and every path under test —
		// sendSystemMessage, the item in hand, the Founder's uuid — needs a
		// ServerPlayer. Left as a warning on purpose, so it is noticed the day
		// Mojang ships the replacement.
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setItemInHand(InteractionHand.MAIN_HAND, WorldModule.charter("Wickford"));
		// The Charter's own emblem is a plain white banner (WorldModule#charter);
		// the gate needs a matching flag beside it or it leaves every test's
		// Border open (02, "Flags").
		helper.setBlock(GATE_FLAG, Blocks.WHITE_BANNER);
		return player;
	}

	private static void found(GameTestHelper helper, ServerPlayer player, BlockPos hall) {
		WorldModule.place(helper.getLevel(), player, InteractionHand.MAIN_HAND, hall);
	}

	/**
	 * Mark the House and the Treasury, and ask for the first inspection.
	 *
	 * <p>Since M1b there is also a farm: "A Household arrives only if its worker
	 * can find a Job" (docs/mechanics/06, "Arrivals"), and M1a's invisible
	 * placeholder Workplace is gone, so a town with nowhere to work draws nobody
	 * at all. {@link Scenes#barn} is the same barn and yard the M1b tests use.
	 */
	private static UUID markHouseAndTreasury(GameTestHelper helper, ServerPlayer player,
			BlockPos hall) {
		TownState town = Towns.hallAt(helper.getLevel(), hall);
		// A Quarrier, not a Farmer: a Farmer's rent is food and goes to the
		// Granary in every settlement mode (12), and this test is about a
		// diamond reaching the Treasury.
		Scenes.barn(helper, net.minecraft.world.level.block.Blocks.STONECUTTER, false);
		markSign(helper, player, HOUSE_SIGN, "[House]");
		markSign(helper, player, TREASURY_SIGN, "[Treasury]");
		Scenes.markWork(helper, player, "quarrier");
		if (town.treasury == null) {
			helper.fail(Component.literal("the [Treasury] sign did not mark the barrel"));
		}
		UUID houseId = null;
		for (PlotWorld plot : town.plotWorlds.values()) {
			if (plot.isHouse()) {
				houseId = plot.plotId();
			}
		}
		PlotSigns.requestInspection(helper.getLevel(), helper.absolutePos(HOUSE_SIGN), player);
		return houseId;
	}

	/**
	 * Write a sign the way a player does and hand it to the validator. The mixin
	 * that calls this on a real edit is glue; the rule is in
	 * {@link PlotSigns}.
	 */
	private static void markSign(GameTestHelper helper, ServerPlayer player, BlockPos relative,
			String header) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(relative);
		if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign)) {
			helper.fail(Component.literal("no sign at " + relative), pos);
			return;
		}
		sign.updateText(text -> text.setMessage(0, Component.literal(header)), true);
		PlotSigns.onSignEdited(level, pos, sign, player);
	}

	/**
	 * One dawn, driven the way the world drives one: move the clock a day on and
	 * let the mod's tick handler notice. Called once a tick from a wait, so a
	 * dawn starts as soon as the last one has come back from the worker.
	 */
	private static void dawn(GameTestHelper helper, long[] day) {
		if (DawnLoop.busy()) {
			return;
		}
		day[0]++;
		helper.setDayTime((int) (24000L * day[0]));
	}
}
