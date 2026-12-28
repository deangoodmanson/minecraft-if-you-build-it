package ifybi.mod.dawn;

import ifybi.mod.audit.AuditEvent;
import ifybi.mod.reader.WorldSnapshot;
import ifybi.mod.state.PlotReport;
import ifybi.mod.world.Safety;
import ifybi.mod.world.Workplaces;
import ifybi.rules.Config;
import ifybi.rules.agent.AgentRules;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.claim.BorderRules;
import ifybi.rules.claim.RoadLinkRules;
import ifybi.rules.core.Dice;
import ifybi.rules.core.Effect;
import ifybi.rules.domain.Appraisal;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.Notice;
import ifybi.rules.domain.NoticeKind;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.PlotKind;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Review;
import ifybi.rules.domain.Town;
import ifybi.rules.economy.EconomyRules;
import ifybi.rules.inspector.InspectionRules;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.inspector.WageRules;
import ifybi.rules.market.Listing;
import ifybi.rules.market.MarketRules;
import ifybi.rules.mines.FieldRules;
import ifybi.rules.mines.MineRules;
import ifybi.rules.mines.SurveyRules;
import ifybi.rules.needs.NeedsRules;
import ifybi.rules.residents.ArrivalRules;
import ifybi.rules.residents.HouseholdRules;
import ifybi.rules.residents.JobRules;
import ifybi.rules.review.ReviewRules;
import ifybi.rules.score.ScoreRules;
import ifybi.rules.structures.BuildingRules;
import ifybi.rules.structures.HouseCheck;
import ifybi.rules.structures.HouseRules;
import ifybi.rules.structures.MineCheck;
import ifybi.rules.structures.RoadReport;
import ifybi.rules.structures.RoadRules;
import ifybi.rules.structures.Walks;
import ifybi.rules.structures.WorkplaceCheck;
import ifybi.rules.tiers.TierRules;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.FieldReader;
import ifybi.rules.world.Pos;
import ifybi.rules.world.RouteReader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One Town's dawn, on the worker thread.
 *
 * <p>This is the loop of docs/mechanics/01-core-loop.md, and it is the mod's
 * counterpart to {@code ifybi.rules.sim.World#dawn}: the same rules, in the same
 * order, driven by a real Snapshot instead of a synthetic one. It holds no state
 * and touches no world — it takes a {@link Request} of plain records and returns
 * a {@link Result} of a new Town, a list of {@link Effect}s and a handful of
 * instructions the server thread carries out (ADR-0005).
 *
 * <p>The order, and why:
 *
 * <ol>
 * <li><b>The day rolls.</b> Only here, and only because a member was online
 *     (docs/mechanics/12).</li>
 * <li><b>The Border.</b> Everything downstream is scoped to the Claim, a breach
 *     stops arrivals and costs Safety, and after three open days the Claim
 *     shrinks and the Plots outside it lose their Certification (02,
 *     "Breach").</li>
 * <li><b>Roads.</b> The graph, and with it which Structures are connected, which
 *     is what a worker's Job depends on (03, 06).</li>
 * <li><b>Inspections</b>: the ones the players asked for, then the spot checks
 *     at 5%, or 50% where the change hash moved. Houses and Workplaces, each on
 *     its own checklist, with three days of grace and revocation at the end of
 *     it (04).</li>
 * <li><b>The Agent</b>, with Appeal held at 50 until the rating service exists
 *     (docs/mechanics/14). A Lease cannot be taken before it has called.</li>
 * <li><b>Needs and the Score.</b> Safety from the snapshot, Provisions from the
 *     Granary's real contents, Shelter from the Leases; then the town eats.
 *     Desirability reads all three and arrivals read Desirability.</li>
 * <li><b>Jobs and School places.</b> A worker takes the Job with the highest
 *     attraction at a certified, connected Workplace with room (06).</li>
 * <li><b>Settlement</b>, then <b>payroll</b>: rent into the ledger and out to
 *     the Treasury, goods in goods and split mode, a Farmer's food to the
 *     Granary in every mode, and the Teachers paid (12, 13).</li>
 * <li><b>Renewals</b>, then <b>arrivals</b>, both against the whole server's
 *     open Leases (05).</li>
 * <li><b>Clocks</b>: killed Puppets, unemployment, revoked Certifications, the
 *     unschooled clock.</li>
 * <li><b>Distress</b>, the bell, and the notices.</li>
 * </ol>
 *
 * <p>Two deliberate differences from {@code sim.World#dawn}: the Border and the
 * road graph come first, because the simulator has no geometry to measure; and
 * inspections run <em>before</em> Needs rather than after, so that Shelter
 * reflects the notices posted this dawn rather than yesterday's. See
 * docs/m1b/world-notes.md.
 */
public final class TownDawn {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/dawn");

	/** How far below and above the ground at the Town Hall {@link #claimHash} reads. */
	private static final int HASH_BELOW_HALL = 16;
	private static final int HASH_ABOVE_HALL = 48;

	/**
	 * The Town's change hash: FNV-1a over every block state id inside the
	 * <b>Claim's own columns</b>, over a band around the ground at the Town
	 * Hall.
	 *
	 * <p>Not the snapshot's own {@code changeHash}, which covers the whole
	 * search box — 80 blocks across for a Hamlet, 304 for a City — so most of
	 * what it hashes is wild ground, and wild ground <em>moves</em>: grass
	 * spreads onto dirt, a crop ripens, leaves decay. A town nobody has touched
	 * then reads as changed every few dawns, which is exactly what 08's "An
	 * untouched town is never re-visited and never costs a rating call" says
	 * must not happen, and every one of those Visits is a paid Review. Measured
	 * on M4's own ten rated towns: six of ten took a second Visit inside twenty
	 * dawns with not one block of the town touched. 02's own wording for this
	 * field — "rolled from block changes inside the Claim" — is what this
	 * computes.
	 *
	 * <p>The Claim's own columns, not its bounding box: {@code Claim.box()} is
	 * the whole search box the Border fill ran over ({@code BorderRules.check}
	 * passes {@code snap.bounds()} straight through), so the bounding box would
	 * hash the same wild ground the snapshot's own hash does. The BitSet is the
	 * sealed area itself.
	 *
	 * <p>An unmeasured Claim (a scenario's abstract one) falls back to the
	 * snapshot's own hash, which is what the field held before.
	 */
	private static long claimHash(WorldSnapshot snap, ifybi.rules.domain.Claim claim, Column hall) {
		Box box = claim == null ? null : claim.box();
		java.util.BitSet columns = claim == null ? null : claim.columns();
		if (box == null || columns == null || columns.isEmpty()) {
			return snap.changeHash();
		}
		// A band around the Town Hall, not the snapshot's whole height. A town
		// holding a mine copies its chunks' *full* column height — 384 levels
		// (SnapshotReader#copy) — and hashing a City's 90,000 columns over all
		// of it, every dawn, on the same worker thread that founds towns and
		// runs every other dawn, is a real cost for no benefit: the Reviewer
		// judges what a town looks like, and the Sections the service exports
		// are themselves a surface band ("8 blocks below its lowest Structure
		// to 8 above its highest", 06). A tunnel dug fifty levels down
		// therefore does not by itself bring the Reviewer, which is the right
		// answer as well as the cheap one.
		int ground = snap.surfaceY(hall.x(), hall.z());
		if (ground == ifybi.rules.world.Snapshot.NO_SURFACE) {
			ground = snap.bounds().minY();
		}
		int minY = Math.max(ground - HASH_BELOW_HALL, snap.bounds().minY());
		int maxY = Math.min(ground + HASH_ABOVE_HALL, snap.bounds().maxY());
		long h = 0xcbf29ce484222325L;
		for (int i = columns.nextSetBit(0); i >= 0; i = columns.nextSetBit(i + 1)) {
			Column column = box.columnAt(i);
			for (int y = minY; y <= maxY; y++) {
				h = (h ^ snap.stateId(column.x(), y, column.z())) * 0x100000001b3L;
			}
		}
		return h;
	}

	/** "Up to 60 road blocks of the Claim's road graph" (docs/m2/world-notes.md, decision 5). */
	private static final int REVIEWER_WALK_BLOCKS = 60;

	/**
	 * Blocks of headroom-and-roof allowance added above a House's own
	 * checklist geometry when approximating its Building bounding box for an
	 * Appraisal export (see {@link #houseBoundingBox}).
	 */
	private static final int HOUSE_ROOF_MARGIN = 4;

	private TownDawn() {
	}

	/**
	 * Everything the worker is allowed to see.
	 *
	 * @param emblem      the town's emblem key ({@code ifybi.mod.world.Emblem
	 *                    #key}, {@code TownState.emblem}), whose banners in the
	 *                    search box are the town's flags (02, "Flags"); null
	 *                    for a reader-less caller and every rules test, which
	 *                    reads as a town with no flags
	 * @param entryDoors  Plot id to the entry door its fill starts from
	 * @param requested   Plots whose owner asked for an inspection
	 * @param killed      Residents whose Puppet was killed since the last dawn
	 * @param treasuryRoomUnits room in the Treasury chest right now, in items
	 * @param granaryPoints hunger points the Granary actually holds (07)
	 * @param hostileMobs mobs inside the Claim, counted on the server thread
	 * @param incidentPenalty the standing Safety incidents, after decay (07)
	 * @param openElsewhere every open Lease in every <em>other</em> town: the
	 *                    server-wide market Households shop in (05)
	 * @param headroom    town id to the members its Tier still allows, so a
	 *                    Household never moves into a full town
	 * @param lastChangeHash the hash at the previous dawn, for the 50% spot check
	 * @param routeReader reads ground the road link search steps outside this
	 *                    Claim's own box (03, "Road link"); null skips the
	 *                    road link entirely, which the rules' own tests and a
	 *                    reader-less caller rely on
	 * @param hubs        the road link's hub columns ({@code roads.hubs})
	 * @param connectedTowns other Villages-or-higher whose own link held at
	 *                    its last check, for the road link search to route
	 *                    through (03, "Road link")
	 * @param promotionRequested set by {@code /town promote}; runs the Review
	 *                    within a day and forces an immediate road link
	 *                    recheck (09, "The process")
	 * @param fieldReader reads ground for a mine's certification survey and its
	 *                    dawn sweep, for any y in the world's range, not only
	 *                    this dawn's own snapshot band (docs/mechanics/13-mines.md,
	 *                    "The field"); null skips every mine's certification
	 *                    and sweep, which the rules' own tests and a
	 *                    reader-less caller rely on, same as {@code routeReader}
	 * @param ratingResult the town's Review job's result, once it landed in the
	 *                    server-thread inbox (docs/06-rating-service.md,
	 *                    "Contract"); null while nothing has come back. Used
	 *                    only when a Visit is due this dawn
	 * @param appraisals  House Plot id to its Appraisal job's result, from the
	 *                    same inbox; used only for a House whose booked dawn
	 *                    is today
	 * @param ratingJobPending true while the town already has a Review job in
	 *                    flight, so {@code RatingSchedule.submitDue} does not
	 *                    submit a second one
	 * @param ratingResubmitNeeded true when the last poll of the town's job
	 *                    came back {@code failed} with {@code missingSections}:
	 *                    a fresh {@code RatingPlan} is emitted even outside the
	 *                    ordinary lead-time window (06, "Contract")
	 * @param appraisalJobPending House Plot ids that already have an Appraisal
	 *                    job in flight, so {@code RatingSchedule
	 *                    .appraisalSubmitDue} does not submit a second one
	 * @param houseBoxes  House Plot id to its Building bounding box and that
	 *                    box's block hash, as of the last inspection that
	 *                    measured it ({@code PlotWorld.houseBoxMin/Max/
	 *                    houseBlockHash}); {@code rules} keeps no such
	 *                    geometry (ADR-0005), so the mod persists it itself
	 * @param appraisalJobIds House Plot id to its Appraisal job's own id
	 *                    string ({@code PlotWorld.appraisalJob().jobId()}),
	 *                    server-thread state the worker cannot read for
	 *                    itself; carried only so the audit trail's
	 *                    {@code [agent]} line can name the job it is about
	 *                    (docs/07-testing.md, "Audit trail")
	 * @param ratingJobId the town's own Review job's id string ({@code
	 *                    TownState.ratingJob.jobId()}), for the same reason,
	 *                    on the audit trail's {@code [review]} line
	 */
	public record Request(
			Town town,
			WorldSnapshot snapshot,
			Box searchBox,
			Column hall,
			String emblem,
			Map<UUID, Pos> entryDoors,
			Set<UUID> requested,
			Set<UUID> killed,
			long treasuryRoomUnits,
			double granaryPoints,
			int hostileMobs,
			double incidentPenalty,
			List<Listing> openElsewhere,
			Map<UUID, Integer> headroom,
			long lastChangeHash,
			int today,
			Config cfg,
			Dice dice,
			RouteReader routeReader,
			List<Column> hubs,
			List<RoadLinkRules.ConnectedTown> connectedTowns,
			boolean promotionRequested,
			FieldReader fieldReader,
			ifybi.rules.rating.RatingResult ratingResult,
			Map<UUID, ifybi.rules.rating.AppraisalResult> appraisals,
			boolean ratingJobPending,
			boolean ratingResubmitNeeded,
			Set<UUID> appraisalJobPending,
			Map<UUID, HouseGeometry> houseBoxes,
			Map<UUID, String> appraisalJobIds,
			String ratingJobId) {

		public Request {
			appraisals = Map.copyOf(appraisals);
			appraisalJobPending = Set.copyOf(appraisalJobPending);
			houseBoxes = Map.copyOf(houseBoxes);
			appraisalJobIds = Map.copyOf(appraisalJobIds);
		}

		/** The pre-M2 shape: no road link search, no promotion Visit, no mines. */
		public Request(Town town, WorldSnapshot snapshot, Box searchBox, Column hall,
				Map<UUID, Pos> entryDoors, Set<UUID> requested, Set<UUID> killed,
				long treasuryRoomUnits, double granaryPoints, int hostileMobs,
				double incidentPenalty, List<Listing> openElsewhere, Map<UUID, Integer> headroom,
				long lastChangeHash, int today, Config cfg, Dice dice) {
			this(town, snapshot, searchBox, hall, entryDoors, requested, killed, treasuryRoomUnits,
					granaryPoints, hostileMobs, incidentPenalty, openElsewhere, headroom,
					lastChangeHash, today, cfg, dice, null, List.of(), List.of(), false, null);
		}

		/** The pre-M3 shape: a road link and a Review, but no mines. */
		public Request(Town town, WorldSnapshot snapshot, Box searchBox, Column hall,
				Map<UUID, Pos> entryDoors, Set<UUID> requested, Set<UUID> killed,
				long treasuryRoomUnits, double granaryPoints, int hostileMobs,
				double incidentPenalty, List<Listing> openElsewhere, Map<UUID, Integer> headroom,
				long lastChangeHash, int today, Config cfg, Dice dice, RouteReader routeReader,
				List<Column> hubs, List<RoadLinkRules.ConnectedTown> connectedTowns,
				boolean promotionRequested) {
			this(town, snapshot, searchBox, hall, entryDoors, requested, killed, treasuryRoomUnits,
					granaryPoints, hostileMobs, incidentPenalty, openElsewhere, headroom,
					lastChangeHash, today, cfg, dice, routeReader, hubs, connectedTowns,
					promotionRequested, null);
		}

		/** The pre-M4 shape: mines, but no rating service. */
		public Request(Town town, WorldSnapshot snapshot, Box searchBox, Column hall,
				Map<UUID, Pos> entryDoors, Set<UUID> requested, Set<UUID> killed,
				long treasuryRoomUnits, double granaryPoints, int hostileMobs,
				double incidentPenalty, List<Listing> openElsewhere, Map<UUID, Integer> headroom,
				long lastChangeHash, int today, Config cfg, Dice dice, RouteReader routeReader,
				List<Column> hubs, List<RoadLinkRules.ConnectedTown> connectedTowns,
				boolean promotionRequested, FieldReader fieldReader) {
			this(town, snapshot, searchBox, hall, null, entryDoors, requested, killed,
					treasuryRoomUnits, granaryPoints, hostileMobs, incidentPenalty, openElsewhere,
					headroom, lastChangeHash, today, cfg, dice, routeReader, hubs, connectedTowns,
					promotionRequested, fieldReader, null, Map.of(), false, false, Set.of(),
					Map.of(), Map.of(), null);
		}
	}

	/**
	 * A House's own Building bounding box and that box's block hash
	 * (ADR-0005: geometry the mod keeps, since {@code rules}' {@code
	 * Certification} carries a Grade, not blocks).
	 */
	public record HouseGeometry(Box box, long hash) {
	}

	/** A Household taking a Lease in another town, for the server thread to carry out. */
	public record Arrival(UUID toTown, UUID toPlot, HouseholdShape shape) {
	}

	/** A Household moving town at renewal: its Puppets and its record go with it (05). */
	public record Relocation(UUID household, HouseholdShape shape, int arrivedOn, UUID toTown,
			UUID toPlot) {
	}

	/**
	 * What the server thread must do about it.
	 *
	 * @param beds        Plot id to the beds the House check found, for Puppets
	 * @param workstations Workplace Plot id to the anchor its Puppets take the
	 *                    point-of-interest ticket on (06, "Puppets")
	 * @param reports     Plot id to the Inspector's report as text, for the Plots
	 *                    whose owner asked for one (04)
	 * @param plotReports the same verdicts as records, for every Plot inspected
	 * @param goodsByJob  the marks each Job's tenants paid, so goods settlement
	 *                    can draw from the right lists (12)
	 * @param granaryEaten hunger points to take out of the Granary chest
	 * @param bell        a need crossed into red: ring the bell (07)
	 * @param reviewHappened true when a Visit ran this dawn: the server thread
	 *                    spawns the Reviewer's Puppet, and if the Visit was a
	 *                    promotion Visit that passed, grants it (08, 09)
	 * @param buildingCount how many distinct Buildings the town's Plots make up
	 *                    right now ({@link BuildingRules#group}), covered under
	 *                    cover — the per-Tier cap's own count (03, "Buildings";
	 *                    09, the ladder). Not persisted on the {@link Town}
	 *                    record itself (ADR-0005: it is geometry, derived from
	 *                    the snapshot, not domain state); the Town screen reads
	 *                    it off {@code TownState} between dawns.
	 * @param roadWalk    up to 60 road positions out from the Town Hall, in
	 *                    breadth-first order, for the Reviewer's own walk when
	 *                    {@code reviewHappened} (08, "walks the roads for a
	 *                    minute"; docs/m2/world-notes.md, decision 5)
	 * @param mineChests  a mine Plot id to its Output and Supplies chests, from
	 *                    the last inspection that found them ({@code
	 *                    ShaftRules.check}, "Marking a mine"), for the server
	 *                    thread to remember on the Plot's {@code PlotWorld}
	 * @param ratingPlan  the Section grid, export boxes and whole-town box to
	 *                    submit for a Review, when {@code RatingSchedule
	 *                    .submitDue} (or a missing-Sections resubmit) says so;
	 *                    null otherwise (06, "Export")
	 * @param appraisalPlans one entry per House whose Appraisal is due to
	 *                    submit this dawn ({@code RatingSchedule
	 *                    .appraisalSubmitDue})
	 * @param houseBoxes  every House Plot's own Building bounding box and its
	 *                    block hash, as of <em>this</em> dawn's own
	 *                    inspections (a House not inspected today keeps
	 *                    whatever {@code Request#houseBoxes} already had, so
	 *                    only entries actually re-measured today are here);
	 *                    for the server thread to remember on the Plot's
	 *                    {@code PlotWorld}
	 * @param ratingConsumed true when a pending {@code RatingResult} was used
	 *                    to complete this dawn's Visit, so the server thread
	 *                    can clear the town's job and inbox
	 * @param appraisalsConsumed House Plot ids whose pending {@code
	 *                    AppraisalResult} was used this dawn, so the server
	 *                    thread can clear that job and inbox entry
	 * @param audit       every {@link AuditEvent} this dawn observed that only
	 *                    the worker can see — an Appraisal's before/after, the
	 *                    Agent's outcome kind, a Review's dimension table and
	 *                    Notebook, whether an inspection was requested or a
	 *                    spot check — for {@code ifybi.mod.audit.Audit} to
	 *                    write on the server thread (docs/07-testing.md,
	 *                    "Audit trail")
	 */
	public record Result(
			Town town,
			BorderCheck border,
			long changeHash,
			List<Effect> effects,
			Map<UUID, List<Pos>> beds,
			Map<UUID, Pos> workstations,
			Set<UUID> inspected,
			Map<UUID, String> reports,
			Map<UUID, PlotReport> plotReports,
			Map<JobKind, Double> goodsByJob,
			double granaryEaten,
			List<Arrival> arrivalsElsewhere,
			List<Relocation> relocations,
			Safety.Measure safety,
			Map<String, NeedLevel> needLevels,
			boolean bell,
			boolean reviewHappened,
			int buildingCount,
			List<Pos> roadWalk,
			Map<UUID, MineChests> mineChests,
			ifybi.mod.rating.RatingPlan ratingPlan,
			List<ifybi.mod.rating.AppraisalPlan> appraisalPlans,
			Map<UUID, HouseGeometry> houseBoxes,
			boolean ratingConsumed,
			Set<UUID> appraisalsConsumed,
			List<AuditEvent> audit) {
	}

	/** A mine's Output and Supplies chests, either possibly null (13, "Marking a mine"). */
	public record MineChests(Pos output, Pos supplies) {
	}

	/** Everything one dawn accumulates, so the phases can be methods and not a wall. */
	private static final class State {
		Town town;
		final List<Effect> effects = new ArrayList<>();
		final Map<UUID, List<Pos>> beds = new LinkedHashMap<>();
		final Map<UUID, Pos> workstations = new LinkedHashMap<>();
		final Set<UUID> inspected = new LinkedHashSet<>();
		final Map<UUID, String> reports = new LinkedHashMap<>();
		final Map<UUID, PlotReport> plotReports = new LinkedHashMap<>();
		final Map<JobKind, Double> goodsByJob = new EnumMap<>(JobKind.class);
		final List<Arrival> arrivalsElsewhere = new ArrayList<>();
		final List<Relocation> relocations = new ArrayList<>();
		final Map<String, NeedLevel> needLevels = new LinkedHashMap<>();
		double granaryEaten;
		Safety.Measure safety;
		boolean bell;
		/** This dawn's road measure, for the Review's live {@code TierRules.unmet}. */
		RoadReport roadReport;
		/** True when a Visit ran this dawn, for the server thread's presentation. */
		boolean reviewHappened;
		/** How many distinct Buildings the town's Plots make up (03, "Buildings"). */
		int buildingCount;
		/** Up to 60 road positions out from the Hall, for the Reviewer's own walk. */
		List<Pos> roadWalk = List.of();
		/** A mine Plot id to its Output and Supplies chests, from the last check. */
		final Map<UUID, MineChests> mineChests = new LinkedHashMap<>();
		/** Every Structure's door column and the whole road graph, for {@code SectionRules.grid}. */
		final List<Box> ratingStructureBoxes = new ArrayList<>();
		List<Column> ratingRoadColumns = List.of();
		/** A House Plot id to its Building box and hash, from a check made this dawn. */
		final Map<UUID, HouseGeometry> houseBoxes = new LinkedHashMap<>();
		/** Set when a Visit is due this dawn and submits or resubmits a Review. */
		ifybi.mod.rating.RatingPlan ratingPlan;
		final List<ifybi.mod.rating.AppraisalPlan> appraisalPlans = new ArrayList<>();
		/** True when this dawn's Visit used a pending {@code RatingResult}. */
		boolean ratingConsumed;
		final Set<UUID> appraisalsConsumed = new LinkedHashSet<>();
		/** The audit trail's own events, in the order they happened (docs/07-testing.md). */
		final List<AuditEvent> audit = new ArrayList<>();
	}

	public static Result run(Request in) {
		Config cfg = in.cfg();
		int today = in.today();
		State s = new State();
		// The Town's own change hash, over the Claim. Nothing set it before
		// M4's integration pass: `TownState.changeHash` carried the world's
		// hash from dawn to dawn (the Inspector's spot-check rate reads it,
		// through `Request.lastChangeHash`), but the *domain* `Town` record
		// kept the 0 it was founded with, and `ReviewRules.nextVisit`'s first
		// line is `if (town.changeHash() == town.lastVisitHash()) return null`
		// — 0 == 0 on the very first dawn, so a town never scheduled a Visit at
		// all and the Reviewer never came (08, "Every review.intervalDays ...
		// if the town's change hash moved since the last Visit"). Set here,
		// before `review()` reads it.
		s.town = in.town().withDay(today);
		if (in.snapshot() != null) {
			s.town = s.town.withChangeHash(claimHash(in.snapshot(), s.town.claim(), in.hall()));
		}

		// 2. The Border.
		BorderCheck border = BorderRules.check(cfg, in.snapshot(), in.hall(), s.town.tier(),
				in.emblem());
		border = applyBorder(in, s, border, today);

		// 3. Roads: which Structures are connected (03, "Road").
		List<Column> structureColumns = new ArrayList<>();
		List<Column> roadColumns = connect(in, s, structureColumns);

		// The per-Tier Building cap's own count (03, "Buildings"; 09, the
		// ladder): the same grouping PlotSigns.buildingCapRefusal runs at
		// sign-placement time, over the whole town at once, for the Town
		// screen's "Buildings N of M" line.
		s.buildingCount = buildings(in, s);

		// 3.5. The road link: at founding, on a promotion request, and every
		// roads.linkRecheckDays dawns (03, "Road link").
		roadLink(in, s, today);

		// 4. Inspections and spot checks.
		inspect(in, s);

		// 5. The Agent, Appeal held at 50 without a rating result for the
		// House's current block hash.
		agent(in, s, today);

		// 6. Needs, the town's meal, and the Score.
		needs(in, s, structureColumns, roadColumns, border);

		// 6.5. The Reviewer's Visit: scheduling, and running one when due
		// (08, "When the Reviewer visits").
		review(in, s, today);

		// 6.6. What to submit to the rating service this dawn, if anything
		// (06, "Export"; "The mod submits a Review... several days before
		// it").
		ratingPlans(in, s, today, structureColumns);

		// 7. Jobs and School places.
		assignJobs(cfg, s, today);
		assignSchoolPlaces(cfg, s);

		// 7.5. The weekly re-evaluation: an employed worker who could do
		// better elsewhere moves, with a cooldown (06, "How workers choose";
		// 13, the same for a mine or a School).
		reevaluateJobs(cfg, s, today);

		// 8. Settlement, then payroll.
		settle(in, s, today);

		// 8.5. The field sweep: every certified, staffed, un-halted mine, after
		// payroll (13, "Payroll"; "The field").
		sweepMines(in, s, today);

		// 9. Renewals, then arrivals, across every town on the server.
		renewals(in, s, today);
		arrivals(in, s, today);

		// 10. Clocks, and the Households a killed Puppet takes with it.
		clocks(in, s, today);

		// 11. Distress, the bell, the notices.
		distress(in, s, today);

		return new Result(s.town, border, in.snapshot().changeHash(), s.effects, s.beds,
				s.workstations, s.inspected, s.reports, s.plotReports, s.goodsByJob,
				s.granaryEaten, s.arrivalsElsewhere, s.relocations, s.safety, s.needLevels,
				s.bell, s.reviewHappened, s.buildingCount, s.roadWalk, s.mineChests, s.ratingPlan,
				s.appraisalPlans, s.houseBoxes, s.ratingConsumed, s.appraisalsConsumed, s.audit);
	}

	// ---- 2. Border -------------------------------------------------------

	/**
	 * docs/mechanics/02, "Breach": an open Border keeps the last sealed
	 * footprint, names the leak and stops arrivals; "after three days still open,
	 * the Claim shrinks to the sealed area that still contains the Town Hall, or
	 * to the Town Hall's own column if nothing does; Plots outside it lose their
	 * Certification."
	 */
	private static BorderCheck applyBorder(Request in, State s, BorderCheck border, int today) {
		Config cfg = in.cfg();
		if (!border.sealed()) {
			s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.NEED_RED,
					border.openText()));
			Integer since = s.town.claim().breachSince();
			s.town = s.town.withClaim(s.town.claim().breach(today));
			int open = since == null ? 0 : today - since;
			if (open < cfg.i("claims.breachGraceDays")) {
				return border;
			}
			// The shrink. BorderRules.shrink is the same fill: a Border whose
			// outer wall is open shrinks to whatever inner ring still seals the
			// Hall, and to nothing when none does.
			BorderCheck shrunk = BorderRules.shrink(cfg, in.snapshot(), in.hall(),
					s.town.tier(), in.emblem());
			s.town = s.town.withClaim(InspectionRules.claim(shrunk, today)
					.breach(since == null ? today : since));
			s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.NEED_RED,
					"The Claim has shrunk to " + s.town.claim().area()
							+ " column(s) after " + open + " open days"));
			decertifyOutside(in, s);
			return shrunk;
		}
		if (border.tooLarge()) {
			s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.NEED_RED,
					border.tooLargeText()));
			s.town = s.town.withClaim(s.town.claim().seal(today));
			return border;
		}
		int before = s.town.claim().area();
		boolean wasSealed = s.town.claim().sealed();
		s.town = s.town.withClaim(InspectionRules.claim(border, today));
		// A Claim that grew or shrank while staying sealed is worth a line, or
		// the owner never learns the Border moved: "Sealed: 1,173 columns".
		if (!wasSealed || before != border.area()) {
			s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.GROWTH_HALTED,
					String.format(java.util.Locale.ROOT, "Sealed: %,d columns", border.area())));
		}
		return border;
	}

	/** "Plots outside it lose their Certification" (02, "Breach"). */
	private static void decertifyOutside(Request in, State s) {
		for (Plot plot : List.copyOf(s.town.plots().values())) {
			Pos door = in.entryDoors().get(plot.id());
			if (door == null || !plot.certified()
					|| s.town.claim().contains(door.x(), door.z())) {
				continue;
			}
			s.town = s.town.withPlot(plot.withCertification(null).withNotice(null));
			s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.SPOT_CHECK_FAILED,
					"A Plot fell outside the Claim and lost its Certification"));
		}
	}

	// ---- 3. Roads --------------------------------------------------------

	/**
	 * The road column each Plot's door path reaches, and from it whether the
	 * Structure is connected: "a path of road blocks runs from the road block its
	 * entry door or anchor reaches to within {@code roads.hallRadius} blocks of
	 * the Town Hall" (03, "Road").
	 *
	 * <p>Two Structures both connected to the Hall's graph are connected to each
	 * other, which is what "road-connected to its Lease" means for a worker
	 * taking a Job (06, "Jobs").
	 */
	private static List<Column> connect(Request in, State s, List<Column> structureColumns) {
		Config cfg = in.cfg();
		// One graph for the whole step: the door paths are matched against it,
		// the measures are taken over it, and the Reviewer walks it.
		RoadRules.RoadGraph graph = RoadRules.graph(cfg, in.snapshot());
		List<UUID> ids = new ArrayList<>();
		List<Column> roads = new ArrayList<>();
		for (Plot plot : s.town.plots().values()) {
			Pos door = in.entryDoors().get(plot.id());
			if (door == null) {
				continue;
			}
			ids.add(plot.id());
			structureColumns.add(door.column());
			// A stand-in for the Structure's own bounding box, since geometry
			// like that lives only where a check actually measured it (03's
			// "Buildings" grouping only ever needed the door column, not a
			// box). Good enough for SectionRules.grid's "8 below the lowest
			// Structure": the door sits at ground level for every kind of
			// Structure this Claim can have.
			s.ratingStructureBoxes.add(new Box(door.x(), door.y(), door.z(), door.x(), door.y(),
					door.z()));
			roads.add(roadFrom(cfg, in.snapshot(), graph, door));
		}
		var report = RoadRules.measure(cfg, in.snapshot(), graph, in.hall(), roads);
		s.roadReport = report;
		s.roadWalk = roadWalk(graph, in.hall(), REVIEWER_WALK_BLOCKS);
		s.ratingRoadColumns = allRoadColumns(graph, s.town.claim());
		// The road graph is taken over the snapshot's heightmap, because "bridges
		// and tunnels are road if their surface is" (03). When the heightmap
		// describes something other than the ground — a Claim whose chunks were
		// mostly unloaded (docs/m1/integration-notes.md, defect 7), or a
		// GameTest's barrier shell (docs/m1/world-notes.md, note 18) — it finds
		// no road blocks at all. Cutting every Job in the town on the strength of
		// a reading like that would be worse than trusting the door paths, which
		// are walked over real blocks, so a Structure whose own path reached a
		// road counts as connected.
		boolean blind = report.roadBlocks() == 0;
		for (int i = 0; i < ids.size(); i++) {
			Plot plot = s.town.plots().get(ids.get(i));
			if (plot != null) {
				boolean connected = blind ? roads.get(i) != null : report.connected().get(i);
				s.town = s.town.withPlot(plot.withConnected(connected));
			}
		}
		s.town = s.town.withRoads(report.quality());
		return roads;
	}

	/**
	 * Every road column of the graph <b>inside the Claim</b>, for {@code
	 * SectionRules.grid}'s own "no Structure and no road" emptiness test and
	 * for the rating service's metadata {@code roads} array (06, "A Review's
	 * metadata.json carries... the road blocks").
	 *
	 * <p>Inside the Claim, because the graph is taken over the whole search
	 * box — 80 blocks across for a Hamlet — and "natural ground wears the
	 * palette" (03, "Road"): a patch of wild gravel or cobble a few dozen
	 * blocks outside the Border is a road column of that graph. Unfiltered, it
	 * kept a Section of pure wilderness alive through {@code grid}'s emptiness
	 * test, and that Section was then exported, rendered, described and paid
	 * for — and, having almost nothing in it, described *wrongly*: a Section
	 * holding one sliver of a House and forty acres of grass came back as
	 * "five matching oak-plank cottages around a central tree", which then
	 * went into the player's own Notebook (M4 integration, seam 9). Two of
	 * M4's ten rated towns carried two such Sections each.
	 */
	private static List<Column> allRoadColumns(RoadRules.RoadGraph g, Claim claim) {
		List<Column> out = new ArrayList<>();
		Box box = g.box();
		for (int i = g.road().nextSetBit(0); i >= 0; i = g.road().nextSetBit(i + 1)) {
			Column c = box.columnAt(i);
			if (claim == null || claim.box() == null || claim.contains(c)) {
				out.add(c);
			}
		}
		return out;
	}

	/**
	 * Up to {@code limit} road positions out from the Town Hall, in breadth-
	 * first order, for the Reviewer's own walk (08, "walks the roads for a
	 * minute"; docs/m2/world-notes.md, decision 5: "up to 60 road blocks of
	 * the Claim's road graph"). Seeded from every road column touching the
	 * Hall itself — the same set {@link RoadRules#measure} calls the Hall's
	 * own roots — so the walk starts exactly where the routine road measure
	 * says the Hall's road begins, not from the Hall's own column, which is
	 * the Charter's, not a road block.
	 */
	private static List<Pos> roadWalk(RoadRules.RoadGraph g, Column hall, int limit) {
		Box box = g.box();
		List<Pos> out = new ArrayList<>();
		Set<Integer> seen = new LinkedHashSet<>();
		java.util.Deque<Integer> queue = new java.util.ArrayDeque<>();
		for (int i = g.road().nextSetBit(0); i >= 0; i = g.road().nextSetBit(i + 1)) {
			Column c = box.columnAt(i);
			if (Math.abs(c.x() - hall.x()) <= 1 && Math.abs(c.z() - hall.z()) <= 1 && seen.add(i)) {
				queue.add(i);
			}
		}
		while (!queue.isEmpty() && out.size() < limit) {
			int i = queue.poll();
			Column c = box.columnAt(i);
			out.add(c.at(g.surfaceAt(i) + 1));
			for (Column n : List.of(c.offset(1, 0), c.offset(-1, 0), c.offset(0, 1),
					c.offset(0, -1))) {
				int ni = box.columnIndex(n.x(), n.z());
				if (ni >= 0 && g.road().get(ni) && seen.add(ni)) {
					queue.add(ni);
				}
			}
		}
		return out;
	}

	/**
	 * The road block a door's outer side can walk to, or null (03,
	 * "Reachability"): the <em>nearest</em> one the door path reaches that the
	 * road graph itself holds as road.
	 *
	 * <p>Both qualifications are load-bearing, and both were found by a live
	 * stamp of the {@code mine} template (docs/m3/integration-notes.md,
	 * "Close"). <b>Of the graph:</b> a mine's shaft is road palette all the way
	 * down (13, "The shaft is a road", and {@link
	 * ifybi.rules.structures.ShaftRules} grades only road-palette blocks), and
	 * {@link Walks#reach} takes a free one-block drop, so a {@code [Mine]}
	 * anchor's own door path walks twenty levels down its own shaft and finds
	 * cobblestone there — a column whose <em>surface</em>, which is all the
	 * road graph reads, is the plate far above and no road at all. Matching the
	 * reached block against the graph's own surface for that column is what
	 * keeps "the road block its entry door or anchor reaches" a block of the
	 * road (03), not any palette block anywhere under the walk. <b>Nearest:</b>
	 * {@link Walks#reach} answers with a {@code HashMap}, so "the first road in
	 * the map" was whichever one hashing happened to put first — two Houses
	 * thirteen blocks apart on one street both reported the same column sixteen
	 * blocks west of one of them. Which column is reported decides which
	 * segment a Structure is judged by, so it must be the one the door actually
	 * steps onto.
	 *
	 * <p>A snapshot holding no road graph at all — most of a Claim unloaded, a
	 * GameTest's barrier shell — falls back to the palette test alone, which is
	 * the same "the door paths decide connection rather than every Job being
	 * cut" the caller's own blind case rests on (03).
	 */
	private static Column roadFrom(Config cfg, WorldSnapshot snap, RoadRules.RoadGraph graph,
			Pos door) {
		int within = cfg.i("structures.house.roadWithin");
		List<String> palette = RoadRules.palette(cfg);
		boolean blind = graph.blocks() == 0;
		Pos best = null;
		for (Pos side : ifybi.rules.structures.Doors.sides(door)) {
			Pos from = Walks.standable(snap, side) ? side
					: Walks.standable(snap, side.down()) ? side.down() : null;
			if (from == null) {
				continue;
			}
			for (Pos reached : Walks.reach(snap, from, within, p -> true).keySet()) {
				Pos road = reached.down();
				if (!RoadRules.isRoad(palette, snap.block(road))) {
					continue;
				}
				if (!blind && (graph.segmentAt(road.x(), road.z()) < 0
						|| graph.surfaceOf(road.x(), road.z()) != road.y())) {
					continue;
				}
				if (best == null || nearer(door, road, best)) {
					best = road;
				}
			}
		}
		return best == null ? null : best.column();
	}

	/** Manhattan distance from the door, then y, then x, then z: a stable order. */
	private static boolean nearer(Pos door, Pos candidate, Pos best) {
		int a = manhattan(door, candidate);
		int b = manhattan(door, best);
		if (a != b) {
			return a < b;
		}
		if (candidate.y() != best.y()) {
			return Math.abs(candidate.y() - door.y()) < Math.abs(best.y() - door.y());
		}
		return candidate.x() != best.x() ? candidate.x() < best.x() : candidate.z() < best.z();
	}

	private static int manhattan(Pos a, Pos b) {
		return Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z());
	}

	/**
	 * The per-Tier Building cap's own count: every Plot's own entry door, one
	 * building number per Plot, dense ({@link BuildingRules#group}) — "Plots
	 * that connect under cover... form one building for the per-Tier cap" (02,
	 * "Plots and signs"). The same one door per Plot {@code
	 * PlotSigns.buildingCapRefusal} uses for the identical grouping at
	 * sign-placement time.
	 */
	private static int buildings(Request in, State s) {
		List<List<Pos>> plotDoors = new ArrayList<>();
		for (Plot plot : s.town.plots().values()) {
			Pos door = in.entryDoors().get(plot.id());
			if (door != null) {
				plotDoors.add(List.of(door));
			}
		}
		return BuildingRules.group(in.cfg(), in.snapshot(), plotDoors).count();
	}

	// ---- 3.5. Road link ----------------------------------------------------

	/**
	 * "The search runs off-thread against chunk data... and first re-verifies
	 * the last known route before searching afresh. It is re-checked weekly;
	 * a link that breaks posts a notice naming where the road now ends" (03,
	 * "Road link"). Run at founding (an unset {@code checkedOn}), on a
	 * promotion request, and every {@code roads.linkRecheckDays} dawns.
	 */
	private static void roadLink(Request in, State s, int today) {
		Config cfg = in.cfg();
		Link current = s.town.link();
		boolean due = current.checkedOn() == 0
				|| today - current.checkedOn() >= cfg.i("roads.linkRecheckDays")
				|| in.promotionRequested();
		if (!due || in.routeReader() == null) {
			return;
		}
		boolean wasConnected = current.connected();
		Link updated;
		if (current.connected() && RoadLinkRules.verify(cfg, in.routeReader(), current)) {
			// Still holds: re-stamp the check day without a fresh search.
			updated = new Link(true, current.via(), current.length(), current.litShare(),
					current.endsAt(), current.route(), current.straightDistance(), today);
		} else {
			updated = RoadLinkRules.search(cfg, in.routeReader(), s.town.claim(), in.hall(),
					in.hubs(), in.connectedTowns(), today);
		}
		s.town = s.town.withLink(updated);
		if (wasConnected && !updated.connected()) {
			String where = updated.endsAt() == null ? "nowhere found" : updated.endsAt().text();
			String text = "Road link broken; the road ends at " + where;
			s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.LINK_BROKEN, text));
			s.town = s.town.withNotice(new Notice(NoticeKind.LINK_BROKEN, null, text, today, today,
					updated.endsAt()));
		}
	}

	// ---- 6.5. The Reviewer's Visit -----------------------------------------

	/**
	 * Schedules and, when due, performs a Visit (08, "When the Reviewer
	 * visits"; "The written Review"). Scheduling and running are the same
	 * dawn only when a promotion was just requested (09, "within a day").
	 */
	private static void review(Request in, State s, int today) {
		Config cfg = in.cfg();
		if (s.town.nextVisitOn() == null) {
			Integer next = ReviewRules.nextVisit(cfg, in.dice(), s.town, today);
			if (next != null) {
				s.town = s.town.withNextVisitOn(next);
			}
		}
		boolean due = (s.town.nextVisitOn() != null && today >= s.town.nextVisitOn())
				|| in.promotionRequested();
		if (!due) {
			return;
		}
		Review previous = s.town.review();
		// The Score just before this Visit updates it — always real, even on
		// the first Visit, unlike `previous` (null before the first Review):
		// Safety/Roads/Housing/Work are live every dawn and beauty starts at
		// the neutral 50 a founded Town carries (`Town.founded`), so the
		// audit trail's "before" is never a guess (docs/07-testing.md, "Audit
		// trail").
		ifybi.rules.domain.Score scoreBefore = s.town.score();
		List<String> unmet = List.of();
		if (in.promotionRequested() && s.roadReport != null) {
			List<Certification> houses = new ArrayList<>();
			for (Plot p : s.town.housePlots()) {
				if (p.certified()) {
					houses.add(p.certification());
				}
			}
			unmet = TierRules.unmet(cfg, s.town, s.roadReport, s.town.score(), houses,
					s.town.link());
		}
		// A pending RatingResult completes the Visit (06, "Contract"; rules
		// notes decision 7: its own changeHash — not necessarily the town's
		// current one — is what "was judged", and is still accepted). Beauty
		// is updated, and the live Score recomputed with it, before the
		// Review is built, so the Review's own dimension table shows this
		// Visit's beauty rather than yesterday's.
		ifybi.rules.rating.RatingResult rating = in.ratingResult();
		ifybi.rules.domain.Score score = s.town.score();
		if (rating != null) {
			s.town = s.town.withBeauty(ReviewRules.beautyAfter(cfg, s.town, previous, rating));
			score = ScoreRules.compute(cfg, s.town);
			s.ratingConsumed = true;
		}
		Review review = ReviewRules.visit(cfg, s.town, score, previous,
				in.promotionRequested(), unmet, today, rating);
		s.town = s.town.withReview(review).withScore(score)
				.withLastVisitHash(review.changeHash()).withNextVisitOn(null);
		s.reviewHappened = true;
		auditReview(s, scoreBefore, review, in.ratingJobId());

		String summary = summaryLine(s.town.score());
		s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.NEED_RED, summary));
		s.effects.add(new Effect.SendReport(s.town.id(),
				title("Review of " + s.town.name() + ", day " + today),
				reviewBody(s.town.name(), today, review, previous)));
	}

	/**
	 * The {@code [review]} lines: the dimension table before and after, beauty,
	 * whether partial, the change hash judged, and the rating-service job id
	 * on one line; the Notebook, one line per Section, and the verdict, if
	 * this was a promotion Visit, each their own line so a grep for any one of
	 * them still finds {@code [review]} (docs/07-testing.md, "Audit trail").
	 */
	private static void auditReview(State s, ifybi.rules.domain.Score before, Review review,
			String jobId) {
		ifybi.rules.domain.Score now = review.score();
		StringBuilder t = new StringBuilder();
		t.append("dimensions safety ").append(dim(before.safety(), now.safety()))
				.append(", roads ").append(dim(before.roads(), now.roads()))
				.append(", housing ").append(dim(before.housing(), now.housing()))
				.append(", work ").append(dim(before.work(), now.work()))
				.append(", beauty ").append(dim(before.beauty(), now.beauty()))
				.append(" | partial=").append(review.partial())
				.append(" | changeHash=").append(review.changeHash());
		if (jobId != null) {
			t.append(" | job=").append(jobId);
		}
		s.audit.add(new AuditEvent("review", t.toString()));
		for (Review.SectionNote note : review.notes()) {
			s.audit.add(new AuditEvent("review",
					"notebook " + note.x() + "," + note.z() + ": " + note.text()));
		}
		if (review.verdict() != null) {
			s.audit.add(new AuditEvent("review", review.verdict().pass() ? "verdict pass"
					: "verdict fail: " + String.join("; ", review.verdict().unmet())));
		}
	}

	private static String dim(Double before, double now) {
		return before == null ? fmt(now) : fmt(before) + "->" + fmt(now);
	}

	/** "Score 62: Safety 60, Roads 48, Housing 70, Work 55, Beauty 50" (08). */
	private static String summaryLine(ifybi.rules.domain.Score score) {
		return String.format(java.util.Locale.ROOT,
				"Score %.0f: Safety %.0f, Roads %.0f, Housing %.0f, Work %.0f, Beauty %.0f",
				score.total(), score.safety(), score.roads(), score.housing(), score.work(),
				score.beauty());
	}

	/** Vanilla's 32-character book title limit. */
	private static String title(String full) {
		return full.length() <= 32 ? full : full.substring(0, 31).stripTrailing() + "…";
	}

	/**
	 * The five-row dimension table with the change since the last Visit, the
	 * three lowest items, the beauty note, and the verdict, if this was a
	 * promotion Visit (08, "The written Review").
	 */
	private static String reviewBody(String town, int today, Review review, Review previous) {
		ifybi.rules.domain.Score score = review.score();
		ifybi.rules.domain.Score before = previous == null ? null : previous.score();
		StringBuilder out = new StringBuilder();
		out.append("Review of ").append(town).append(", day ").append(today).append("\n\n");
		row(out, "Safety", score.safety(), before == null ? null : before.safety());
		row(out, "Roads", score.roads(), before == null ? null : before.roads());
		row(out, "Housing", score.housing(), before == null ? null : before.housing());
		row(out, "Work", score.work(), before == null ? null : before.work());
		row(out, "Beauty", score.beauty(), before == null ? null : before.beauty());
		out.append("\n");
		for (String line : score.lowest()) {
			out.append(line).append("\n");
		}
		if (review.partial()) {
			out.append("\nBeauty: held at 50; no rating service yet\n");
		} else {
			if (review.beautyText() != null && !review.beautyText().isBlank()) {
				out.append("\n").append(review.beautyText()).append("\n");
			}
			// The Notebook: one line per Section, placed by compass direction
			// (08, "The written Review").
			if (!review.notes().isEmpty()) {
				out.append("\n");
				for (Review.SectionNote note : review.notes()) {
					out.append(ifybi.mod.ui.ReportBook.notebookLine(note)).append("\n");
				}
			}
		}
		if (review.verdict() != null) {
			out.append("\n");
			if (review.verdict().pass()) {
				out.append("Verdict: promotion passed\n");
			} else {
				out.append("Verdict: promotion refused\n");
				for (String u : review.verdict().unmet()) {
					out.append("- ").append(u).append("\n");
				}
			}
		}
		return out.toString();
	}

	private static void row(StringBuilder out, String name, double now, Double before) {
		double delta = before == null ? 0 : now - before;
		out.append(String.format(java.util.Locale.ROOT, "%s %.0f (%s%.0f)\n", name, now,
				delta >= 0 ? "+" : "", delta));
	}

	// ---- 6.6. What to submit to the rating service ------------------------

	/**
	 * Builds the {@link ifybi.mod.rating.RatingPlan} for a due (or
	 * missing-Sections resubmit) Review, and one {@link
	 * ifybi.mod.rating.AppraisalPlan} per House whose Appraisal is due
	 * (docs/06-rating-service.md, "Export"; "The mod submits a Review... An
	 * Appraisal is submitted when the Agent is booked and handled the same
	 * way"). The server thread hands both to {@code RatingClient}.
	 */
	private static void ratingPlans(Request in, State s, int today, List<Column> structureColumns) {
		Config cfg = in.cfg();

		boolean due = ifybi.rules.rating.RatingSchedule.submitDue(cfg, s.town.nextVisitOn(), today,
				in.ratingJobPending(), in.promotionRequested()) || in.ratingResubmitNeeded();
		ifybi.rules.world.Box claimBox = s.town.claim().box();
		if (due && claimBox != null) {
			ifybi.rules.rating.SectionRules.Grid grid = ifybi.rules.rating.SectionRules.grid(cfg,
					in.snapshot(), s.town.claim(), in.hall(), structureColumns, s.ratingRoadColumns,
					s.ratingStructureBoxes);
			if (!grid.sections().isEmpty()) {
				Box townBox = new Box(claimBox.minX(), grid.minY(), claimBox.minZ(),
						claimBox.maxX(), grid.maxY(), claimBox.maxZ());
				s.ratingPlan = new ifybi.mod.rating.RatingPlan(grid, townBox,
						in.snapshot().changeHash(), s.ratingRoadColumns);
			}
		}

		for (Plot plot : s.town.plots().values()) {
			if (!plot.isHouse()) {
				continue;
			}
			boolean pending = in.appraisalJobPending().contains(plot.id());
			if (!ifybi.rules.rating.RatingSchedule.appraisalSubmitDue(cfg, plot.appraisal(), today,
					pending)) {
				continue;
			}
			HouseGeometry geo = s.houseBoxes.get(plot.id());
			if (geo == null) {
				geo = in.houseBoxes().get(plot.id());
			}
			Pos door = in.entryDoors().get(plot.id());
			if (geo == null || door == null) {
				continue;
			}
			Box houseBox = ifybi.rules.rating.SectionRules.houseBox(geo.box());
			String facing = ifybi.mod.rating.StructureExport.doorFacing(in.snapshot(), door.x(),
					door.y(), door.z());
			s.appraisalPlans.add(new ifybi.mod.rating.AppraisalPlan(plot.id(), houseBox, door,
					facing, geo.hash()));
		}
	}

	// ---- 4. Inspections --------------------------------------------------

	private static void inspect(Request in, State s) {
		Config cfg = in.cfg();
		boolean changed = in.snapshot().changeHash() != in.lastChangeHash();
		double spotChance = changed
				? cfg.d("inspector.spotCheck.chanceWhenChanged")
				: cfg.d("inspector.spotCheck.chance");

		for (Plot plot : List.copyOf(s.town.plots().values())) {
			Pos door = in.entryDoors().get(plot.id());
			if (door == null) {
				continue;
			}
			boolean asked = in.requested().contains(plot.id());
			boolean spot = plot.certified() && in.dice().chance(spotChance);
			if (!asked && !spot) {
				continue;
			}
			s.inspected.add(plot.id());
			if (plot.isHouse()) {
				inspectHouse(in, s, plot, door, asked);
			} else if (plot.kind() == PlotKind.MINE) {
				inspectMine(in, s, plot, door, asked);
			} else if (plot.job() != null) {
				inspectWorkplace(in, s, plot, door, asked);
			}
		}
	}

	private static void inspectHouse(Request in, State s, Plot plot, Pos door, boolean asked) {
		Config cfg = in.cfg();
		int today = in.today();
		HouseCheck check = HouseRules.checkFromDoor(cfg, in.snapshot(), door);
		s.beds.put(plot.id(), check.beds());

		if (!check.pass()) {
			s.plotReports.put(plot.id(), new PlotReport(plot.id(), false, 0, check.capacity(),
					null, null, check.faults(), today));
			if (asked) {
				s.reports.put(plot.id(),
						InspectionRules.report(cfg, s.town.tier(), check, today));
			}
			auditInspect(s, plot.id(), "house", false, 0, null, null, check.capacity(),
					check.faults(), null, asked);
			failed(cfg, s, plot, check.faults(), today);
			return;
		}
		Certification cert = InspectionRules.certify(cfg, s.town.tier(), check, today);
		int grade = cert.grade();
		Plot out = plot.withCertification(cert).withNotice(null);
		if (plot.appraisal() == null) {
			out = out.withAppraisal(AgentRules.bookOnCertification(cfg, today));
		}
		Box houseBox = houseBoundingBox(check);
		if (houseBox != null) {
			long hash = ifybi.mod.rating.StructureExport.blockHash(in.snapshot(), houseBox);
			s.houseBoxes.put(plot.id(), new HouseGeometry(houseBox, hash));
		}
		if (out.lease() != null) {
			Range effective = RentRules.effectiveRange(cfg, s.town.rentTier(), grade,
					appealOf(cfg, out));
			out = out.withLease(MarketRules.clampToRange(out.lease(), effective));
		}
		s.town = s.town.withPlot(out);
		s.plotReports.put(plot.id(), new PlotReport(plot.id(), true, grade, cert.capacity(),
				cert.rentRange(), cert.wageRange(), check.notes(), today));
		auditInspect(s, plot.id(), "house", true, grade, cert.buildingGrade(), cert.areaGrade(),
				cert.capacity(), check.notes(), cert.rentRange(), asked);
		if (asked) {
			s.reports.put(plot.id(), InspectionRules.report(cfg, s.town.tier(), check, today));
		}
	}

	/**
	 * One {@code [inspect]} line: plot, kind, pass or fail, Grade (building and
	 * area where they exist), capacity, every fault, the rent or wage range,
	 * and whether this was a requested inspection or a spot check
	 * (docs/07-testing.md, "Audit trail").
	 */
	private static void auditInspect(State s, UUID plotId, String kind, boolean pass, int grade,
			Integer buildingGrade, Integer areaGrade, int capacity, List<String> faults,
			Range rentOrWage, boolean requested) {
		StringBuilder t = new StringBuilder();
		t.append(shortId(plotId)).append(' ').append(kind).append(' ').append(pass ? "pass" : "fail");
		if (pass) {
			t.append(" grade=").append(grade);
			if (buildingGrade != null && areaGrade != null) {
				t.append(" (building=").append(buildingGrade).append(" area=").append(areaGrade)
						.append(')');
			}
			t.append(" capacity=").append(capacity);
			if (rentOrWage != null) {
				t.append(" range=").append(fmt(rentOrWage.min())).append('-')
						.append(fmt(rentOrWage.max()));
			}
		}
		if (!faults.isEmpty()) {
			t.append(" faults=").append(String.join("; ", faults));
		}
		t.append(' ').append(requested ? "(requested)" : "(spot check)");
		s.audit.add(new AuditEvent("inspect", t.toString()));
	}

	private static String shortId(UUID id) {
		String text = id.toString();
		return text.substring(0, Math.min(8, text.length()));
	}

	private static String fmt(double v) {
		return String.format(java.util.Locale.ROOT, "%.2f", v);
	}

	/**
	 * A stand-in for a House's "Building bounding box", which nothing in
	 * {@code rules} keeps (ADR-0005: {@code Certification} carries a Grade,
	 * not geometry; the House checklist's own {@code enclosure} is walkable
	 * floor space, not a building envelope). Decision (docs/m4/world-notes.md):
	 * the bounding box over every enclosure cell, entry door and bed, grown
	 * one block down for the floor under the walkable space and {@link
	 * #HOUSE_ROOF_MARGIN} blocks up for headroom and a roof — an
	 * approximation, since the checklist tracks where a player can stand, not
	 * where the walls and roof actually are. Null when the check found no
	 * enclosure at all (should not happen on a pass, but is not assumed).
	 */
	private static Box houseBoundingBox(HouseCheck check) {
		List<Pos> all = new ArrayList<>(check.enclosure());
		all.addAll(check.entryDoors());
		all.addAll(check.beds());
		if (all.isEmpty()) {
			return null;
		}
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (Pos p : all) {
			minX = Math.min(minX, p.x());
			minY = Math.min(minY, p.y());
			minZ = Math.min(minZ, p.z());
			maxX = Math.max(maxX, p.x());
			maxY = Math.max(maxY, p.y());
			maxZ = Math.max(maxZ, p.z());
		}
		return new Box(minX, minY - 1, minZ, maxX, maxY + HOUSE_ROOF_MARGIN, maxZ);
	}

	/**
	 * The Workplace checklist (03, "Workplace"): the building on the House rows
	 * with the anchor in the bed's place, the work area on its own count, and the
	 * Grade the lower of the two.
	 */
	private static void inspectWorkplace(Request in, State s, Plot plot, Pos door,
			boolean asked) {
		Config cfg = in.cfg();
		int today = in.today();
		JobKind job = plot.job();
		WorkplaceCheck check = Workplaces.check(cfg, in.snapshot(), door, job);
		if (check.anchor() != null) {
			s.workstations.put(plot.id(), check.anchor());
		}
		if (!check.pass()) {
			// A check that failed before it found an area has no count to
			// report; one that failed *on* the count has it, and the Plot
			// screen says how far short it came.
			s.plotReports.put(plot.id(), new PlotReport(plot.id(), false, 0, 0, null, null,
					check.faults(), today,
					check.areaCells().isEmpty() ? null : check.count()));
			if (asked) {
				s.reports.put(plot.id(), InspectionRules.workplaceReport(job, check));
			}
			auditInspect(s, plot.id(), workplaceKind(job), false, 0, null, null, 0, check.faults(),
					null, asked);
			failed(cfg, s, plot, check.faults(), today);
			return;
		}
		Certification cert = InspectionRules.certifyWorkplace(check, today);
		Plot out;
		if (job.worldPaid()) {
			out = plot.withCertification(cert).withNotice(null);
		} else {
			// A School's Teachers are owner-paid, so the Inspector sets a wage
			// range and the owner prices inside it (04, "Requested inspections";
			// 13, "Wage range"). A newly certified School starts at the floor.
			Range wages = WageRules.schoolRange(cfg, s.town.tier(), check.grade());
			cert = cert.withGrade(check.grade(), null, wages, today);
			double wage = plot.wage() == null ? wages.min() : wages.clamp(plot.wage());
			out = plot.withCertification(cert).withNotice(null).withWage(wage);
		}
		s.town = s.town.withPlot(out);
		s.plotReports.put(plot.id(), new PlotReport(plot.id(), true, check.grade(),
				check.capacity(), null, cert.wageRange(), check.notes(), today, check.count()));
		auditInspect(s, plot.id(), workplaceKind(job), true, check.grade(), cert.buildingGrade(),
				cert.areaGrade(), check.capacity(), check.notes(), cert.wageRange(), asked);
		if (asked) {
			s.reports.put(plot.id(), InspectionRules.workplaceReport(job, check));
		}
	}

	/** {@code "school"} or {@code "workplace:<job>"}, for the {@code [inspect]} line's kind. */
	private static String workplaceKind(JobKind job) {
		return job == JobKind.TEACHER ? "school" : "workplace:" + job.name().toLowerCase(java.util.Locale.ROOT);
	}

	/**
	 * The Ore Mine checklist (13, "Inspection and Grade"), then the survey
	 * (13, "The survey"; 15, "The survey") that is the owner's only guide to
	 * whether the shaft is deep enough. A spot check is exactly a second call
	 * here, which is what "spot checks re-survey" means.
	 */
	private static void inspectMine(Request in, State s, Plot plot, Pos anchor, boolean asked) {
		Config cfg = in.cfg();
		int today = in.today();
		Product product = plot.product();
		MineCheck check = ifybi.mod.world.Mines.check(cfg, in.snapshot(), anchor);
		if (check.outputChest() != null || check.suppliesChest() != null) {
			s.mineChests.put(plot.id(), new MineChests(check.outputChest(), check.suppliesChest()));
		}
		if (!check.pass()) {
			s.plotReports.put(plot.id(), new PlotReport(plot.id(), false, 0, 0, null, null,
					check.faults(), today));
			if (asked) {
				s.reports.put(plot.id(), InspectionRules.mineReport(cfg, product, check,
						SurveyRules.Survey.empty()));
			}
			auditInspect(s, plot.id(), "mine:" + product.key(), false, 0, null, null, 0,
					check.faults(), null, asked);
			failed(cfg, s, plot, check.faults(), today);
			return;
		}
		// The field reader is null only for a caller that skips mines entirely
		// (a rules test, or a dawn built without one); a mine that never gets
		// a real survey simply never certifies.
		if (in.fieldReader() == null) {
			return;
		}
		Certification cert = InspectionRules.certifyMine(cfg, check, product, s.town.tier(), today);
		Range wages = cert.wageRange();
		OreMine existing = plot.mine();
		Set<Long> sweptElsewhere = sweptByOtherMines(s.town, plot.id());
		// The shaft's own bottom column is not part of MineCheck's contract
		// (it reports counts, not positions); the sign's own column, right
		// beside the shaft mouth, is the field's stand-in origin for "nearest
		// columns first" (decision recorded in docs/m3/world-notes.md).
		Column shaftColumn = anchor.column();
		SurveyRules.Survey survey = SurveyRules.survey(cfg, in.dice(), in.fieldReader(),
				s.town.claim(), shaftColumn, product, check.depthLine(), sweptElsewhere);
		double wage = existing == null ? wages.min() : wages.clamp(existing.wage());
		OreMine mine = ifybi.mod.world.Mines.certify(existing, wage, check.depthLine(), survey);
		Plot out = plot.withCertification(cert).withNotice(null).withMine(mine);
		s.town = s.town.withPlot(out);
		s.plotReports.put(plot.id(), new PlotReport(plot.id(), true, cert.grade(),
				cert.capacity(), null, wages, check.faults(), today));
		auditInspect(s, plot.id(), "mine:" + product.key(), true, cert.grade(),
				cert.buildingGrade(), cert.areaGrade(), cert.capacity(), check.faults(), wages,
				asked);
		if (asked) {
			s.reports.put(plot.id(), InspectionRules.mineReport(cfg, product, check, survey));
		}
	}

	/**
	 * Every column another mine in this town has already swept, at whatever
	 * band — once a column is swept it is not worked twice, by any mine (13,
	 * "The field": "each column belongs to the nearest shaft").
	 */
	private static Set<Long> sweptByOtherMines(Town town, UUID excludePlotId) {
		Set<Long> out = new LinkedHashSet<>();
		for (Plot p : town.minePlots()) {
			if (p.id().equals(excludePlotId) || p.mine() == null) {
				continue;
			}
			out.addAll(p.mine().swept());
		}
		return out;
	}

	/**
	 * docs/mechanics/04, "Spot checks": a failure posts a notice with the faults
	 * and three days of grace; a failure at the end of grace revokes the
	 * Certification, which ends a House's Lease and makes a Workplace's workers
	 * unemployed.
	 */
	private static void failed(Config cfg, State s, Plot plot, List<String> faultList,
			int today) {
		String faults = String.join("; ", faultList);
		if (!plot.certified()) {
			s.town = s.town.withPlot(plot);
			return;
		}
		Notice standing = plot.notice();
		if (standing != null && !standing.active(today)) {
			s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.SPOT_CHECK_FAILED,
					"Certification revoked: " + faults));
			s.town = s.town.withPlot(plot.withCertification(null).withNotice(null));
			return;
		}
		if (standing != null) {
			s.town = s.town.withPlot(plot);
			return;
		}
		Notice notice = new Notice(NoticeKind.SPOT_CHECK_FAILED, plot.id(), faults, today,
				today + cfg.i("inspector.spotCheck.graceDays"));
		s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.SPOT_CHECK_FAILED, faults));
		s.town = s.town.withPlot(plot.withNotice(notice).withCertification(
				plot.certification().withFaults(faultList))).withNotice(notice);
	}

	// ---- 5. The Agent ----------------------------------------------------

	private static void agent(Request in, State s, int today) {
		Config cfg = in.cfg();
		int neutral = cfg.i("agent.appeal.neutral");
		for (Plot plot : List.copyOf(s.town.plots().values())) {
			if (!plot.isHouse() || plot.appraisal() == null
					|| !AgentRules.visitDue(plot.appraisal(), today)) {
				continue;
			}
			// A pending AppraisalResult only completes the visit when its
			// blockHash still matches the House's current one (unlike a
			// Review, a stale Appraisal is not accepted — 14, "The first
			// visit": the Agent judges the House as it is on the booked
			// dawn); otherwise today's neutral behaviour holds, exactly as
			// before M4.
			ifybi.rules.rating.AppraisalResult result = in.appraisals().get(plot.id());
			HouseGeometry geo = s.houseBoxes.get(plot.id());
			if (geo == null) {
				geo = in.houseBoxes().get(plot.id());
			}
			boolean pending = in.appraisalJobPending().contains(plot.id());
			String jobId = in.appraisalJobIds().get(plot.id());
			int appealBefore = plot.appraisal().appealOrNeutral(neutral);
			double rentMaxBefore = RentRules.effectiveRange(cfg, s.town.rentTier(), plot.grade(),
					appealBefore).max();
			// An Appraisal that is merely *late* is not the same thing as no
			// rating service. 08 handles a late Review by marking it partial
			// and holding beauty; 14 has no word for a late Appraisal, and
			// posting Appeal 50 with no advice — which is exactly right when
			// there is no service to wait for — freezes the House at neutral
			// for the whole of agent.reappraisalDays when there is one and its
			// answer is one dawn behind. So the Agent waits while a job for
			// this House is actually outstanding, for at most
			// rating.leadDays dawns past the booking, and then posts neutral
			// as before rather than leaving the House booked for ever
			// (M4 integration, seam 6: two of twenty Houses in the ten rated
			// towns were frozen at Appeal 50 with their judgement sitting in
			// the service's own cache).
			if (result == null && pending
					&& today - plot.appraisal().bookedFor() <= cfg.i("rating.leadDays")) {
				auditAgent(s, plot, "late-waiting", appealBefore, appealBefore, rentMaxBefore,
						rentMaxBefore, plot.appraisal().advice(), jobId);
				continue;
			}
			Appraisal appraised;
			String outcome;
			if (result != null && geo != null && result.blockHash() == geo.hash()) {
				appraised = AgentRules.appraise(cfg, plot.appraisal(), result, today);
				s.appraisalsConsumed.add(plot.id());
				outcome = "appraised";
			} else {
				if (result != null && geo != null) {
					LOG.warn("{}: the Appraisal for {} judged block hash {}, but the House reads "
									+ "{} today; posting the neutral Appeal (14, \"The first visit\")",
							s.town.name(), plot.id(), result.blockHash(), geo.hash());
					outcome = "stale-neutral";
				} else if (pending) {
					outcome = "late-neutral";
				} else {
					outcome = "no-service-neutral";
				}
				appraised = AgentRules.appraise(cfg, plot.appraisal(), neutral, today, "");
			}
			int appealAfter = appraised.appealOrNeutral(neutral);
			double rentMaxAfter = RentRules.effectiveRange(cfg, s.town.rentTier(), plot.grade(),
					appealAfter).max();
			auditAgent(s, plot, outcome, appealBefore, appealAfter, rentMaxBefore, rentMaxAfter,
					appraised.advice(), jobId);
			Plot out = plot.withAppraisal(appraised);
			if (out.lease() != null) {
				Range range = RentRules.effectiveRange(cfg, s.town.rentTier(), out.grade(),
						appraised.appealOrNeutral(neutral));
				out = out.withLease(MarketRules.clampToRange(out.lease(), range));
			}
			s.town = s.town.withPlot(out);
		}
	}

	/**
	 * One {@code [agent]} line: plot, booked day, the outcome kind, Appeal and
	 * rent maximum before and after, the advice sentence, and the
	 * rating-service job id, when there is one (docs/07-testing.md, "Audit
	 * trail").
	 */
	private static void auditAgent(State s, Plot plot, String outcome, int appealBefore,
			int appealAfter, double rentMaxBefore, double rentMaxAfter, String advice, String jobId) {
		StringBuilder t = new StringBuilder();
		t.append(shortId(plot.id())).append(" booked=").append(plot.appraisal().bookedFor())
				.append(' ').append(outcome)
				.append(" appeal=").append(appealBefore).append("->").append(appealAfter)
				.append(" rentMax=").append(fmt(rentMaxBefore)).append("->").append(fmt(rentMaxAfter));
		if (advice != null && !advice.isBlank()) {
			t.append(" advice=\"").append(advice).append('"');
		}
		if (jobId != null) {
			t.append(" job=").append(jobId);
		}
		s.audit.add(new AuditEvent("agent", t.toString()));
	}

	// ---- 6. Needs --------------------------------------------------------

	private static void needs(Request in, State s, List<Column> structures, List<Column> roads,
			BorderCheck border) {
		Config cfg = in.cfg();
		int today = in.today();
		Safety.Measure safety = Safety.measure(cfg, in.snapshot(), in.hall(), structures, roads,
				in.hostileMobs(), !border.sealed(), border.leak(), in.incidentPenalty());
		s.safety = safety;
		s.town = s.town.withNeeds(s.town.needs()
				.withSafety(safety.score(), cfg.i("needs.history.days"))
				.withShelter(NeedsRules.shelter(s.town, today))
				.withGranary(in.granaryPoints()));

		// The town eats. Households are fed in order of arrival, so an underfed
		// town loses its newest people first (07, "Provisions").
		NeedsRules.Feeding fed = NeedsRules.feed(cfg, s.town);
		s.granaryEaten = in.granaryPoints() - fed.town().needs().granaryHungerPoints();
		s.town = fed.town();
		for (UUID household : fed.starvedHouseholds()) {
			leave(s, household, today, "hunger");
		}
		if (NeedsRules.provisionsDays(cfg, s.town) <= 0 && s.town.residentCount() > 0) {
			s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.GRANARY_EMPTY,
					"The Granary is empty; the hunger clock is running"));
		}

		// "No arrivals; 10% of Residents leave each dawn" under red Safety, and
		// they go from the least-lit House first (07, "Safety").
		if (NeedsRules.safetyLevel(cfg, safety.score()) == NeedLevel.RED) {
			exodus(in, s, today);
		}
		s.town = s.town.withScore(ScoreRules.compute(cfg, s.town));
	}

	/**
	 * The red-Safety exodus. "Residents who leave under red Safety go from the
	 * least-lit House first, so the Notice Board can name the problem" (07).
	 * Least-lit is read as the block light at the House's own entry door, which
	 * is the one number the dawn has for every House whether or not it was
	 * inspected today; see docs/m1b/world-notes.md.
	 */
	private static void exodus(Request in, State s, int today) {
		int leaving = (int) Math.ceil(s.town.residentCount()
				* NeedsRules.redSafetyExodusShare(in.cfg()));
		if (leaving <= 0) {
			return;
		}
		List<Household> households = new ArrayList<>(s.town.households().values());
		households.sort(Comparator.comparingInt(h -> {
			Pos door = in.entryDoors().get(h.lease());
			return door == null ? 15 : in.snapshot().blockLight(door.up());
		}));
		int gone = 0;
		for (Household household : households) {
			if (gone >= leaving) {
				break;
			}
			gone += household.size();
			leave(s, household.id(), today, "unsafe");
		}
	}

	// ---- 7. Jobs and School places ---------------------------------------

	/**
	 * "On arrival, and each dawn while unemployed, a Household's worker takes a
	 * Job at a certified Workplace that has free capacity and is road-connected
	 * to its Lease, preferring the highest attraction" (06, "Jobs").
	 */
	private static void assignJobs(Config cfg, State s, int today) {
		// A Workplace whose Certification was revoked makes its workers
		// unemployed the same dawn (04, 06).
		for (Resident r : List.copyOf(s.town.residents().values())) {
			if (!r.isWorker() || r.workplace() == null) {
				continue;
			}
			Plot at = s.town.plots().get(r.workplace());
			if (at == null || !at.certified() || !at.connected()) {
				s.town = s.town.withResident(r.unemployed());
			}
		}
		for (Resident r : List.copyOf(s.town.residents().values())) {
			if (!r.isWorker() || r.employed()) {
				continue;
			}
			Plot best = bestWorkplace(cfg, s.town, today, connectedHouse(s.town, r));
			if (best != null) {
				s.town = s.town.withResident(r.withJob(best.id(), best.job(), today));
			}
		}
	}

	/** A worker whose own House is off the road graph can reach no Job (03, 06). */
	private static boolean connectedHouse(Town town, Resident r) {
		Plot house = town.plots().get(r.lease());
		return house == null || house.connected();
	}

	/** The free, certified, connected Workplace with the highest attraction (06). */
	static Plot bestWorkplace(Config cfg, Town town, int today, boolean reachable) {
		if (!reachable) {
			return null;
		}
		Map<UUID, Integer> taken = occupancy(town);
		List<Plot> candidates = new ArrayList<>(town.plots().values());
		candidates.sort(Comparator.comparing(p -> p.id().toString()));
		Plot best = null;
		double bestAttraction = -1;
		for (Plot p : candidates) {
			if (!p.employs() || !p.operating(today) || !p.connected() || p.job() == null
					|| !JobRules.unlocked(cfg, p.job(), town.tier())
					|| taken.getOrDefault(p.id(), 0) >= p.capacity()) {
				continue;
			}
			double a = JobRules.attraction(cfg, p);
			if (a > bestAttraction) {
				bestAttraction = a;
				best = p;
			}
		}
		return best;
	}

	private static Map<UUID, Integer> occupancy(Town town) {
		Map<UUID, Integer> taken = new LinkedHashMap<>();
		for (Resident r : town.residents().values()) {
			if (r.workplace() != null && !r.isChild()) {
				taken.merge(r.workplace(), 1, Integer::sum);
			}
		}
		return taken;
	}

	/**
	 * A child holds a place at a staffed School; "a School with no Teacher on
	 * staff has no places, and its children's Households start the seven-day
	 * clock" (06).
	 */
	private static void assignSchoolPlaces(Config cfg, State s) {
		Map<UUID, Integer> teachers = new LinkedHashMap<>();
		for (Resident r : s.town.residents().values()) {
			if (r.job() == JobKind.TEACHER && r.workplace() != null) {
				teachers.merge(r.workplace(), 1, Integer::sum);
			}
		}
		List<Plot> schools = new ArrayList<>();
		int places = 0;
		for (Plot p : s.town.plots().values()) {
			if (p.isSchool() && p.certified() && p.connected()
					&& teachers.containsKey(p.id())) {
				schools.add(p);
				places += teachers.get(p.id()) * cfg.i("school.classSize");
			}
		}
		UUID anySchool = schools.isEmpty() ? null : schools.get(0).id();
		int used = 0;
		for (Resident r : List.copyOf(s.town.residents().values())) {
			if (!r.isChild()) {
				continue;
			}
			if (anySchool != null && used < places) {
				used++;
				s.town = s.town.withResident(r.withJob(anySchool, null, r.jobSince()));
			} else {
				s.town = s.town.withResident(r.unemployed());
			}
		}
	}

	// ---- 7.5. The weekly re-evaluation -------------------------------------

	/**
	 * "Workers re-evaluate weekly: a mine paying 25% better attraction takes
	 * them, with a two-week cooldown" (13, "How workers choose") — the same
	 * mechanism for a mine, a School, or any world-paid Job, which M1b left
	 * unwritten in the world half ({@code JobRules.mayReevaluate}, {@code
	 * JobRules.worthSwitching} already exist in the rules; nothing here
	 * called them). A wage is not a Term (13), so this has no lease to wait
	 * out, only {@link Resident#moveCooldownUntil}.
	 */
	private static void reevaluateJobs(Config cfg, State s, int today) {
		for (Resident r : List.copyOf(s.town.residents().values())) {
			if (!r.isWorker() || !r.employed() || today < r.moveCooldownUntil()
					|| !JobRules.mayReevaluate(cfg, r.jobSince(), today)) {
				continue;
			}
			Plot current = s.town.plots().get(r.workplace());
			if (current == null) {
				continue;
			}
			Plot best = bestWorkplace(cfg, s.town, today, connectedHouse(s.town, r));
			if (best == null || best.id().equals(current.id())) {
				continue;
			}
			double currentAttraction = JobRules.attraction(cfg, current);
			double offered = JobRules.attraction(cfg, best);
			if (!JobRules.worthSwitching(cfg, currentAttraction, offered)) {
				continue;
			}
			s.town = s.town.withResident(r.withJob(best.id(), best.job(), today)
					.withMoveCooldownUntil(today + JobRules.switchCooldownDays(cfg)));
		}
	}

	// ---- 8. Settlement and payroll ---------------------------------------

	private static void settle(Request in, State s, int today) {
		Config cfg = in.cfg();
		// What each Job's tenants pay, so goods settlement can draw from the
		// right lists (12, "Settlement modes"; 06, "The mark table").
		for (Plot p : s.town.housePlots()) {
			Lease lease = p.lease();
			if (lease == null || !lease.held()) {
				continue;
			}
			Household h = s.town.households().get(lease.household());
			Resident worker = h == null ? null : s.town.residents().get(h.worker());
			if (worker == null || worker.job() == null || worker.job().feedsGranary()) {
				continue;
			}
			s.goodsByJob.merge(worker.job(), lease.price(), Double::sum);
		}

		EconomyRules.Settlement settlement =
				EconomyRules.settleRent(cfg, s.town, today, in.treasuryRoomUnits());
		s.town = settlement.town();
		s.effects.addAll(settlement.effects());

		// "After rent is credited, payroll for Mine workers and Teachers is
		// charged" (12, "Settlement modes").
		EconomyRules.Payroll payroll = EconomyRules.payroll(cfg, s.town, today);
		s.town = payroll.town();
		s.effects.addAll(payroll.effects());
	}

	// ---- 8.5. The field sweep ----------------------------------------------

	/**
	 * "After rent is credited... payroll is charged" (12); this is what
	 * follows it — every certified, staffed, un-halted mine sweeps its own
	 * band, delivers what it found, and enqueues the ore it swept to become
	 * plain rock the next time its chunk loads (13, "The field"). An
	 * exhausted mine still pays; payroll already ran above regardless of
	 * {@code halted}, so nothing here needs to know it did.
	 */
	private static void sweepMines(Request in, State s, int today) {
		if (in.fieldReader() == null) {
			return;
		}
		Config cfg = in.cfg();
		Map<UUID, Integer> staff = occupancy(s.town);
		for (Plot plot : List.copyOf(s.town.minePlots())) {
			if (!plot.certified() || plot.mine() == null || plot.mine().halted() != null) {
				continue;
			}
			int workers = staff.getOrDefault(plot.id(), 0);
			if (workers <= 0) {
				continue;
			}
			Pos anchor = in.entryDoors().get(plot.id());
			if (anchor == null) {
				continue;
			}
			Set<Long> sweptElsewhere = sweptByOtherMines(s.town, plot.id());
			FieldRules.SweepResult result = FieldRules.sweep(cfg, in.fieldReader(),
					s.town.claim(), anchor.column(), plot.mine(), plot.product(), s.town.tier(),
					plot.grade(), workers, sweptElsewhere, today);
			s.town = s.town.withPlot(plot.withMine(result.mine()));
			if (result.itemsDelivered() > 0) {
				s.effects.add(new Effect.DeliverProduct(s.town.id(), plot.id(),
						plot.product().key(), (int) result.itemsDelivered()));
			}
			if (!result.swaps().isEmpty()) {
				// A single dawn's sweep can find both a product's regular and
				// deepslate ore in the same band, each swapped to its own
				// target (Effect.SwapBlocks's own javadoc).
				ifybi.mod.world.Mines.Grouped grouped =
						ifybi.mod.world.Mines.groupSwaps(in.fieldReader(), result.swaps());
				if (!grouped.toStone().isEmpty()) {
					s.effects.add(new Effect.SwapBlocks(s.town.id(), grouped.toStone(),
							"minecraft:stone"));
				}
				if (!grouped.toDeepslate().isEmpty()) {
					s.effects.add(new Effect.SwapBlocks(s.town.id(), grouped.toDeepslate(),
							"minecraft:deepslate"));
				}
			}
			if (result.exhausted()) {
				s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.GROWTH_HALTED,
						"The mine at " + anchor.x() + ", " + anchor.y() + ", " + anchor.z()
								+ " is worked out; extend the shaft to a new depth"));
			}
		}
	}

	// ---- 9. Renewals and arrivals ----------------------------------------

	/** Every open Lease this town offers, as the server-wide market sees it (05). */
	private static List<Listing> localPool(Config cfg, Town town, int today) {
		List<Listing> out = new ArrayList<>();
		double desirability = ArrivalRules.desirability(cfg, town);
		Plot workplace = bestWorkplace(cfg, town, today, true);
		double income = workplace == null ? 0 : JobRules.incomeAt(cfg, workplace);
		boolean schoolPlace = HouseholdRules.freeSchoolPlaces(cfg, town) > 0;
		for (Plot p : town.housePlots()) {
			Lease lease = p.lease();
			if (lease == null || lease.held() || !p.operating(today)
					|| !AgentRules.canTakeHousehold(p)) {
				continue;
			}
			out.add(new Listing(town.id(), p.id(), town.tier(), p.grade(), appealOf(cfg, p),
					lease.price(), p.capacity(), schoolPlace, desirability, income));
		}
		return out;
	}

	/** The whole server's open Leases, filtered to towns with room for this shape. */
	private static List<Listing> pool(Request in, State s, HouseholdShape shape, int today) {
		List<Listing> all = new ArrayList<>(localPool(in.cfg(), s.town, today));
		all.addAll(in.openElsewhere());
		List<Listing> out = new ArrayList<>();
		for (Listing l : all) {
			int room = l.townId().equals(s.town.id())
					? ArrivalRules.residentHeadroom(in.cfg(), s.town)
					: in.headroom().getOrDefault(l.townId(), 0);
			if (room >= shape.members()) {
				out.add(l);
			}
		}
		return out;
	}

	private static void renewals(Request in, State s, int today) {
		Config cfg = in.cfg();
		for (Plot plot : List.copyOf(s.town.plots().values())) {
			Lease lease = plot.lease();
			if (lease == null || !MarketRules.renewalDue(lease, today)) {
				continue;
			}
			Household household = s.town.households().get(lease.household());
			if (household == null) {
				continue;
			}
			// "The Lease's price becomes whatever the owner has queued" (05).
			Range range = RentRules.effectiveRange(cfg, s.town.rentTier(), plot.grade(),
					appealOf(cfg, plot));
			double price = MarketRules.renewalPrice(cfg, lease, range);
			s.town = s.town.withPlot(plot.withLease(
					lease.withPrice(price).withQueuedPrice(null)));

			Resident worker = s.town.residents().get(household.worker());
			double income = worker == null || worker.workplace() == null ? 0
					: JobRules.incomeAt(cfg, s.town.plots().get(worker.workplace()));
			Listing current = new Listing(s.town.id(), plot.id(), s.town.tier(), plot.grade(),
					appealOf(cfg, plot), price, plot.capacity(),
					HouseholdRules.freeSchoolPlaces(cfg, s.town) > 0,
					ArrivalRules.desirability(cfg, s.town), income);

			// A Household moving inside its own town frees its own beds, so its
			// town's cap must not block it.
			List<Listing> options = new ArrayList<>();
			for (Listing l : pool(in, s, household.shape(), today)) {
				if (!l.plotId().equals(plot.id())) {
					options.add(l);
				}
			}
			MarketRules.Renewal decision =
					MarketRules.renew(cfg, in.dice(), current, options, household.shape());
			switch (decision.kind()) {
				case STAY -> signAgain(cfg, s, plot.id(), household.id(), today);
				case MOVE -> {
					Listing target = decision.target();
					if (target.townId().equals(s.town.id())) {
						moveWithinTown(cfg, s, household, target, today);
					} else {
						vacate(s, household, today);
						s.relocations.add(new Relocation(household.id(), household.shape(),
								household.arrivedOn(), target.townId(), target.plotId()));
					}
				}
				case LEAVE -> leave(s, household.id(), today, "priced out at renewal");
				default -> {
				}
			}
		}
	}

	private static void signAgain(Config cfg, State s, UUID plotId, UUID household, int today) {
		Plot now = s.town.plots().get(plotId);
		if (now != null && now.lease() != null) {
			s.town = s.town.withPlot(now.withLease(
					now.lease().signedBy(household, MarketRules.termEnd(cfg, today))));
		}
	}

	private static void moveWithinTown(Config cfg, State s, Household household, Listing target,
			int today) {
		Plot from = s.town.plots().get(household.lease());
		Plot to = s.town.plots().get(target.plotId());
		if (to == null || to.lease() == null) {
			signAgain(cfg, s, household.lease(), household.id(), today);
			return;
		}
		if (from != null && from.lease() != null) {
			s.town = s.town.withPlot(from.withLease(from.lease().vacated(today)));
		}
		Map<UUID, Household> households = new LinkedHashMap<>(s.town.households());
		households.put(household.id(), household.withLease(to.id()));
		Map<UUID, Resident> residents = new LinkedHashMap<>(s.town.residents());
		for (UUID member : household.members()) {
			Resident r = residents.get(member);
			if (r != null) {
				residents.put(member, r.withLease(to.id()));
			}
		}
		s.town = s.town.withHouseholds(households).withResidents(residents)
				.withPlot(to.withLease(to.lease().signedBy(household.id(),
						MarketRules.termEnd(cfg, today))));
	}

	/** Empty a Lease and drop the Household's record; the Puppets follow it out. */
	private static void vacate(State s, Household household, int today) {
		Map<UUID, Household> households = new LinkedHashMap<>(s.town.households());
		households.remove(household.id());
		Map<UUID, Resident> residents = new LinkedHashMap<>(s.town.residents());
		for (UUID member : household.members()) {
			residents.remove(member);
			s.effects.add(new Effect.RemovePuppet(s.town.id(), member));
		}
		Town out = s.town.withHouseholds(households).withResidents(residents);
		Plot plot = s.town.plots().get(household.lease());
		if (plot != null && plot.lease() != null) {
			out = out.withPlot(plot.withLease(plot.lease().vacated(today)));
		}
		s.town = out;
	}

	/** The dawn's own call: {@code wanted} from {@link ArrivalRules#arrivals}. */
	private static void arrivals(Request in, State s, int today) {
		arrivalsStep(in, s, today, ArrivalRules.arrivals(in.cfg(), in.dice(), s.town));
	}

	/**
	 * Why {@code /ifybi debug arrive [n]} (docs/07-testing.md, "Debug
	 * commands") stopped before {@code n} Households arrived. {@link #NONE}
	 * when it reached {@code n}.
	 */
	public enum ArriveStop {
		NONE, NO_LEASE, NO_JOB
	}

	/** One call's worth of {@link #arrivalsStep}, private to it and {@link #arriveNow}. */
	private record StepOutcome(int arrived, ArriveStop stop) {
	}

	/**
	 * The arrival step for {@code wanted} Households — drawing a shape from
	 * {@code households.mix} restricted to what the town can house today,
	 * choosing an open Lease across the whole server's market, creating the
	 * Household and Residents, signing the Term. {@link #arrivals} (the
	 * dawn's own call) and {@link #arriveNow} (the debug command's) both
	 * funnel through this; the only difference between them is where
	 * {@code wanted} came from.
	 */
	private static StepOutcome arrivalsStep(Request in, State s, int today, int wanted) {
		Config cfg = in.cfg();
		int arrived = 0;
		for (int i = 0; i < wanted; i++) {
			int largest = 0;
			List<Listing> everything = new ArrayList<>(localPool(cfg, s.town, today));
			everything.addAll(in.openElsewhere());
			for (Listing l : everything) {
				largest = Math.max(largest, l.capacity());
			}
			List<HouseholdShape> allowed = HouseholdRules.shapesHousable(largest,
					HouseholdRules.freeSchoolPlaces(cfg, s.town));
			HouseholdShape shape = HouseholdRules.draw(cfg, in.dice(), allowed);
			if (shape == null) {
				// No open Lease anywhere has room for any shape at all (06).
				return new StepOutcome(arrived, ArriveStop.NO_LEASE);
			}
			List<Listing> candidates = pool(in, s, shape, today);
			var chosen = MarketRules.choose(cfg, in.dice(), candidates, shape);
			if (chosen.isEmpty()) {
				return new StepOutcome(arrived,
						blockedByNoJob(candidates, shape) ? ArriveStop.NO_JOB : ArriveStop.NO_LEASE);
			}
			Listing target = chosen.get();
			if (target.townId().equals(s.town.id())) {
				moveIn(cfg, s, target, shape, today);
				arrived++;
			} else {
				// "The town's arrivals are the ones who chose this town" (06):
				// this one chose someone else's, and the server thread moves it in
				// there.
				s.arrivalsElsewhere.add(new Arrival(target.townId(), target.plotId(), shape));
			}
		}
		return new StepOutcome(arrived, ArriveStop.NONE);
	}

	/**
	 * True when every candidate Lease sized (and, if this shape has children,
	 * schooled) right for {@code shape} was rejected only for having no Job
	 * behind it ({@link Listing#bestJobIncome} 0, so {@code
	 * MarketRules.affordable} refuses any rent above 0) — "no free Job" —
	 * rather than for its own price with a real income behind it — "no open
	 * Lease a Household can afford" ({@code /ifybi debug arrive}'s own two
	 * reasons, docs/07-testing.md).
	 */
	private static boolean blockedByNoJob(List<Listing> candidates, HouseholdShape shape) {
		boolean sizedOk = false;
		for (Listing l : candidates) {
			if (l.capacity() < shape.members()) {
				continue;
			}
			if (shape.children() > 0 && !l.freeSchoolPlace()) {
				continue;
			}
			sizedOk = true;
			if (l.bestJobIncome() > 0) {
				return false;
			}
		}
		return sizedOk;
	}

	/**
	 * @param town       the Town after up to {@code arrived} Households moved
	 *                   in
	 * @param effects    {@link Effect.SpawnPuppet} for each, for the server
	 *                   thread
	 * @param arrivalsElsewhere Households that chose a Lease in another town,
	 *                   for {@code Market.enqueue} — exactly {@link
	 *                   Result#arrivalsElsewhere} would carry them, had this
	 *                   been a whole dawn
	 * @param arrived    Households that arrived in <em>this</em> town; one
	 *                   that chose elsewhere does not count
	 * @param stop       why the step stopped before {@code n} arrived,
	 *                   {@link ArriveStop#NONE} when it did not
	 */
	public record ArriveResult(Town town, List<Effect> effects, List<Arrival> arrivalsElsewhere,
			int arrived, ArriveStop stop) {
	}

	/**
	 * {@code n} Households arrive right now, through the exact code the
	 * dawn's own arrivals phase runs ({@link #arrivalsStep}) — the only
	 * difference from a real dawn is where the expected count came from:
	 * {@link ArrivalRules#arrivals} there, {@code n} itself here. {@code
	 * /ifybi debug arrive [n]} calls this through {@code
	 * DawnLoop.arriveNowBlocking} (docs/07-testing.md, "Debug commands").
	 *
	 * <p>Needs no Snapshot: the arrival step never reads one, only the
	 * Town's own open Leases and the whole server's market
	 * ({@code in.openElsewhere()}/{@code in.headroom()}), so {@code in} can
	 * be built without copying a chunk.
	 *
	 * @param today the town's own day, unmoved — this is not a dawn, so the
	 *              day does not roll
	 */
	public static ArriveResult arriveNow(Request in, int today, int n) {
		State s = new State();
		s.town = in.town();
		StepOutcome outcome = arrivalsStep(in, s, today, n);
		return new ArriveResult(s.town, s.effects, s.arrivalsElsewhere, outcome.arrived(),
				outcome.stop());
	}

	private static void moveIn(Config cfg, State s, Listing target, HouseholdShape shape,
			int today) {
		Plot plot = s.town.plots().get(target.plotId());
		UUID householdId = UUID.randomUUID();
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < shape.members(); i++) {
			ids.add(UUID.randomUUID());
		}
		HouseholdRules.Made made = HouseholdRules.make(shape, householdId, ids, plot.id(), today,
				s.town.name());
		Map<UUID, Household> households = new LinkedHashMap<>(s.town.households());
		households.put(householdId, made.household());
		Map<UUID, Resident> residents = new LinkedHashMap<>(s.town.residents());
		for (Resident r : made.residents()) {
			residents.put(r.id(), r);
			s.effects.add(new Effect.SpawnPuppet(s.town.id(), r.id()));
		}
		s.town = s.town.withHouseholds(households).withResidents(residents)
				.withPlot(plot.withLease(plot.lease().signedBy(householdId,
						MarketRules.termEnd(cfg, today))));
		s.audit.add(new AuditEvent("arrive", shortId(plot.id()) + " household of "
				+ made.household().size() + " member(s) moved in"));
	}

	// ---- 10. Clocks ------------------------------------------------------

	private static void clocks(Request in, State s, int today) {
		Config cfg = in.cfg();

		// A killed Puppet takes its whole Household with it (06).
		for (UUID residentId : in.killed()) {
			Resident r = s.town.residents().get(residentId);
			if (r != null) {
				leave(s, r.household(), today, "killed");
			}
		}

		int leaveAt = JobRules.unemployedLeaveDays(cfg);
		for (Resident r : List.copyOf(s.town.residents().values())) {
			if (!r.isWorker()) {
				continue;
			}
			if (r.employed()) {
				s.town = s.town.withResident(r.withUnemployedDays(0));
				continue;
			}
			Resident out = r.withUnemployedDays(r.unemployedDays() + 1);
			s.town = s.town.withResident(out);
			if (out.unemployedDays() >= leaveAt) {
				leave(s, out.household(), today, "unemployed");
			}
		}

		// The unschooled clock: "at 7 the Household leaves, exactly as an
		// unemployed worker would" (06).
		int unschooledLeave = HouseholdRules.unschooledLeaveDays(cfg);
		Map<UUID, Household> households = new LinkedHashMap<>(s.town.households());
		for (Household h : List.copyOf(households.values())) {
			if (h.children() == 0) {
				households.put(h.id(), h.withUnschooledDays(0));
				continue;
			}
			boolean placed = true;
			for (UUID member : h.members()) {
				Resident r = s.town.residents().get(member);
				if (r != null && r.isChild() && r.workplace() == null) {
					placed = false;
				}
			}
			households.put(h.id(), h.withUnschooledDays(placed ? 0 : h.unschooledDays() + 1));
		}
		s.town = s.town.withHouseholds(households);
		for (Household h : List.copyOf(households.values())) {
			if (h.unschooledDays() >= unschooledLeave) {
				leave(s, h.id(), today, "unschooled");
			}
		}

		// A Household whose House lost its Certification leaves at the next dawn
		// (docs/mechanics/04).
		for (Plot plot : List.copyOf(s.town.plots().values())) {
			Lease lease = plot.lease();
			if (lease == null || !lease.held() || plot.certified()) {
				continue;
			}
			leave(s, lease.household(), today, "certification revoked");
		}
	}

	// ---- 11. Distress, the bell, the notices -----------------------------

	private static void distress(Request in, State s, int today) {
		Config cfg = in.cfg();
		boolean wasInDistress = s.town.inDistress();
		s.town = NeedsRules.advanceDistress(cfg, s.town, today);
		if (s.town.inDistress() && !wasInDistress) {
			s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.NEED_RED,
					"In distress: rents fall to the Hamlet column until every need is yellow"));
		}

		Map<String, NeedLevel> levels = new LinkedHashMap<>();
		levels.put("safety", NeedsRules.safetyLevel(cfg, s.town.needs().safety()));
		levels.put("provisions",
				NeedsRules.provisionsLevel(cfg, NeedsRules.provisionsDays(cfg, s.town)));
		levels.put("shelter", NeedsRules.shelterLevel(cfg, s.town.needs().shelter()));
		s.needLevels.putAll(levels);

		for (Map.Entry<String, NeedLevel> entry : levels.entrySet()) {
			if (entry.getValue() != NeedLevel.GREEN) {
				s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.NEED_RED,
						name(entry.getKey()) + " " + entry.getValue().name().toLowerCase()
								+ ": " + why(entry.getKey(), s)));
			}
		}
	}

	private static String name(String need) {
		return Character.toUpperCase(need.charAt(0)) + need.substring(1);
	}

	private static String why(String need, State s) {
		return switch (need) {
			case "safety" -> s.safety == null || s.safety.worst().isEmpty()
					? "no single term dominates"
					: s.safety.worst();
			case "provisions" -> "the Granary is low";
			default -> "a House is uncertified or under notice";
		};
	}

	// ---- shared ----------------------------------------------------------

	/** Any reason a Resident leaves takes its whole Household with it (06). */
	private static void leave(State s, UUID householdId, int today, String reason) {
		Household household = s.town.households().get(householdId);
		if (household == null) {
			return;
		}
		vacate(s, household, today);
		s.effects.add(new Effect.PostNotice(s.town.id(), NoticeKind.RESIDENT_LEFT,
				household.size() + " resident(s) left: " + reason));
		s.town = s.town.withDeparture(reason, household.size());
	}

	private static int appealOf(Config cfg, Plot plot) {
		int neutral = cfg.i("agent.appeal.neutral");
		return plot.appraisal() == null ? neutral : plot.appraisal().appealOrNeutral(neutral);
	}
}
