package ifybi.mod.dawn;

import ifybi.mod.audit.Audit;
import ifybi.mod.puppet.PuppetService;
import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.reader.WorldSnapshot;
import ifybi.mod.reader.Workers;
import ifybi.mod.rating.AppraisalPlan;
import ifybi.mod.rating.RatingClient;
import ifybi.mod.rating.RatingPlan;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.world.Bells;
import ifybi.mod.world.Containers;
import ifybi.mod.world.Granary;
import ifybi.mod.world.Safety;
import ifybi.mod.world.TownHall;
import ifybi.mod.world.Treasury;
import ifybi.rules.Config;
import ifybi.rules.domain.Tier;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.Pos;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dawn: the in-game day rollover of the overworld, and what it starts.
 *
 * <p>"Time passes only while a member is online" (docs/mechanics/12-economy.md,
 * "Exploits"). So a rollover does not advance every Town — it advances the ones
 * with a member online at that moment, and the others simply do not have that
 * day. Their {@code lastDawn} does not move, which is what makes an alternate
 * account's town cost its owner's time.
 *
 * <p>The work is split as ADR-0005 requires: the snapshot is copied on the
 * server thread, {@link TownDawn} runs on the worker, and the {@link ifybi.rules.core.Effect}s
 * it returns come back to the server thread to be applied and saved.
 */
public final class DawnLoop {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/dawn");

	/** Dawns finished since the server started; a GameTest waits on this. */
	private static int completed;
	/**
	 * GameTests have no players, so they turn the rule off deliberately rather
	 * than faking a player. Never changed at runtime on a real server.
	 */
	private static boolean requireMemberOnline = true;

	private static long lastWorldDay = Long.MIN_VALUE;
	private static final Set<UUID> RUNNING = new HashSet<>();

