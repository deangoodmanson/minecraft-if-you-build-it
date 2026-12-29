package ifybi.mod.ui;

import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Review;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;

/**
 * Everything the screens and the commands need from the world, and nothing
 * else. This is the seam between {@code ifybi.mod.ui} / {@code ifybi.mod.command}
 * and the world integration ({@code ifybi.mod.world}, {@code state},
 * {@code dawn}, {@code reader}, {@code puppet}).
 *
 * <p>The screens never touch saved data, never scan chunks and never run a
 * dawn: they ask this interface a question and render the answer. That kept
 * every screen buildable and testable while the world half was still being
 * written — a fake implementation drove the whole UI on a dev server — and it
 * is still what keeps a screen from knowing what a chunk is.
 *
 * <p>Domain records come from {@code ifybi.rules.domain} (ADR-0005), so a Town
 * and a Plot here are the same records the rules fold over. Only the things the
 * rules deliberately do not model — a Plot's player-facing name and sign
 * position, who is a member and with which role, the banner's colour, the
 * Inspector's last report — are declared as records below.
 *
 * <p>{@code ifybi.mod.integration.WorldTownAccess} is the implementation;
 * {@code Ui.register()} installs it. {@link #get()} throws until it does, which
 * is deliberate: a screen drawn against no world is a screen that lies.
 */
public interface TownAccess {

	// ---- finding a Town, a Plot, a Member -------------------------------

	/** The Town whose Claim the player is standing in. */
	Optional<Town> townAt(ServerLevel level, BlockPos pos);

	/** The Town the player is standing in, else the one they are a member of. */
	Optional<Town> townOf(ServerPlayer player);

	/** By name, for {@code /ifybi town <name> …}. Case-insensitive. */
	Optional<Town> townNamed(String name);

	/** Every Town on the server, for the market and for admin completion. */
	List<Town> towns();

	/** The Plot marked by the sign at this position, if any (02, "Plots and signs"). */
	Optional<PlotRef> plotAtSign(ServerLevel level, BlockPos pos);

	/** True when this block is a Town's Town Hall, which opens the Town screen. */
	boolean isTownHall(ServerLevel level, BlockPos pos);

	/** Every Plot of a Town, in the order the Plot list should show them. */
	List<PlotRef> plots(Town town);

	/** One Plot by id, or by the name a player typed. */
	Optional<PlotRef> plot(Town town, String idOrName);

	/** The base colour of the town's banner; the Claim-entry title uses it (11). */
	DyeColor bannerColour(Town town);

	/**
	 * The Town's current day, which every "in N days" line is relative to.
	 *
	 * <p>Per Town, not per server: "time passes only while a member is online"
	 * (docs/mechanics/12, "Exploits"), so two towns on one server are on
	 * different days and a screen must ask for the one it is drawing.
	 */
	int today(Town town);

	// ---- members ---------------------------------------------------------

	/** Every member with their role, for the Members screen. */
	List<Member> members(Town town);

	/** The player's role, or empty when they are not a member. */
	Optional<MemberRole> roleOf(Town town, UUID player);

	// ---- what an owner does ---------------------------------------------

	/**
	 * Sets or queues the price. {@code marksPerDay} is already inside the
	 * effective range; the caller clamped it, and the implementation clamps
	 * again because a range can move between screen and click (05).
	 */
	Outcome setPrice(ServerPlayer by, Town town, PlotRef plot, double marksPerDay);

	/** Queues the Plot for the next dawn's inspection (02, 04). */
	Outcome requestInspection(ServerPlayer by, Town town, PlotRef plot);

	/** Books the Agent, if {@code agent.reappraisalDays} has passed (14). */
	Outcome requestAppraisal(ServerPlayer by, Town town, PlotRef plot);

	/** Ends a Term early; the Household leaves at the next dawn (05). */
	Outcome evict(ServerPlayer by, Town town, PlotRef plot);

	/** Begins the seven-day dissolution grace (02, "Founding"). */
	Outcome dissolve(ServerPlayer by, Town town);

	Outcome invite(ServerPlayer by, Town town, String playerName);

	Outcome removeMember(ServerPlayer by, Town town, UUID member);

	/** Promote to Owner or demote to Member; Founder only (02). */
	Outcome setRole(ServerPlayer by, Town town, UUID member, MemberRole role);

	Outcome transferFounder(ServerPlayer by, Town town, UUID member);

	// ---- reports ---------------------------------------------------------

	/** The Inspector's last report for a Plot, which the Report screen reopens. */
	Optional<Report> lastReport(Town town, PlotRef plot);

	// ---- the market ------------------------------------------------------

	/** Every open Lease on the server, for the Market screen (05). */
	List<MarketRow> openLeases();


	// ---- M1b: Needs, the Granary and distress (07) -----------------------

	/** The three Needs of [07], in the order the Town screen and the sidebar show them. */
	enum Need {
		SAFETY,
		PROVISIONS,
		SHELTER;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/**
	 * The <em>single largest</em> penalty on one Need, already in words and
	 * already naming where it is: [07], "Monitoring" asks for
	 * "Safety 62: spawnable ground north of the mill."
	 *
	 * <p>Only the world can say which term of the Safety sum is biggest and
	 * where the blocks that produced it are, so the screens ask rather than
	 * compute. A Need with nothing to report has no entry; a Need at green
	 * normally has none.
	 */
	record NeedPenalty(Need need, String text) {
	}

	/**
	 * At most one entry per Need, largest first. The Town screen puts each on
	 * its Need's line, {@code /town status} and the Notice Board print the same
	 * words, and {@link NeedAlerts} repeats the one that just went yellow or red
	 * on the action bar.
	 */
	List<NeedPenalty> needPenalties(Town town);

	// ---- M1b: notices, with the position that caused them -----------------

	/**
	 * A Town's active notices with the block position each is about.
	 *
	 * <p>The rules' {@link ifybi.rules.domain.Notice} carries a Plot id and no
	 * geometry (ADR-0005), and [07] wants the player told <em>where</em>. The
	 * world resolves the Plot, the breach, or the dark road to a position and
	 * writes it as "x, y, z"; an empty string when a notice is about the whole
	 * town.
	 */
	record NoticeLine(String text, String position, int issuedOn) {
	}

	List<NoticeLine> notices(Town town);

	// ---- M1b: Jobs free and School places free (06, 11) -------------------

	/**
	 * What the Town screen shows beside households: "Jobs free" — which, not
	 * beds, is what caps a town ([06], "Arrivals") — and School places.
	 *
	 * @param jobsFree      capacity at operating Workplaces no Resident holds
	 * @param jobsTotal     capacity at operating Workplaces, taken or not
	 * @param placesFree    School places no child holds
	 * @param placesTotal   Teachers on staff times {@code school.classSize}
	 * @param children      children living in the town, schooled or not
	 */
	record Employment(int jobsFree, int jobsTotal, int placesFree, int placesTotal,
			int children) {
	}

	Employment employment(Town town);

	// ---- M1b: the Workplace and School Plot screen (03, 06, 11) -----------