	private DawnLoop() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(DawnLoop::tick);
	}

	public static int completed() {
		return completed;
	}

	/** True while a Town's dawn is still on the worker. */
	public static boolean busy() {
		return !RUNNING.isEmpty();
	}

	public static void requireMemberOnline(boolean required) {
		requireMemberOnline = required;
	}

	static void tick(MinecraftServer server) {
		ServerLevel overworld = server.overworld();
		long day = WorldClock.worldDay(overworld);
		if (day == lastWorldDay) {
			return;
		}
		lastWorldDay = day;
		// Nothing should be waiting here — the last dawn to finish drains the
		// queue — but a dawn that never came back must not strand an arrival.
		if (RUNNING.isEmpty()) {
			Market.applyPending(server);
		}
		for (TownState town : Towns.all()) {
			if (town.lastWorldDay == day || RUNNING.contains(town.id)) {
				continue;
			}
			if (requireMemberOnline && !Towns.anyMemberOnline(server, town)) {
				LOG.debug("{}: no member online at dawn; the day does not pass",
						town.town.name());
				continue;
			}
			town.lastWorldDay = day;
			start(server, town);
		}
	}

	/** Runs one Town's dawn now, whatever the world clock says. For a command or a test. */
	public static void runNow(MinecraftServer server, TownState town) {
		if (!RUNNING.contains(town.id)) {
			town.lastWorldDay = WorldClock.worldDay(server.overworld());
			start(server, town);
		}
	}

	/**
	 * The same dawn, computed on the server thread and finished before this
	 * returns. {@code /ifybi debug dawn n} needs it: a player running ten dawns
	 * wants the tenth to have happened by the time the reply arrives, and a bot
	 * asserting on that reply needs it to be true. Nothing on a real server's
	 * clock path uses it — the tick handler still hands the work to the worker,
	 * which is what ADR-0005 asks for.
	 *
	 * @return false when the Town's dimension is not loaded, or a dawn of its
	 *         own is already on the worker
	 */
	public static boolean runNowBlocking(MinecraftServer server, TownState town) {
		if (RUNNING.contains(town.id)) {
			return false;
		}
		town.lastWorldDay = WorldClock.worldDay(server.overworld());
		return start(server, town, true);
	}

	/**
	 * {@code n} Households arrive right now in this Town, through {@link
	 * TownDawn#arriveNow} — the arrival step alone, not a whole dawn: no
	 * Snapshot is copied and the town's own day does not roll. {@code /ifybi
	 * debug arrive [n]} (docs/07-testing.md, "Debug commands") calls this;
	 * {@link ifybi.mod.integration.WorldTownAccess#debugArrive} is the caller.
	 *
	 * @return null when the Town's dimension is not loaded, or a dawn of its
	 *         own is already on the worker
	 */
	public static TownDawn.ArriveResult arriveNowBlocking(MinecraftServer server, TownState state,
			int n) {
		if (RUNNING.contains(state.id)) {
			return null;
		}
		ServerLevel level = levelOf(server, state);
		if (level == null) {
			return null;
		}
		Config cfg = ModConfig.get();
		int today = state.town.lastDawn();
		List<ifybi.rules.market.Listing> elsewhere = Market.openElsewhere(state.id);
		Map<UUID, Integer> headroom = Market.headroom();
		TownDawn.Request request = new TownDawn.Request(state.town, null, null, null,
				Map.of(), Set.of(), Set.of(), 0L, 0.0, 0, 0.0, elsewhere, headroom,
				state.changeHash, today, cfg, WorldClock.dice(level, state.id, today));

		TownDawn.ArriveResult result = TownDawn.arriveNow(request, today, n);
		state.town = result.town();
		EffectApplier.apply(level, state, result.effects());
		Market.enqueue(state, result.arrivalsElsewhere(), List.of());
		Towns.markDirty(state);
		Towns.flush();
		// This call is entirely server-thread, like every debug command — no
		// other dawn's own worker can land in the middle of it — so the move
		// this Town's own Households just queued applies immediately, exactly
		// as `finish` does once RUNNING drains (Market's own class note).
		Market.applyPending(server);
		return result;
	}

	private static boolean start(MinecraftServer server, TownState state) {
		return start(server, state, false);
	}

	private static boolean start(MinecraftServer server, TownState state, boolean inline) {
		ServerLevel level = levelOf(server, state);
		if (level == null) {
			LOG.warn("{}: its dimension {} is not loaded; the dawn is skipped",
					state.town.name(), state.dimension);
			return false;
		}
		Config cfg = ModConfig.get();
		int today = state.town.lastDawn() + 1;

		// 02, "Members": thirty real days without the Founder and the
		// longest-standing Owner has the role. Checked here because a dawn is
		// the one moment a Town is looked at at all.
		ifybi.mod.world.Succession.check(server, state);

		// The seven-day grace of docs/mechanics/02 ends here, if it ends.
		if (TownHall.dissolveDue(state, today)) {
			TownHall.dissolve(level, state);
			return true;
		}

		Tier tier = state.town.tier();
		// A town holding a mine copies the whole column height, not the
		// surface band: its shaft, its tunnel and its field all lie tens of
		// levels below the surface and are read through this same snapshot
		// (SnapshotReader.copy's own note; docs/mechanics/13-mines.md).
		int floorY = state.town.minePlots().isEmpty() ? Integer.MAX_VALUE : level.getMinY();
		// The town's own box, which may have grown past the Tier's side when its
		// walker reached the edge (02, "Sealing"; Founding.grownBox).
		int side = Math.max(state.searchBox, tier.searchBox(cfg));
		SnapshotReader.Copy copy = SnapshotReader.copy(level, state.hall.getX(),
				state.hall.getZ(), side, floorY);

		Map<UUID, Pos> doors = new LinkedHashMap<>();
		Set<UUID> requested = new LinkedHashSet<>();
		for (PlotWorld plot : state.plotWorlds.values()) {
			doors.put(plot.plotId(), SnapshotReader.pos(plot.anchor()));
			if (plot.inspectionRequested()) {
				requested.add(plot.plotId());
			}
		}
		// The Treasury chest is the source of truth for what the town can
		// spend (13, "Payroll"): the ledger's count is read off the live chest
		// here, on the server thread, before the worker spends it.
		Treasury.sync(level, state, cfg);
		long room = treasuryRoom(level, state, cfg);
		Set<UUID> killed = PuppetService.takeKilled();
		long lastHash = state.changeHash;
		// The three things a worker cannot read for itself: the Granary's
		// contents, the mobs standing in the Claim, and every other town's open
		// Leases (07, 05).
		double granary = Granary.points(level, state);
		int hostiles = Safety.hostilesIn(level, state);
		double incidents = Safety.incidentPenalty(cfg, state, today);
		java.util.List<ifybi.rules.market.Listing> elsewhere = Market.openElsewhere(state.id);
		Map<UUID, Integer> headroom = Market.headroom();

		// The road link search's own inputs, gathered here because Towns is
		// server-thread state (03, "Road link"): the hubs, and every other
		// town of Village or higher whose own link held at its last check.
		java.util.List<Column> hubs = ifybi.mod.world.Hubs.of(level, cfg);
		java.util.List<ifybi.rules.claim.RoadLinkRules.ConnectedTown> connectedTowns =
				new java.util.ArrayList<>();
		for (TownState other : Towns.all()) {
			if (other.id.equals(state.id) || !other.town.tier().atLeast(Tier.VILLAGE)) {
				continue;
			}
			connectedTowns.add(new ifybi.rules.claim.RoadLinkRules.ConnectedTown(
					other.town.claim(), other.town.link()));
		}
		boolean promotionRequested = state.promotionRequested;

		// The rating-service inbox and every House's own persisted geometry
		// (docs/06-rating-service.md, "Contract"; ADR-0005: rules keeps no
		// blocks, so the mod remembers a House's Building box itself).
		ifybi.rules.rating.RatingResult ratingResult = state.pendingRating;
		Map<UUID, ifybi.rules.rating.AppraisalResult> appraisals =
				Map.copyOf(state.pendingAppraisals);
		// A submission still in flight (the SubmitCallback has not landed
		// yet) counts as pending too, or a dawn faster than one HTTP round
		// trip resubmits the same due Review (RatingClient's own note).
		boolean ratingJobPending = state.ratingJob != null || state.ratingSubmitInFlight;
		boolean ratingResubmitNeeded = state.ratingResubmitNeeded;
		Set<UUID> appraisalJobPending = new LinkedHashSet<>(state.appraisalSubmitInFlight);
		Map<UUID, TownDawn.HouseGeometry> houseBoxes = new LinkedHashMap<>();
		// The actual job id strings, server-thread state the worker cannot
		// read for itself: carried only so the audit trail's [agent]/[review]
		// lines can name the job they are about (docs/07-testing.md, "Audit
		// trail").
		Map<UUID, String> appraisalJobIds = new LinkedHashMap<>();
		for (PlotWorld plot : state.plotWorlds.values()) {
			if (plot.appraisalJob() != null) {
				appraisalJobPending.add(plot.plotId());
				appraisalJobIds.put(plot.plotId(), plot.appraisalJob().jobId());
			}
			if (plot.houseBoxMin() != null && plot.houseBoxMax() != null
					&& plot.houseBlockHash() != null) {
				Box box = new Box(plot.houseBoxMin().getX(), plot.houseBoxMin().getY(),
						plot.houseBoxMin().getZ(), plot.houseBoxMax().getX(),
						plot.houseBoxMax().getY(), plot.houseBoxMax().getZ());
				houseBoxes.put(plot.plotId(),
						new TownDawn.HouseGeometry(box, plot.houseBlockHash()));
			}
		}
		String ratingJobId = state.ratingJob == null ? null : state.ratingJob.jobId();

		java.util.function.Supplier<WorkOutcome> work = () -> {
			// Fills any chunk the server-thread copy above could not reach from
			// disk before the rules run, and folds it into the change hash the
			// same way a loaded chunk is (docs/m2/integration-notes.md, "Phase
			// three"): otherwise a town with part of its Claim unloaded loses
			// road segments and a Workplace's own door search, and looks
			// "changed" from one dawn to the next by nothing more than which
			// chunks happened to be loaded.
			var snapshot = copy.decode(level);
			Box box = snapshot.bounds();
			Column hall = new Column(state.hall.getX(), state.hall.getZ());
			ifybi.rules.world.RouteReader routeReader =
					new ifybi.mod.reader.WorldRouteReader(level, snapshot);
			// The mine field sweep's own reader: this dawn's snapshot inside its
			// bounds, real (possibly unloaded) chunk data outside it, for any y
			// (docs/mechanics/13-mines.md, "The field").
			ifybi.rules.world.FieldReader fieldReader =
					new ifybi.mod.reader.WorldFieldReader(level, snapshot);
			TownDawn.Result result = TownDawn.run(new TownDawn.Request(state.town, snapshot, box,
					hall, state.emblem, doors, requested, killed, room, granary, hostiles, incidents,
					elsewhere, headroom, lastHash, today, cfg, WorldClock.dice(level, state.id, today),
					routeReader, hubs, connectedTowns, promotionRequested, fieldReader,
					ratingResult, appraisals, ratingJobPending, ratingResubmitNeeded,
					appraisalJobPending, houseBoxes, appraisalJobIds, ratingJobId));
			return new WorkOutcome(snapshot, result);
		};

		RUNNING.add(state.id);

		if (inline) {
			WorkOutcome outcome;
			try {
				outcome = work.get();
			} catch (RuntimeException e) {
				RUNNING.remove(state.id);
				// Logged before it is rethrown: this path is a command, and
				// vanilla answers a command that threw with "command.failed"
				// and prints the cause nowhere outside a development client.
				// A missing config key looked exactly like a dawn that did
				// nothing (docs/m1b/integration-notes.md, phase two).
				LOG.error("{}: the dawn threw", state.town.name(), e);
				throw e;
			}
			finish(level, state, outcome.snapshot(), outcome.result());
			return true;
		}

		Workers.runThen(work::get,
				outcome -> finish(level, state, outcome.snapshot(), outcome.result()));
		return true;
	}

	/** A dawn's own snapshot, alongside its Result, so {@link #finish} can hand both to RatingClient. */
	private record WorkOutcome(WorldSnapshot snapshot, TownDawn.Result result) {
	}

	/** Server thread: take the worker's answer, apply it, and write the Town. */
	private static void finish(ServerLevel level, TownState state, WorldSnapshot snapshot,
			TownDawn.Result result) {
		RUNNING.remove(state.id);
		if (Towns.get(state.id) == null) {
			return; // dissolved while the worker ran
		}
		// The Claim, its bitset included, rides on the Town the rules returned;
		// docs/mechanics/02's "keeps its last sealed footprint" is theirs to
		// enforce, and TownDawn does.
		state.town = result.town();
		state.changeHash = result.changeHash();
		// "the single largest penalty on each, in words" (07): the screens are
		// asked for it between dawns and cannot walk a snapshot of their own.
		state.safetyPenalty = result.safety() == null ? "" : result.safety().worst();
		state.buildingCount = result.buildingCount();
		for (Map.Entry<UUID, List<Pos>> e : result.beds().entrySet()) {
			PuppetService.rememberBeds(state, e.getKey(),
					e.getValue().stream().map(SnapshotReader::blockPos).toList());
		}
		// The anchor a Workplace's Puppets take the point-of-interest ticket on
		// (docs/mechanics/06, "Puppets").
		for (Map.Entry<UUID, Pos> e : result.workstations().entrySet()) {
			PlotWorld plot = state.plotWorlds.get(e.getKey());
			if (plot != null) {
				state.plotWorlds.put(e.getKey(),
						plot.withWorkstation(SnapshotReader.blockPos(e.getValue())));
			}
		}
		// A mine's Output and Supplies chests, from the last inspection that
		// found them (docs/mechanics/13, "Marking a mine").
		for (Map.Entry<UUID, TownDawn.MineChests> e : result.mineChests().entrySet()) {
			PlotWorld plot = state.plotWorlds.get(e.getKey());
			if (plot == null) {
				continue;
			}
			BlockPos output = e.getValue().output() == null ? null
					: SnapshotReader.blockPos(e.getValue().output());
			BlockPos supplies = e.getValue().supplies() == null ? null
					: SnapshotReader.blockPos(e.getValue().supplies());
			state.plotWorlds.put(e.getKey(), plot.withChests(output, supplies));
		}
		for (UUID plotId : result.inspected()) {
			PlotWorld plot = state.plotWorlds.get(plotId);
			if (plot != null) {
				state.plotWorlds.put(plotId, plot.checked(state.town.lastDawn()));
			}
		}
		// A House's own Building bounding box, from a check made this dawn
		// (ADR-0005: rules keeps no such geometry). Only Houses actually
		// re-measured today are here; every other House keeps what it had.
		for (Map.Entry<UUID, TownDawn.HouseGeometry> e : result.houseBoxes().entrySet()) {
			PlotWorld plot = state.plotWorlds.get(e.getKey());
			if (plot == null) {
				continue;
			}
			Box box = e.getValue().box();
			state.plotWorlds.put(e.getKey(), plot.withHouseBox(
					new BlockPos(box.minX(), box.minY(), box.minZ()),
					new BlockPos(box.maxX(), box.maxY(), box.maxZ()), e.getValue().hash()));
		}
		state.reports.putAll(result.plotReports());
		// The town's meal leaves the Granary chest here, lowest-value items
		// first; the rules decided how much (07, "Provisions").
		Granary.consume(level, state, result.granaryEaten());
		EffectApplier.apply(level, state, result.effects(), result.goodsByJob());
		// The bell rings on a crossing into red, not on a red that has been
		// standing all week (07, "Monitoring").
		ringOnCrossing(level, state, result);
		// The Households that chose another town, and the ones that moved at
		// renewal (05). Queued, not written: a cross-town write made while the
		// target's own dawn is still on the worker is overwritten by that dawn's
		// write-back. They are made below, once no dawn is left running.
		Market.enqueue(state, result);
		// "The report is delivered as a written book to the requester and
		// summarized on the Notice Board" (04). The book is the durable copy
		// ([11], Surfaces); the log always keeps one too.
		for (Map.Entry<UUID, String> report : result.reports().entrySet()) {
			PlotWorld plot = state.plotWorlds.get(report.getKey());
			ifybi.mod.integration.Reports.deliver(level, state, plot,
					result.plotReports().get(report.getKey()));
			LOG.info("{}: inspection report —\n{}", state.town.name(), report.getValue());
		}
		// The dawn re-check of docs/mechanics/06: memories, tickets, children's
		// ages, and any Puppet that went missing.
		ifybi.mod.puppet.Puppets.dawn(level);
		PuppetService.dawn(level, state);

		// A Visit ran this dawn (08): the Reviewer's presence, and, if it was a
		// promotion Visit, the fee, the grown Claim and the banner stripe on a
		// pass (09, "The process").
		if (result.reviewHappened()) {
			ifybi.rules.domain.Review review = state.town.review();
			if (review != null && review.verdict() != null) {
				ifybi.rules.domain.Tier tierBefore = state.town.tier();
				if (review.verdict().pass()) {
					ifybi.mod.world.Promotion.grant(level, state, state.town.lastDawn());
				} else {
					ifybi.mod.world.Promotion.refuse(level, state, review.verdict().unmet());
				}
				if (!tierBefore.equals(state.town.tier())) {
					Audit.event(state, "promote", "Tier changed from " + tierBefore.key() + " to "
							+ state.town.tier().key());
				}
			}
			List<BlockPos> path = result.roadWalk().stream()
					.map(SnapshotReader::blockPos)
					.toList();
			ifybi.mod.world.Reviewer.visit(level, state, path);
			// The Visit used the pending RatingResult: its job and inbox
			// entries are spent, and the renders it carried become the
			// Notice Board's maps and the owner's own map item (11,
			// "Images").
			if (result.ratingConsumed()) {
				state.ratingJob = null;
				state.ratingResubmitNeeded = false;
				byte[] overhead = state.pendingOverheadPng;
				byte[] street = state.pendingStreetPng;
				state.pendingRating = null;
				state.pendingOverheadPng = null;
				state.pendingStreetPng = null;
				ifybi.mod.rating.Maps.placeInFrames(level, state, overhead, street);
				ServerPlayer member = onlineMember(level, state);
				if (member != null && review != null) {
					// "Owners also receive the overhead as a map item"
					// alongside the Review book (11, "Images").
					ifybi.mod.rating.Maps.giveOverheadMap(member, overhead);
					ifybi.mod.ui.ReportBook.giveReview(member, state.town, review);
				}
			}
		}
		// A House's own booked visit used a pending AppraisalResult: its job
		// and inbox entry are spent (14, "The first visit").
		for (UUID plotId : result.appraisalsConsumed()) {
			state.pendingAppraisals.remove(plotId);
			PlotWorld plot = state.plotWorlds.get(plotId);
			if (plot != null) {
				state.plotWorlds.put(plotId, plot.withAppraisalJob(null));
			}
		}

		// The audit trail's own per-dawn write (docs/07-testing.md, "Audit
		// trail"): the state line, this dawn's own AuditEvents, and the
		// notices this dawn posted. After every mutation above, so the state
		// line and plots.md both reflect this dawn's final Town.
		Audit.dawn(state, result);

		Towns.markDirty(state);
		Towns.flush();
		submitAndPoll(state, snapshot, result);
		completed++;
		// The Border's own words, every dawn. The reader copies loaded chunks
		// only (ADR-0005), so a town whose chunks are half unloaded reads as a
		// smaller Claim, and this line is what says so.
		LOG.info("{}: the Border at dawn — {}", state.town.name(),
				result.border().surveyText().isEmpty()
						? "sealed, " + result.border().area() + " columns"
						: result.border().surveyText());
		// An open Border may have outgrown its box rather than sprung a leak:
		// grow the box for the next dawn, which re-surveys over the bigger
		// copy well inside the breach grace (02, "Sealing").
		Config cfg = ModConfig.get();
		int side = Math.max(state.searchBox, state.town.tier().searchBox(cfg));
		int grown = ifybi.rules.claim.BorderRules.grownBox(cfg, state.town.tier(), side,
				result.border());
		if (grown > side) {
			state.searchBox = grown;
			LOG.info("{}: the town reaches the edge of its {} search box; {} from the next dawn",
					state.town.name(), side, grown);
		}
		LOG.info("{}: dawn of day {} — {} column(s), {} resident(s), ledger {} marks, "
						+ "Treasury {} item(s)",
				state.town.name(), state.town.lastDawn(), state.town.claim().area(),
				state.town.residentCount(), Math.round(state.town.ledger().marks()),
				state.town.ledger().treasuryUnits());
		// Every town's dawn is over: the cross-town moves can be written now
		// without a dawn landing on top of them (Market's own note).
		if (RUNNING.isEmpty()) {
			Market.applyPending(level.getServer());
		}
	}

	/**
	 * "If a bell is within 8 blocks of the Town Hall, it rings at dawn whenever a
	 * need crosses into red" (07, "Monitoring"). A crossing: the level each need
	 * was at last dawn is kept on the Town so that a week of red rings once.
	 */
	private static void ringOnCrossing(ServerLevel level, TownState state,
			TownDawn.Result result) {
		boolean crossed = false;
		for (Map.Entry<String, ifybi.rules.domain.NeedLevel> e : result.needLevels().entrySet()) {
			var was = state.lastNeedLevel.get(e.getKey());
			if (e.getValue() == ifybi.rules.domain.NeedLevel.RED
					&& was != ifybi.rules.domain.NeedLevel.RED) {
				crossed = true;
			}
			state.lastNeedLevel.put(e.getKey(), e.getValue());
		}
		if (crossed) {
			Bells.ring(level, state);
		}
	}

	private static long treasuryRoom(ServerLevel level, TownState state, Config cfg) {
		if (state.treasury == null) {
			return 0;
		}
		Container chest = Containers.at(level, state.treasury);
		if (chest == null) {
			return 0;
		}
		ItemStack sample = new ItemStack(EffectApplier.currencyItem(cfg));
		return state.town.ledger().treasuryUnits() + Containers.room(chest, sample);
	}

	// ---- the rating service (docs/06-rating-service.md, "Contract") -------

	/**
	 * Hands any {@code RatingPlan}/{@code AppraisalPlan}s this dawn produced to
	 * {@link RatingClient}, together with the dawn's own immutable snapshot,
	 * and polls whatever job is already pending — one poll per dawn per job,
	 * as 06 asks. Every callback lands back here on the server thread through
	 * {@code Workers#onNextTick} ({@link RatingClient}'s own note), so nothing
	 * here races {@code finish} itself or a later dawn.
	 *
	 * <p>{@code rating.url} empty is the whole of "without the rating
	 * service" (06, "Deployment"): nothing is submitted, nothing is polled,
	 * and every plan this dawn built is simply not acted on.
	 */
	private static void submitAndPoll(TownState state, WorldSnapshot snapshot,
			TownDawn.Result result) {
		Config cfg = ModConfig.get();
		if (cfg.str("rating.url").isBlank()) {
			return;
		}
		UUID serverId = Towns.serverId();

		RatingPlan plan = result.ratingPlan();
		if (plan != null) {
			List<Long> sentHashes = new ArrayList<>();
			for (var section : plan.grid().sections()) {
				sentHashes.add(section.hash());
			}
			int submittedOn = state.town.lastDawn();
			// Set synchronously, before the (async) submit even starts: a
			// dawn faster than one HTTP round trip must see this Review as
			// already pending, or it submits a second one before the first
			// submission's own callback has had a chance to land.
			state.ratingSubmitInFlight = true;
			RatingClient.submitReview(cfg, serverId, state.id, state.town.tier().key(),
					state.hall.getY(), snapshot, plan, structureEntries(state),
					new RatingClient.SubmitCallback() {
						@Override
						public void submitted(String jobId) {
							state.ratingSubmitInFlight = false;
							if (Towns.get(state.id) == null) {
								return;
							}
							state.ratingJob = new TownState.RatingJob(jobId, plan.changeHash(),
									submittedOn, sentHashes);
							// This submission is the resubmit itself: clear
							// the flag now, not only once the job is finally
							// consumed, or every dawn between now and the
							// Visit would resubmit again (06, "Contract").
							state.ratingResubmitNeeded = false;
							Audit.event(state, "rating", "submit review job=" + jobId + " sections="
									+ sentHashes.size() + " day=" + submittedOn);
							Towns.markDirty(state);
							Towns.flush();
						}

						@Override
						public void failed(String error) {
							state.ratingSubmitInFlight = false;
							LOG.warn("{}: Review submission failed: {}", state.town.name(), error);
							Audit.event(state, "rating", "submit review failed day=" + submittedOn
									+ ": " + error);
						}
					});
		}

		for (AppraisalPlan ap : result.appraisalPlans()) {
			int submittedOn = state.town.lastDawn();
			state.appraisalSubmitInFlight.add(ap.plotId());
			RatingClient.submitAppraisal(cfg, serverId, state.id, snapshot, ap,
					new RatingClient.SubmitCallback() {
						@Override
						public void submitted(String jobId) {
							state.appraisalSubmitInFlight.remove(ap.plotId());
							PlotWorld plot = state.plotWorlds.get(ap.plotId());
							if (plot == null) {
								return;
							}
							state.plotWorlds.put(ap.plotId(), plot.withAppraisalJob(
									new PlotWorld.AppraisalJob(jobId, ap.blockHash(), submittedOn)));
							Audit.event(state, "rating", "submit appraisal plot=" + shortId(ap.plotId())
									+ " job=" + jobId + " day=" + submittedOn);
							Towns.markDirty(state);
							Towns.flush();
						}

						@Override
						public void failed(String error) {
							state.appraisalSubmitInFlight.remove(ap.plotId());
							LOG.warn("{}: Appraisal submission failed for {}: {}",
									state.town.name(), ap.plotId(), error);
							Audit.event(state, "rating", "submit appraisal plot=" + shortId(ap.plotId())
									+ " failed day=" + submittedOn + ": " + error);
						}
					});
		}

		if (state.ratingJob != null) {
			String jobId = state.ratingJob.jobId();
			RatingClient.pollReview(cfg, jobId, poll -> applyReviewPoll(state, jobId, poll));
		}
		for (PlotWorld plot : List.copyOf(state.plotWorlds.values())) {
			if (plot.appraisalJob() != null) {
				UUID plotId = plot.plotId();
				String jobId = plot.appraisalJob().jobId();
				RatingClient.pollAppraisal(cfg, jobId,
						poll -> applyAppraisalPoll(state, plotId, jobId, poll));
			}
		}
	}

	/** A Review poll's answer, landed on the server thread; consumed by the next dawn. */
	private static void applyReviewPoll(TownState state, String jobId,
			RatingClient.ReviewPollResult poll) {
		if (Towns.get(state.id) == null || state.ratingJob == null
				|| !jobId.equals(state.ratingJob.jobId())) {
			return; // dissolved, or a fresher submission has already replaced this job
		}
		if (poll.done()) {
			state.pendingRating = new ifybi.rules.rating.RatingResult(state.ratingJob.changeHash(),
					poll.rubric(), poll.feedback(), poll.notes(), poll.comparisons());
			state.pendingOverheadPng = poll.overheadPng();
			state.pendingStreetPng = poll.streetPng();
			Audit.event(state, "rating", "poll review job=" + jobId + " done");
			Towns.markDirty(state);
			Towns.flush();
		} else if (poll.failed()) {
			LOG.warn("{}: Review job {} failed: {}", state.town.name(), jobId, poll.error());
			state.ratingJob = null;
			// "failed with missingSections means: resubmit including those
			// Sections" (06, "Contract"): the next dawn's RatingPlan is
			// emitted even outside the ordinary lead-time window.
			state.ratingResubmitNeeded = !poll.missingSections().isEmpty();
			Audit.event(state, "rating", "poll review job=" + jobId + " "
					+ ratingPollOutcome(poll.error(), !poll.missingSections().isEmpty())
					+ errorSuffix(poll.error()));
			Towns.markDirty(state);
			Towns.flush();
		}
		// Still in progress (queued/rendering/describing/judging): nothing to
		// do until a later dawn's own poll.
	}

	/** An Appraisal poll's answer, landed on the server thread; consumed by the next dawn. */
	private static void applyAppraisalPoll(TownState state, UUID plotId, String jobId,
			RatingClient.AppraisalPollResult poll) {
		if (Towns.get(state.id) == null) {
			return;
		}
		PlotWorld plot = state.plotWorlds.get(plotId);
		if (plot == null || plot.appraisalJob() == null
				|| !jobId.equals(plot.appraisalJob().jobId())) {
			return;
		}
		if (poll.done()) {
			state.pendingAppraisals.put(plotId, new ifybi.rules.rating.AppraisalResult(
					plot.appraisalJob().blockHash(), poll.rubric(), poll.advice()));
			Audit.event(state, "rating", "poll appraisal plot=" + shortId(plotId) + " job=" + jobId
					+ " done");
			Towns.markDirty(state);
			Towns.flush();
		} else if (poll.failed()) {
			LOG.warn("{}: Appraisal job {} for {} failed: {}", state.town.name(), jobId, plotId,
					poll.error());
			state.plotWorlds.put(plotId, plot.withAppraisalJob(null));
			Audit.event(state, "rating", "poll appraisal plot=" + shortId(plotId) + " job=" + jobId
					+ " " + ratingPollOutcome(poll.error(), false) + errorSuffix(poll.error()));
			Towns.markDirty(state);
			Towns.flush();
		}
	}

	/** {@code timeout} on a network-level error, {@code missing-sections} or {@code failed} otherwise. */
	private static String ratingPollOutcome(String error, boolean missingSections) {
		if (error != null && error.toLowerCase(java.util.Locale.ROOT).contains("timeout")) {
			return "timeout";
		}
		return missingSections ? "missing-sections" : "failed";
	}

	private static String errorSuffix(String error) {
		return error == null || error.isBlank() ? "" : ": " + error;
	}

	private static String shortId(UUID id) {
		String text = id.toString();
		return text.substring(0, Math.min(8, text.length()));
	}

	/** Every Structure's own kind and position for a Review's metadata (06, "Contract"). */
	private static List<RatingClient.StructureEntry> structureEntries(TownState state) {
		List<RatingClient.StructureEntry> out = new ArrayList<>();
		out.add(new RatingClient.StructureEntry(state.hall.getX(), state.hall.getY(),
				state.hall.getZ(), "hall"));
		for (ifybi.rules.domain.Plot plot : state.town.plots().values()) {
			PlotWorld world = state.plotWorlds.get(plot.id());
			if (world == null || world.anchor() == null) {
				continue;
			}
			String kind = plot.isHouse() ? "house"
					: plot.kind() == ifybi.rules.domain.PlotKind.MINE ? "mine"
					: plot.isSchool() ? "school"
					: "workplace";
			BlockPos p = world.anchor();
			out.add(new RatingClient.StructureEntry(p.getX(), p.getY(), p.getZ(), kind));
		}
		return out;
	}

	/** The first online member of the town, or null; the Review book and map's own recipient. */
	private static ServerPlayer onlineMember(ServerLevel level, TownState state) {
		for (ServerPlayer candidate : level.getServer().getPlayerList().getPlayers()) {
			if (state.isMember(candidate.getUUID())) {
				return candidate;
			}
		}
		return null;
	}

	public static ServerLevel levelOf(MinecraftServer server, TownState state) {
		for (ServerLevel level : server.getAllLevels()) {
			if (level.dimension().location().toString().equals(state.dimension)) {
				return level;
			}
		}
		return null;
	}

	/** For a debug command: where the Town Hall is, in one line. */
	public static String describe(TownState state) {
		BlockPos hall = state.hall;
		return state.town.name() + " day " + state.town.lastDawn() + " at " + hall.getX() + ", "
				+ hall.getZ();
	}
}