	/**
	 * What the Plot screen shows for a Workplace, over and above the
	 * certification, report and faults every Plot has.
	 *
	 * <p>[03], "Grade and capacity": the Workplace Grade is the <em>lower</em>
	 * of the building grade and the work area grade, and the screen shows all
	 * three so an owner knows which half to improve. {@code area} is the work
	 * area in words — "128 hydrated farmland blocks with a crop" — because the
	 * count that earns the grade differs per Job ([03]'s work-area table).
	 *
	 * @param buildingGrade   1..5 from the five House criteria, 0 when it fails
	 * @param areaGrade       1..5 from the Job's counted blocks, 0 when it fails
	 * @param grade           the lower of the two; what the Certification holds
	 * @param workers         Residents holding a Job here now
	 * @param wageRange       owner-paid Workplaces only (a School), else null
	 * @param wageMarksPerDay the owner's Wage; 0 for a world-paid Workplace
	 * @param attraction      what a Resident weighs this Job by ([13]); marks
	 *                        per day, so {@link Money} converts it like a price
	 * @param bestCompeting   the highest attraction a Resident could get from
	 *                        any <em>other</em> Workplace in this town with a
	 *                        free place, 0 when there is none. [11], "The rent
	 *                        slider": the wage slider shows it, because the
	 *                        bottom of a legal range hires nobody while a better
	 *                        Job is open
	 * @param bestCompetingName that Workplace's name, for the same body line
	 * @param teachers        Schools: Teachers on staff, of {@code capacity}
	 * @param places          Schools: places, Teachers times the class size
	 * @param children        Schools: children holding one of those places
	 */
	record WorkplaceInfo(
			JobKind job,
			int buildingGrade,
			int areaGrade,
			int grade,
			int capacity,
			int workers,
			String area,
			Range wageRange,
			double wageMarksPerDay,
			double attraction,
			double bestCompeting,
			String bestCompetingName,
			int teachers,
			int places,
			int children) {

		public boolean school() {
			return job == JobKind.TEACHER;
		}

		/** True when this Workplace pays a Wage the owner sets ([06], [13]). */
		public boolean ownerPaid() {
			return wageRange != null;
		}
	}

	/** Empty when the Plot is not a Workplace or a Mine. */
	Optional<WorkplaceInfo> workplace(Town town, PlotRef plot);

	/**
	 * The wage slider's Set, and {@code /town wage}. {@code marksPerDay} is
	 * already inside the range the caller drew; the implementation clamps again
	 * because a range can move between the screen and the click, exactly as
	 * {@link #setPrice} does.
	 */
	Outcome setWage(ServerPlayer by, Town town, PlotRef plot, double marksPerDay);

	// ---- M3: the Mine screen (13, 15, 11) ---------------------------------

	/**
	 * What the Mine screen shows, over and above the certification, report and
	 * faults every Plot has ([11], Screens, Mine; [13]; [15]).
	 *
	 * <p>Unlike {@link #workplace}, this reads straight off the {@code Plot}
	 * itself — its {@link ifybi.rules.domain.OreMine} and
	 * {@link ifybi.rules.domain.Certification} — because a {@code [Mine]} sign
	 * hands the screen a Plot directly and every number the Mine screen shows
	 * (13, "The survey"; 15) is either on the mine already or derived from it.
	 *
	 * @param product               the product's key, e.g. {@code "iron"}
	 * @param depthLine             y of the shaft's lowest road block
	 * @param bestDepth             the product's richest y ([15], "The ground")
	 * @param surveyRockDensity     the product's sampled share of the field's rock
	 * @param oneIn                 the survey's own wording, e.g. "about 1 in 164
	 *                              blocks of rock" (13, "The survey")
	 * @param rockBlocks            blocks of rock the field holds, from the survey
	 * @param workerDaysRemaining   the field's rock, in worker-days at this Grade
	 * @param expectedItemsPerDay   the survey's expected delivery per day at the
	 *                              current staffing
	 * @param fieldRemainingShare   the field's unswept rock, as a share of 1
	 * @param grade                 the lower of {@code buildingGrade} and
	 *                              {@code tunnelGrade} ([13], "Inspection and Grade")
	 * @param buildingGrade         the entrance building's own Grade
	 * @param tunnelGrade           the shaft and tunnels' own Grade, rails counted
	 * @param workers               Residents holding the mine's Job now
	 * @param capacity              workers this Grade allows
	 * @param outputFill            stacks held in the Output chest
	 * @param outputSize            the Output chest's stacks, e.g. 27 for one chest
	 * @param suppliesFill          stacks held in the Supplies chest
	 * @param suppliesSize          the Supplies chest's stacks
	 * @param wageMarks             the owner's Wage, marks per worker per day
	 * @param wageMinMarks          the Inspector's floor for this product and Grade
	 * @param wageMaxMarks          the Inspector's ceiling for this product and Grade
	 * @param halted                why the mine has stopped, in words, or null
	 */
	record MineInfo(
			String product,
			int depthLine,
			int bestDepth,
			double surveyRockDensity,
			String oneIn,
			long rockBlocks,
			double workerDaysRemaining,
			double expectedItemsPerDay,
			double fieldRemainingShare,
			int grade,
			int buildingGrade,
			int tunnelGrade,
			int workers,
			int capacity,
			int outputFill,
			int outputSize,
			int suppliesFill,
			int suppliesSize,
			double wageMarks,
			double wageMinMarks,
			double wageMaxMarks,
			String halted) {
	}

	/**
	 * Empty when the Plot is not a Mine, has no product, or has never been
	 * surveyed (uncertified). {@link Screens#mine} shows an honest "not
	 * certified yet" screen for the empty case, the same shape the Promotion and
	 * Review screens use before their own first result ([11]).
	 */
	Optional<MineInfo> mine(Plot plot);

	/**
	 * The Mine screen's "Set the wage" slider, and {@code /town wage} on a Mine
	 * Plot ([13], "Wage"; [11], "The rent slider"). Takes the {@code Plot}
	 * directly, like {@link #mine}, for the same reason: a {@code [Mine]} sign
	 * hands the screen a Plot, and setting its Wage only ever touches that one
	 * Plot's own {@link ifybi.rules.domain.OreMine}, not the rest of a Town.
	 *
	 * <p>{@code marksPerDay} is already inside the range the caller drew; the
	 * implementation clamps again because a range can move between the screen
	 * and the click, exactly as {@link #setPrice} and {@link #setWage} do.
	 */
	Outcome setMineWage(ServerPlayer by, Plot plot, double marksPerDay);

	// ---- M2: Promotion (08, 09, 11) ---------------------------------------

	/**
	 * One row of the Promotion screen: one of [09]'s promotion requirements for
	 * the next Tier, in its own words, already marked met or unmet. Rule 1 of
	 * [11]'s dialog rules asks for words and not colour alone: "met" or "unmet"
	 * is spelled out in {@link #text}, not only carried by {@link #met}.
	 */
	record Requirement(String text, boolean met) {
	}

	/**
	 * Every requirement for the next Tier, in [09]'s words, met or unmet — the
	 * road link line included, worded exactly as [03] and [09] give it:
	 * "Road link: reaches spawn, 1,240 blocks, 62% lit" when connected, or
	 * "Road link: none; the road ends at 812, 64, -240" when it is not.
	 *
	 * <p>At the top Tier this is a single row saying so, and {@link #promote}
	 * always refuses.
	 */
	List<Requirement> promotionRequirements(Town town);

	/**
	 * The charter fee ([09], "The charter fee is derived"): the currency part
	 * already in whole currency items ({@link Money#itemsText}), the literal
	 * build materials, and whether the Treasury can cover the whole fee right
	 * now.
	 *
	 * @param currencyLine already in whole currency items, e.g. "9 diamonds"
	 * @param materials    the literal build materials, one entry each
	 * @param affordable   true when the Treasury and ledger together can pay it
	 */
	record Fee(String currencyLine, List<String> materials, boolean affordable) {
	}

	Fee promotionFee(Town town);

	/**
	 * {@code /town promote apply} and the Promotion screen's Apply button
	 * ([09], "The process", steps 1-2): refuses immediately with the unmet
	 * requirements when any deterministic one fails, else requests the
	 * promotion Visit. The Reviewer's actual verdict — the fee taken, the Tier
	 * raised, the Claim grown — lands at dawn, once the Visit runs; this call
	 * only starts the clock.
	 */
	Outcome promote(ServerPlayer by, Town town);

	/**
	 * True from the moment {@link #promote} succeeds until a Review answers it
	 * ([09]: "The Reviewer arrives within a day"). The Promotion screen shows
	 * "The Reviewer will visit tomorrow" and hides Apply while this holds.
	 */
	boolean promotionPending(Town town);

	// ---- M2: the Reviewer's Score, the Review, and the road link (08, 03, 11) ---

	/** The last Visit's Review, or empty before the first ([08]). */
	Optional<Review> latestReview(Town town);

	/** The day the next Visit is scheduled, or null while the town is unchanged ([08]). */
	Integer nextVisitDay(Town town);

	/**
	 * The road link as the Town screen states it ([03], "Road link"; [09]).
	 *
	 * @param text   already in words, lower-cased to follow "Road link: ":
	 *               "reaches spawn, 1,240 blocks, 62% lit", or
	 *               "none; the road ends at 812, 64, -240"
	 * @param travel [06]'s Travel factor the same link feeds into arrivals with
	 */
	record LinkInfo(boolean connected, String text, double travel) {
	}

	LinkInfo link(Town town);

	/**
	 * One marked field, already in words
	 * (docs/specs/ballfield-tourism.md, "On the Town screen").
	 *
	 * @param broken nobody will come until a player mends it, unlike at night
	 */
	record AttractionLine(boolean broken, String text) {
	}

	List<AttractionLine> attractions(Town town);

	/** Buildings against the per-Tier cap ([09], the ladder table; [03], "Buildings"). */
	record BuildingCount(int count, int cap) {
	}

	BuildingCount buildings(Town town);

	// ---- M1b: the Notice Board's sign (11, Surfaces) ----------------------

	/** The block the town's {@code [Notice]} sign is on, if it has one. */
	Optional<BlockPos> noticeBoard(Town town);

	/**
	 * Writes up to four lines onto the Notice Board's sign. The mod owns that
	 * sign's text: a player marks the board and the town keeps it current.
	 * Does nothing when there is no board.
	 */
	void setNoticeSign(Town town, List<String> lines);

	// ---- administration (PRD F11) ---------------------------------------

	/** One-line-per-fact summary for {@code /ifybi town <name> info}. */
	List<Component> info(Town town);

	/** {@code /ifybi town <name> setfounder <player>}. */
	Outcome setFounder(ServerPlayer by, Town town, String playerName);

	/** {@code /ifybi town <name> settier <tier>}; the implementation logs it. */
	Outcome setTier(ServerPlayer by, Town town, Tier tier);

	/** {@code /ifybi town <name> dissolve}: immediate, no grace. */
	Outcome forceDissolve(ServerPlayer by, Town town);

	// ---- the four debug commands (docs/07-testing.md) ---------------------

	/**
	 * {@code /ifybi debug stamp <template> [tier]}: places the named structure
	 * template from the mod's own resources at the player's position and makes
	 * a town of it. {@link Templates} loads the template; the implementation
	 * decides what the Charter, the Plots and the containers become.
	 */
	Outcome stamp(ServerPlayer by, String template, Tier tier);

	/** {@code /ifybi debug dawn [n]}: runs n dawns for this town, now. */
	Outcome runDawns(ServerPlayer by, Town town, int dawns);

	/** {@code /ifybi debug appeal <plot> <n>}: posts the Appraisal now (14). */
	Outcome setAppeal(ServerPlayer by, Town town, PlotRef plot, int appeal);

	/**
	 * {@code /ifybi debug arrive [n]}: {@code n} Households arrive right now
	 * in this town, through the exact arrival path a dawn runs — drawing
	 * shapes from the mix, choosing an open, affordable Lease with beds and
	 * a School place if needed, creating the Household and Residents,
	 * signing the Term, spawning Puppets — with only the expected count
	 * itself substituted for {@code desirability × travel / 7}
	 * (docs/mechanics/06-residents-and-jobs.md, "Arrivals"). When fewer than
	 * {@code n} can be housed, the reply says how many arrived and why the
	 * rest could not.
	 */
	Outcome debugArrive(ServerPlayer by, Town town, int n);

	/** The templates {@code stamp} will accept, for command completion. */
	List<String> templates();

	// ---- the Claim-entry event (11, "Entering a Claim") ------------------

	/**
	 * Subscribes to Claim crossings. The world integration fires this when a
	 * player's block column changes and the column's Town differs from the last
	 * one; the 10-second repeat guard and the two toggles are
	 * {@link ClaimTitles}' job, not the caller's.
	 */
	void onClaimChange(ClaimListener listener);

	/** What a crossing tells the UI. Either side may be null at the world edge. */
	@FunctionalInterface
	interface ClaimListener {
		void crossed(ServerPlayer player, Town left, Town entered);
	}

	// ---- the records the rules deliberately do not model -----------------

	/**
	 * A Plot with the two things a player sees and the rules do not: its name
	 * and where its sign is.
	 *
	 * @param name the Plot's player-facing name, from its sign
	 */
	record PlotRef(UUID id, String name, Plot plot) {
	}

	/** One member of a Town. */
	record Member(UUID id, String name, MemberRole role, boolean online) {
	}

	/**
	 * The Inspector's report, as the Report screen and the written book show it
	 * (04, "Requested inspections").
	 *
	 * @param faults each already naming its block position (PRD N3)
	 */
	record Report(
			UUID plotId,
			String plotName,
			String townName,
			boolean passed,
			int grade,
			int capacity,
			Range rentRange,
			Range wageRange,
			List<String> faults,
			int day) {

		public Report {
			faults = List.copyOf(faults);
		}
	}

	/**
	 * One row of the Market screen. Rule 2 of the three dialog rules: every one
	 * of these reaches the row's *label*, never a tooltip, because a tooltip is
	 * invisible on Bedrock (docs/m0/dialogs.md).
	 *
	 * @param priceMarksPerDay never displayed as such; {@link Money} converts it
	 * @param desirability     the town's Desirability, 0.5 to 2.0 ([06]); with
	 *                         the Grade and the Appeal it is everything
	 *                         {@code MarketRules.value} needs, so the screen
	 *                         sorts the rows and takes their median itself
	 */
	record MarketRow(
			UUID plotId,
			String townName,
			String plotName,
			Tier tier,
			int grade,
			int appeal,
			int capacity,
			double priceMarksPerDay,
			double desirability) {
	}

	/** What a mutation did, in words the screen can show as-is. */
	record Outcome(boolean ok, Component message) {

		public static Outcome ok(Component message) {
			return new Outcome(true, message);
		}

		public static Outcome fail(Component message) {
			return new Outcome(false, message);
		}
	}

	// ---- installation ----------------------------------------------------

	/** The installed implementation. */
	static TownAccess get() {
		return Installed.current();
	}

	/** Called once, from {@code Ui.register()}. */
	static void install(TownAccess access) {
		Installed.install(access);
	}

	/** True once something has installed one; a GameTest asks before it acts. */
	static boolean installed() {
		return Installed.installedNow();
	}

	/** Holder; an interface cannot have a mutable static field. */
	final class Installed {
		private static volatile TownAccess current;

		private Installed() {
		}

		static TownAccess current() {
			TownAccess access = current;

			if (access == null) {
				throw new IllegalStateException(
						"no TownAccess is installed; Ui.register() installs WorldTownAccess");
			}

			return access;
		}

		static boolean installedNow() {
			return current != null;
		}

		static void install(TownAccess access) {
			current = java.util.Objects.requireNonNull(access, "access");
		}
	}
}
