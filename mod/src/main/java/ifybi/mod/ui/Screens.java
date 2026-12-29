package ifybi.mod.ui;

import ifybi.mod.state.ModConfig;
import ifybi.mod.ui.TownAccess.AttractionLine;
import ifybi.mod.ui.TownAccess.BuildingCount;
import ifybi.mod.ui.TownAccess.Employment;
import ifybi.mod.ui.TownAccess.Fee;
import ifybi.mod.ui.TownAccess.LinkInfo;
import ifybi.mod.ui.TownAccess.MarketRow;
import ifybi.mod.ui.TownAccess.Member;
import ifybi.mod.ui.TownAccess.Need;
import ifybi.mod.ui.TownAccess.NeedPenalty;
import ifybi.mod.ui.TownAccess.NoticeLine;
import ifybi.mod.ui.TownAccess.PlotRef;
import ifybi.mod.ui.TownAccess.Report;
import ifybi.mod.ui.TownAccess.Requirement;
import ifybi.mod.ui.TownAccess.WorkplaceInfo;
import ifybi.rules.Config;
import ifybi.rules.agent.AgentRules;
import ifybi.rules.domain.Appraisal;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.LeaseState;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.PlotKind;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Review;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.market.MarketRules;
import ifybi.rules.needs.NeedsRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.input.NumberRangeInput;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ServerPlayer;

/**
 * Every screen in [11 Interface]'s Screens table that M1a and M1b ship, built as
 * a vanilla dialog and composed under the three rules in {@link Dialogs}.
 *
 * <p>Contents come from {@link TownAccess}; nothing here reads the world. Each
 * screen is computed for the player who opened it, so the buttons it carries
 * are the ones that player's {@link MemberRole} may press — a Bedrock player
 * never sees a button that will only tell them no.
 */
public final class Screens {

	private Screens() {
	}

	// =====================================================================
	// Town
	// =====================================================================

	/**
	 * [11], Screens: Border status; Needs; the road link and Travel; households
	 * and residents; open and held Leases; active notices; the live Score;
	 * buttons to every other screen. M1a's placeholders say so in words rather
	 * than showing an empty line.
	 */
	public static Dialog town(ServerPlayer viewer, Town town, TownAccess access) {
		Config config = ModConfig.get();
		MemberRole role = access.roleOf(town, viewer.getUUID()).orElse(null);
		List<DialogBody> body = Dialogs.body();

		body.add(Dialogs.plain(Lang.raw("ifybi.town.founded",
				tierName(town.tier()), town.foundedOn())));
		body.add(Dialogs.plain(borderLine(config, town)));

		for (StatusLine line : needsLines(config, town, access)) {
			body.add(switch (line.level()) {
				case GREEN -> Dialogs.plain(line.text());
				case YELLOW -> Dialogs.warn(line.text());
				case RED -> Dialogs.bad(line.text());
			});
		}

		if (town.inDistress()) {
			body.add(Dialogs.bad(Lang.raw("ifybi.town.distress", town.distressSince())));
		}

		body.add(Dialogs.plain(linkLine(access.link(town))));
		body.add(Dialogs.plain(Lang.raw("ifybi.town.households",
				town.households().size(),
				town.residentCount(),
				town.tier().residentCap(config))));
		body.add(Dialogs.plain(jobsLine(access.employment(town))));
		body.add(Dialogs.plain(leaseLine(town)));

		for (AttractionLine field : access.attractions(town)) {
			body.add(field.broken() ? Dialogs.warn(field.text()) : Dialogs.plain(field.text()));
		}

		for (String notice : noticeTexts(access.notices(town))) {
			body.add(Dialogs.bad(notice));
		}

		// [08], "The live Score": the weighted total and its five dimensions,
		// the three lowest measurable items, and when the Reviewer visits next.
		body.add(Dialogs.plain(scoreLine(town.score())));

		for (String lowest : town.score().lowest()) {
			body.add(Dialogs.plain(Lang.raw("ifybi.town.score.lowest", lowest)));
		}

		Integer nextVisit = access.nextVisitDay(town);
		body.add(Dialogs.plain(nextVisit == null
				? Lang.raw("ifybi.town.visit.none")
				: Lang.raw("ifybi.town.visit.next", nextVisit)));

		BuildingCount buildings = access.buildings(town);
		body.add(Dialogs.plain(Lang.raw("ifybi.town.tier.buildings",
				tierName(town.tier()), buildings.count(), buildings.cap())));

		List<ActionButton> actions = new ArrayList<>();
		actions.add(Dialogs.button(
				Lang.raw("ifybi.town.button.plots", town.plots().size()), "/town ui plots"));
		actions.add(Dialogs.button(Lang.raw("ifybi.town.button.market"), "/town ui market"));
		actions.add(Dialogs.button(Lang.raw("ifybi.town.button.promotion"), "/town ui promotion"));
		actions.add(Dialogs.button(Lang.raw("ifybi.town.button.review"), "/town ui review"));

		if (role != null && role.canOpenMembers()) {
			actions.add(Dialogs.button(Lang.raw("ifybi.town.button.members"), "/town ui members"));
		}

		if (role != null && role.canDissolve()) {
			actions.add(Dialogs.button(Lang.raw("ifybi.town.button.dissolve"), "/town ui dissolve"));
		}

		return Dialogs.screen(
				town.name(),
				Lang.raw("ifybi.town.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	/** The Plot list the Town screen's first button opens. */
	public static Dialog plots(Town town, List<PlotRef> plots) {
		List<DialogBody> body = Dialogs.body();
		body.add(Dialogs.plain(Lang.raw("ifybi.plots.body", town.name())));

		List<ActionButton> actions = new ArrayList<>();

		for (PlotRef ref : plots) {
			// [11], Screens: a Mine Plot opens its own Mine screen, the same way
			// a [Mine] sign does, not the generic Plot screen.
			String command = ref.plot().kind() == PlotKind.MINE
					? "/town ui mine " + ref.id()
					: "/town ui plot " + ref.id();
			actions.add(Dialogs.button(
					Lang.raw("ifybi.plots.row", ref.name(), plotStatus(ref.plot())),
					command,
					Dialogs.WIDE));
		}

		if (actions.isEmpty()) {
			body.add(Dialogs.quiet(Lang.raw("ifybi.plots.empty")));
		}

		actions.add(Dialogs.button(Lang.raw("ifybi.button.back"), "/town ui town"));

		return Dialogs.screen(
				Lang.raw("ifybi.plots.title"),
				Lang.raw("ifybi.plots.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	// =====================================================================
	// Promotion
	// =====================================================================

	/**
	 * [11], Screens, Promotion; [09], "Promotion requirements" and "The
	 * process". One line per {@link Requirement} prefixed "met" or "unmet" in
	 * words — rule 1 of [11]'s dialog rules: nothing here signals by colour
	 * alone — then the fee and its materials, each marked "in the Treasury" or
	 * "missing", then "The Reviewer will visit tomorrow" while a Visit is
	 * pending. Apply shows only when every deterministic requirement is met and
	 * nothing is pending; a dialog has no disabled button, so that is the only
	 * way to keep from offering a promotion that would just be refused.
	 */
	public static Dialog promotion(ServerPlayer viewer, Town town, TownAccess access) {
		MemberRole role = access.roleOf(town, viewer.getUUID()).orElse(null);
		Tier next = town.tier().next();
		List<DialogBody> body = Dialogs.body();

		if (next == null) {
			body.add(Dialogs.quiet(Lang.raw("ifybi.promotion.attop")));

			return Dialogs.screen(
					Lang.raw("ifybi.promotion.title.attop", town.name()),
					Lang.raw("ifybi.promotion.external"),
					body,
					List.of(Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town")),
					Dialogs.exit(Lang.raw("ifybi.button.close")));
		}

		List<Requirement> requirements = access.promotionRequirements(town);
		boolean allMet = true;

		for (Requirement requirement : requirements) {
			body.add(requirement.met()
					? Dialogs.plain(Lang.raw("ifybi.promotion.met", requirement.text()))
					: Dialogs.bad(Lang.raw("ifybi.promotion.unmet", requirement.text())));
			allMet &= requirement.met();
		}

		Fee fee = access.promotionFee(town);
		body.add(Dialogs.plain(Lang.raw("ifybi.promotion.fee", fee.currencyLine())));

		for (String material : fee.materials()) {
			body.add(Dialogs.plain(Lang.raw(
					fee.affordable() ? "ifybi.promotion.material.have"
							: "ifybi.promotion.material.missing",
					material)));
		}

		boolean pending = access.promotionPending(town);

		if (pending) {
			body.add(Dialogs.quiet(Lang.raw("ifybi.promotion.pending")));
		}

		List<ActionButton> actions = new ArrayList<>();

		if (allMet && !pending && role != null && role.canPromote()) {
			actions.add(Dialogs.button(Lang.raw("ifybi.promotion.button.apply"),
					"/town ui promote-apply"));
		}

		actions.add(Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town"));

		return Dialogs.screen(
				Lang.raw("ifybi.promotion.title", town.name(), tierName(next)),
				Lang.raw("ifybi.promotion.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	// =====================================================================
	// Review
	// =====================================================================

	/**
	 * Remembers each town's last-shown Score so the Review screen can say
	 * "(+6 since last)" ([08], "The written Review": "the change since the
	 * last Visit"). The domain model carries only the latest Review, not its
	 * history, so this is a screens-side approximation: it resets when the
	 * server restarts and only advances when somebody opens the screen. See
	 * docs/m2/ui-notes.md.
	 */
	private static final java.util.Map<java.util.UUID, Score> LAST_SEEN_SCORE =
			new ConcurrentHashMap<>();

	/**
	 * [11], Screens, Report (the Reviewer's); [08], "The written Review". The
	 * five dimensions with the change since the screen last showed a Visit, the
	 * three lowest-scoring items straight off {@link Score#lowest}, the beauty
	 * paragraph or the "no rating service yet" line when the Review is partial,
	 * and the Tier verdict. Apply for promotion shows when the verdict failed
	 * or none was requested and the deterministic requirements are met.
	 */
	public static Dialog review(ServerPlayer viewer, Town town, TownAccess access) {
		MemberRole role = access.roleOf(town, viewer.getUUID()).orElse(null);
		List<DialogBody> body = Dialogs.body();
		Optional<Review> maybeReview = access.latestReview(town);

		if (maybeReview.isEmpty()) {
			body.add(Dialogs.quiet(Lang.raw("ifybi.review.none")));

			return Dialogs.screen(
					Lang.raw("ifybi.review.title.none"),
					Lang.raw("ifybi.review.external"),
					body,
					List.of(Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town")),
					Dialogs.exit(Lang.raw("ifybi.button.close")));
		}

		Review review = maybeReview.get();
		Score score = review.score();
		Score previous = LAST_SEEN_SCORE.put(town.id(), score);

		body.add(Dialogs.plain(dimensionLine("ifybi.review.dim.safety", score.safety(),
				previous == null ? null : previous.safety())));
		body.add(Dialogs.plain(dimensionLine("ifybi.review.dim.roads", score.roads(),
				previous == null ? null : previous.roads())));
		body.add(Dialogs.plain(dimensionLine("ifybi.review.dim.housing", score.housing(),
				previous == null ? null : previous.housing())));
		body.add(Dialogs.plain(dimensionLine("ifybi.review.dim.work", score.work(),
				previous == null ? null : previous.work())));

		if (review.partial()) {
			body.add(Dialogs.quiet(
					Lang.raw("ifybi.review.beauty.partial", Math.round(score.beauty()))));
		} else {
			body.add(Dialogs.plain(dimensionLine("ifybi.review.dim.beauty", score.beauty(),
					previous == null ? null : previous.beauty())));
		}

		for (String lowest : score.lowest()) {
			body.add(Dialogs.plain(Lang.raw("ifybi.review.lowest", lowest)));
		}

		if (!review.partial() && review.beautyText() != null && !review.beautyText().isBlank()) {
			body.add(Dialogs.plain(review.beautyText()));
		}

		if (!review.partial() && !review.notes().isEmpty()) {
			for (Review.SectionNote note : review.notes()) {
				body.add(Dialogs.plain(ReportBook.notebookLine(note)));
			}
		}

		Review.Verdict verdict = review.verdict();

		if (verdict != null && verdict.pass()) {
			body.add(Dialogs.plain(Lang.raw("ifybi.review.verdict.pass")));
		} else if (verdict != null) {
			body.add(Dialogs.bad(Lang.raw("ifybi.review.verdict.fail")));

			for (String unmet : verdict.unmet()) {
				body.add(Dialogs.bad(Lang.raw("ifybi.review.verdict.unmetline", unmet)));
			}
		}

		boolean deterministicMet = access.promotionRequirements(town).stream()
				.allMatch(Requirement::met);
		boolean offerApply = (verdict == null || !verdict.pass())
				&& deterministicMet && town.tier().next() != null;

		List<ActionButton> actions = new ArrayList<>();

		if (offerApply && role != null && role.canPromote()) {
			actions.add(Dialogs.button(Lang.raw("ifybi.review.button.apply"),
					"/town ui promote-apply"));
		}

		actions.add(Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town"));

		return Dialogs.screen(
				Lang.raw("ifybi.review.title", review.on()),
				Lang.raw("ifybi.review.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	/** "Roads 48" alone, or "Roads 48 (+6 since last)" once a previous Score is known. */
	private static String dimensionLine(String key, double value, Double previous) {
		if (previous == null) {
			return Lang.raw(key, Math.round(value));
		}

		long delta = Math.round(value) - Math.round(previous);
		String sign = delta > 0 ? "+" + delta : String.valueOf(delta);
		return Lang.raw(key + ".delta", Math.round(value), sign);
	}

	// =====================================================================
	// Plot (House)
	// =====================================================================

	/**
	 * [11], Screens, Plot: certification status and Grade, last report, faults;
	 * Request inspection; and, for a House, the Agent's status line, Request
	 * appraisal with the days remaining, the rent slider, and the current
	 * Household with its Term end and any queued price.
	 *
	 * <p>A dialog has no disabled button, so "Request appraisal, disabled with
	 * the days remaining" is a body line that always states when it is next
	 * available, and the button appears only once it is. See docs/m1/ui-notes.md.
	 */
	public static Dialog plot(ServerPlayer viewer, Town town, PlotRef ref, TownAccess access) {
		Config config = ModConfig.get();
		Plot plot = ref.plot();
		MemberRole role = access.roleOf(town, viewer.getUUID()).orElse(null);
		List<DialogBody> body = Dialogs.body();

		Optional<WorkplaceInfo> work = plot.employs()
				? access.workplace(town, ref)
				: Optional.<WorkplaceInfo>empty();

		if (work.isPresent() && plot.certified()) {
			body.addAll(workplaceLines(config, town, work.get()));
		} else {
			body.add(Dialogs.plain(certificationLine(plot)));
		}

		if (plot.notice() != null && plot.notice().active(access.today(town))) {
			body.add(Dialogs.bad(Lang.raw("ifybi.plot.notice",
					plot.notice().issuedOn(), plot.notice().expiresOn())));
		}

		Optional<Report> report = access.lastReport(town, ref);
		body.add(Dialogs.plain(report
				.map(r -> Lang.raw("ifybi.plot.report.summary",
						r.day(),
						Lang.raw(r.passed() ? "ifybi.report.verdict.pass" : "ifybi.report.verdict.fail"),
						r.faults().size()))
				.orElseGet(() -> Lang.raw("ifybi.plot.report.none"))));

		report.ifPresent(r -> {
			for (String fault : r.faults()) {
				body.add(Dialogs.bad(Lang.raw("ifybi.report.fault", fault)));
			}
		});

		if (plot.isHouse()) {
			body.add(Dialogs.plain(agentLine(config, plot, access.today(town))));
			body.add(Dialogs.plain(appraisalLine(config, plot, access.today(town))));
			body.addAll(leaseLines(config, town, plot));
		}

		List<ActionButton> actions = new ArrayList<>();

		if (plot.isHouse() && plot.certified() && role != null && role.canSetPrice()) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.plot.button.rent"), "/town ui rent " + ref.id()));
		}

		// [11], Screens, School and Mine: the wage slider, on the Workplaces the
		// owner pays. A world-paid Workplace has no wage to set: its income is
		// the Job's ([06]).
		if (work.isPresent() && work.get().ownerPaid() && plot.certified()
				&& role != null && role.canSetPrice()) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.plot.button.wage"), "/town ui wage " + ref.id()));
		}

		if (role != null && role.canRequestInspection()) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.plot.button.inspect"), "/town ui inspect " + ref.id()));
		}

		if (plot.isHouse() && role != null && role.canRequestAppraisal()
				&& appraisalReady(config, plot, access.today(town))) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.plot.button.appraise"), "/town ui appraise " + ref.id()));
		}

		if (report.isPresent()) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.plot.button.report"), "/town ui report " + ref.id()));
		}

		if (plot.isHouse() && plot.lease() != null && plot.lease().held()
				&& role != null && role.canEvict()) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.plot.button.evict"), "/town ui evict " + ref.id()));
		}

		actions.add(Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town"));

		return Dialogs.screen(
				ref.name(),
				Lang.raw("ifybi.plot.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	// =====================================================================
	// The rent slider — its own dialog, one Set action and a cancel
	// =====================================================================

	/**
	 * [11], "The rent slider". A number range from the Inspector's minimum to
	 * the Inspector's maximum scaled by Appeal, the current price preselected,
	 * and the Household's worker income with the 50% affordability line beside
	 * it.
	 *
	 * <p>Rule 1: one Set action plus the cancel, so Geyser's dropdown has two
	 * entries. Rule 3: the units and the reading are in the body, because
	 * {@code label_format} does not reach Bedrock. The slider's own domain is
	 * hundredths of a currency item per week; see {@link Money} for why that,
	 * and not marks and not a fraction.
	 */
	public static Dialog rent(Town town, PlotRef ref, TownAccess access) {
		Config config = ModConfig.get();
		Plot plot = ref.plot();
		Range range = effectiveRange(config, town, plot);
		Lease lease = plot.lease();
		double current = lease == null ? range.min() : lease.nextPrice();

		int min = Money.sliderMin(config, range);
		int max = Money.sliderMax(config, range);
		int initial = Money.sliderInitial(config, range, current);

		List<DialogBody> body = Dialogs.body();
		body.add(Dialogs.plain(Lang.raw("ifybi.rent.body.house",
				plot.grade(),
				plot.capacity(),
				appeal(config, plot))));

		if (lease != null && lease.held()) {
			body.add(Dialogs.plain(Lang.raw("ifybi.rent.body.held",
					Math.max(0, termDaysLeft(lease, access.today(town))))));
		} else {
			body.add(Dialogs.plain(Lang.raw("ifybi.rent.body.open")));
		}

		body.add(Dialogs.plain(Lang.raw("ifybi.rent.body.range",
				Money.rangeText(config, range),
				Money.currencyName(config),
				Money.formatHundredths(min),
				Money.formatHundredths(max))));
		body.add(Dialogs.plain(Lang.raw("ifybi.rent.body.current",
				Money.perWeekText(config, current))));

		NumberRangeInput slider = new NumberRangeInput(
				// Wide, because a Java client renders "<label>: <value>" inside
				// the slider and truncates what does not fit: at the default
				// width the reading itself was cut off.
				Dialogs.WIDE,
				Lang.text("ifybi.rent.slider.label", Money.currencyName(config)),
				// Java renders "<label>: <value>"; Geyser drops the format and
				// shows the label alone, which is why the reading is in the body.
				"%s: %s",
				new NumberRangeInput.RangeInfo(min, max, Optional.of((float) initial),
						Optional.of(1.0F)));

		return Dialogs.withInput(
				Lang.raw("ifybi.rent.title", ref.name()),
				Lang.raw("ifybi.rent.external"),
				body,
				new Input(RENT_KEY, slider),
				Dialogs.templateButton(
						Lang.raw("ifybi.rent.button.set"),
						"/town ui rentset " + ref.id() + " $(" + RENT_KEY + ")"),
				Dialogs.exit(Lang.raw("ifybi.button.cancel")));
	}

	/** The input key the rent slider's value arrives under. */
	public static final String RENT_KEY = "rent";

	// =====================================================================
	// The wage slider — the rent slider's twin
	// =====================================================================

	/**
	 * [11], "The rent slider": "The Mine and School screens' wage slider …
	 * follow the same shapes." The same control, the same hundredths, the same
	 * one Set action plus a cancel; the range is the Inspector's wage range for
	 * this Workplace instead of a rent range.
	 *
	 * <p>What is only on this one is <strong>the best competing attraction in
	 * the town</strong> — the highest a Resident could get from any other
	 * Workplace with a free place — because "the bottom of a legal wage range
	 * hires nobody while a better Job is open". An owner who sets a wage under
	 * that line is told so in the body text, where Bedrock will see it.
	 */
	public static Dialog wage(Town town, PlotRef ref, WorkplaceInfo work) {
		Config config = ModConfig.get();
		Range range = work.wageRange();

		int min = Money.sliderMin(config, range);
		int max = Money.sliderMax(config, range);
		int initial = Money.sliderInitial(config, range, work.wageMarksPerDay());

		List<DialogBody> body = Dialogs.body();
		body.add(Dialogs.plain(Lang.raw("ifybi.wage.body.work",
				jobName(work.job()), work.grade(), work.workers(), work.capacity())));

		if (work.school()) {
			body.add(Dialogs.plain(Lang.raw("ifybi.wage.body.school",
					work.teachers(), work.capacity(), work.places(), work.children())));
		}

		body.add(Dialogs.plain(Lang.raw("ifybi.wage.body.range",
				Money.rangeText(config, range),
				Money.currencyName(config),
				Money.formatHundredths(min),
				Money.formatHundredths(max))));
		body.add(Dialogs.plain(Lang.raw("ifybi.wage.body.current",
				Money.perWeekText(config, work.wageMarksPerDay()),
				Money.perWeekText(config, work.attraction()))));

		if (work.bestCompeting() > 0) {
			body.add(Dialogs.plain(Lang.raw("ifybi.wage.body.competing",
					town.name(),
					work.bestCompetingName(),
					Money.perWeekText(config, work.bestCompeting()))));

			if (work.attraction() < work.bestCompeting()) {
				body.add(Dialogs.warn(Lang.raw("ifybi.wage.body.nohire")));
			}
		} else {
			body.add(Dialogs.plain(Lang.raw("ifybi.wage.body.competing.none", town.name())));
		}

		NumberRangeInput slider = new NumberRangeInput(
				// Wide for the same reason the rent slider is: a Java client
				// renders "<label>: <value>" inside the control and truncates it.
				Dialogs.WIDE,
				Lang.text("ifybi.wage.slider.label", Money.currencyName(config)),
				"%s: %s",
				new NumberRangeInput.RangeInfo(min, max, Optional.of((float) initial),
						Optional.of(1.0F)));

		return Dialogs.withInput(
				Lang.raw("ifybi.wage.title", ref.name()),
				Lang.raw("ifybi.wage.external"),
				body,
				new Input(WAGE_KEY, slider),
				Dialogs.templateButton(
						Lang.raw("ifybi.wage.button.set"),
						"/town ui wageset " + ref.id() + " " + placeholder(WAGE_KEY)),
				Dialogs.exit(Lang.raw("ifybi.button.cancel")));
	}

	/** The input key the wage slider's value arrives under. */
	public static final String WAGE_KEY = "wage";

	/** A command template's substitution for one input, as a datapack writes it. */
	private static String placeholder(String key) {
		return "$(" + key + ")";
	}

	// =====================================================================
	// Mine — its own screen, opened from a [Mine] sign ([11], Screens, Mine)
	// =====================================================================

	/**
	 * [11], Screens, Mine: "Product, depth line against its best level, the
	 * survey's two numbers … the rock remaining as a share, Grade, workers and
	 * capacity, Output and Supplies levels; the wage slider … halted and why".
	 *
	 * <p>Unlike the generic Plot screen (which shows the same Grade/capacity
	 * shape for every kind of Workplace), the Mine screen is its own dialog: a
	 * mine has a survey and a field, neither a House nor an ordinary Workplace
	 * does. An uncertified mine — no survey yet — gets the same honest "not
	 * yet" shape the Promotion and Review screens use before their own first
	 * result, rather than a body full of zeroes.
	 */
	public static Dialog mine(ServerPlayer viewer, Town town, PlotRef ref, TownAccess access) {
		Config config = ModConfig.get();
		Plot plot = ref.plot();
		MemberRole role = access.roleOf(town, viewer.getUUID()).orElse(null);
		Optional<TownAccess.MineInfo> info = access.mine(plot);

		if (info.isEmpty()) {
			List<DialogBody> body = Dialogs.body();
			body.add(Dialogs.quiet(Lang.raw("ifybi.mine.uncertified")));

			List<ActionButton> actions = new ArrayList<>();

			if (role != null && role.canRequestInspection()) {
				actions.add(Dialogs.button(
						Lang.raw("ifybi.mine.button.inspect"), "/town ui inspect " + ref.id()));
			}

			actions.add(Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town"));

			return Dialogs.screen(
					ref.name(),
					Lang.raw("ifybi.mine.external"),
					body,
					actions,
					Dialogs.exit(Lang.raw("ifybi.button.close")));
		}

		TownAccess.MineInfo mine = info.get();
		List<DialogBody> body = Dialogs.body();

		body.add(Dialogs.plain(Lang.raw("ifybi.mine.line.depth",
				productName(mine.product()), mine.depthLine(),
				mine.product(), mine.bestDepth())));
		body.add(Dialogs.plain(Lang.raw("ifybi.mine.line.survey",
				mine.oneIn(), mine.rockBlocks(), Math.round(mine.workerDaysRemaining()))));
		body.add(Dialogs.plain(Lang.raw("ifybi.mine.line.expected",
				Math.round(mine.expectedItemsPerDay()), productItemName(mine.product()))));
		body.add(Dialogs.plain(Lang.raw("ifybi.mine.line.remaining",
				Math.round(mine.fieldRemainingShare() * 100))));
		body.add(Dialogs.plain(Lang.raw("ifybi.mine.line.grade",
				mine.grade(), mine.buildingGrade(), mine.tunnelGrade(), mine.workers(), mine.capacity())));
		body.add(Dialogs.plain(Lang.raw("ifybi.mine.line.storage",
				mine.outputFill(), mine.outputSize(), mine.suppliesFill(), mine.suppliesSize())));
		body.add(Dialogs.plain(Lang.raw("ifybi.mine.line.wage",
				Money.format(Money.perWeek(config, mine.wageMarks())),
				Money.currencyPlural(config),
				Money.format(Money.perWeek(config, mine.wageMinMarks())),
				Money.format(Money.perWeek(config, mine.wageMaxMarks())))));

		if (mine.halted() != null) {
			body.add(Dialogs.bad(Lang.raw("ifybi.mine.line.halted", mine.halted())));
		}

		Optional<Report> report = access.lastReport(town, ref);
		List<ActionButton> actions = new ArrayList<>();

		if (plot.certified() && role != null && role.canSetPrice()) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.mine.button.wage"), "/town ui wage " + ref.id()));
		}

		if (role != null && role.canRequestInspection()) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.mine.button.inspect"), "/town ui inspect " + ref.id()));
		}

		if (report.isPresent()) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.plot.button.report"), "/town ui report " + ref.id()));
		}

		actions.add(Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town"));

		return Dialogs.screen(
				Lang.raw("ifybi.mine.title", ref.name(), mine.product()),
				Lang.raw("ifybi.mine.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	/** "Iron", from {@code ifybi.product.<key>}; the Mine screen's own capitalised name. */
	static String productName(String productKey) {
		return Lang.raw("ifybi.product." + productKey);
	}

	/** "raw iron", "lapis lazuli", "stone" — what actually lands in the Output chest. */
	static String productItemName(String productKey) {
		return Lang.raw("ifybi.product.item." + productKey);
	}

	/** "worked out; extend the shaft to a new depth" ([13], "The field"). */
	public static String haltedText(OreMine.HaltReason reason) {
		return Lang.raw("ifybi.mine.halted." + reason.name().toLowerCase(Locale.ROOT).replace("_", ""));
	}

	// =====================================================================
	// Report
	// =====================================================================

	/** [11], Screens, Report: the Inspector's report with faults, and Re-request. */
	public static Dialog report(Town town, PlotRef ref, Report report) {
		Config config = ModConfig.get();
		List<DialogBody> body = Dialogs.body();

		if (report.passed()) {
			body.add(Dialogs.plain(Lang.raw("ifybi.report.pass",
					report.day(), kindName(ref.plot().kind()), report.grade(), report.capacity())));
		} else {
			body.add(Dialogs.bad(Lang.raw("ifybi.report.fail", report.day())));
		}

		if (report.rentRange() != null) {
			body.add(Dialogs.plain(Lang.raw("ifybi.report.range",
					Money.rangeText(config, report.rentRange()))));
		}

		if (report.wageRange() != null) {
			body.add(Dialogs.plain(Lang.raw("ifybi.report.wagerange",
					Money.rangeText(config, report.wageRange()))));
		}

		if (report.faults().isEmpty()) {
			body.add(Dialogs.plain(Lang.raw("ifybi.report.faults.none")));
		} else {
			body.add(Dialogs.plain(Lang.raw("ifybi.report.faults.header")));

			for (String fault : report.faults()) {
				body.add(Dialogs.bad(Lang.raw("ifybi.report.fault", fault)));
			}
		}

		List<ActionButton> actions = List.of(
				Dialogs.button(Lang.raw("ifybi.report.button.rerequest"),
						"/town ui inspect " + ref.id()),
				Dialogs.button(Lang.raw("ifybi.report.button.plot"),
						"/town ui plot " + ref.id()),
				Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town"));

		return Dialogs.screen(
				Lang.raw("ifybi.report.title", ref.name()),
				Lang.raw("ifybi.report.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	// =====================================================================
	// Members
	// =====================================================================

	/** [11], Screens, Members: every member with their role, and what may be done. */
	public static Dialog members(ServerPlayer viewer, Town town, List<Member> members,
			MemberRole role) {
		List<DialogBody> body = Dialogs.body();
		body.add(Dialogs.plain(Lang.raw("ifybi.members.body", town.name(), members.size())));

		List<ActionButton> actions = new ArrayList<>();

		for (Member member : members) {
			actions.add(Dialogs.button(
					Lang.raw(member.online() ? "ifybi.members.row" : "ifybi.members.row.offline",
							member.name(), roleName(member.role())),
					"/town ui member " + member.id(),
					Dialogs.WIDE));
		}

		if (role.canInvite()) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.members.button.invite"), "/town ui invite"));
		}

		actions.add(Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town"));

		return Dialogs.screen(
				Lang.raw("ifybi.members.title", town.name()),
				Lang.raw("ifybi.members.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	/** One member: the actions the viewer's own role allows, and nothing else. */
	public static Dialog member(Town town, Member member, MemberRole viewerRole) {
		List<DialogBody> body = Dialogs.body();
		body.add(Dialogs.plain(Lang.raw("ifybi.member.role", roleName(member.role()))));

		if (!viewerRole.canSetRole()) {
			body.add(Dialogs.quiet(Lang.raw("ifybi.member.gate.founder")));
		}

		List<ActionButton> actions = new ArrayList<>();

		if (viewerRole.canRemove(member.role())) {
			actions.add(Dialogs.button(Lang.raw("ifybi.member.button.remove"),
					"/town ui memberremove " + member.id()));
		}

		if (viewerRole.canSetRole() && member.role() == MemberRole.MEMBER) {
			actions.add(Dialogs.button(Lang.raw("ifybi.member.button.promote"),
					"/town ui memberrole " + member.id() + " owner"));
		}

		if (viewerRole.canSetRole() && member.role() == MemberRole.OWNER) {
			actions.add(Dialogs.button(Lang.raw("ifybi.member.button.demote"),
					"/town ui memberrole " + member.id() + " member"));
		}

		if (viewerRole.canTransferFounder() && member.role() != MemberRole.FOUNDER) {
			actions.add(Dialogs.button(Lang.raw("ifybi.member.button.transfer"),
					"/town ui membertransfer " + member.id()));
		}

		actions.add(Dialogs.button(Lang.raw("ifybi.button.back"), "/town ui members"));

		return Dialogs.screen(
				member.name(),
				Lang.raw("ifybi.members.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	/** Inviting takes a name, so it is its own dialog: one action plus cancel. */
	public static Dialog invite(Town town) {
		List<DialogBody> body = Dialogs.body();
		body.add(Dialogs.plain(Lang.raw("ifybi.invite.body", town.name())));

		TextInput input = new TextInput(
				200,
				Lang.text("ifybi.invite.label"),
				true,
				"",
				16,
				Optional.empty());

		return Dialogs.withInput(
				Lang.raw("ifybi.invite.title", town.name()),
				Lang.raw("ifybi.invite.external"),
				body,
				new Input(INVITE_KEY, input),
				Dialogs.templateButton(
						Lang.raw("ifybi.invite.button"), "/town ui inviteset $(" + INVITE_KEY + ")"),
				Dialogs.exit(Lang.raw("ifybi.button.cancel")));
	}

	/** The input key the invite dialog's name arrives under. */
	public static final String INVITE_KEY = "name";

	// =====================================================================
	// Confirmations
	// =====================================================================

	/** Evicting a Household: the consequence is named in the body ([11]). */
	public static Dialog confirmEvict(Town town, PlotRef ref, int today) {
		Lease lease = ref.plot().lease();
		int daysLeft = lease == null ? 0 : Math.max(0, termDaysLeft(lease, today));

		return Dialogs.confirm(
				Lang.raw("ifybi.confirm.evict.title", ref.name()),
				List.of(Dialogs.plain(Lang.raw("ifybi.confirm.evict.body",
						town.name(), daysLeft, ref.name()))),
				Lang.raw("ifybi.confirm.evict.yes"),
				"/town ui evictnow " + ref.id(),
				Lang.raw("ifybi.confirm.evict.no"));
	}

	/** Dissolving the town: the same shape, the larger consequence. */
	public static Dialog confirmDissolve(Town town) {
		return Dialogs.confirm(
				Lang.raw("ifybi.confirm.dissolve.title", town.name()),
				List.of(Dialogs.plain(Lang.raw("ifybi.confirm.dissolve.body",
						town.name(), town.residentCount()))),
				Lang.raw("ifybi.confirm.dissolve.yes"),
				"/town ui dissolvenow",
				Lang.raw("ifybi.confirm.dissolve.no"));
	}

	// =====================================================================
	// Market — every open Lease on the server
	// =====================================================================

	/** Rows per page. A dialog scrolls, but a page a player can read does not. */
	public static final int MARKET_PAGE = 8;

	/**
	 * [11], Screens, Market: "All <em>open</em> Leases on the server: town,
	 * Grade, price, value against the median", with [05]'s Appeal beside them.
	 * Every one of those is in the row's <em>label</em> — rule 2, because a
	 * tooltip and an item body are invisible on Bedrock. Read-only: it is for
	 * pricing decisions, and nothing on it can be clicked to change a price.
	 *
	 * <p>Sorted by <strong>value</strong>, best first — the same
	 * {@code (quality / price) x desirability} an arriving Household weighs
	 * ([05], "How Households choose") — so the row an owner is competing with is
	 * the one at the top. The comparison against the median is a comparison of
	 * value and not of price: a dear house in a fine town can be the better
	 * deal, and the market screen has to say so.
	 *
	 * <p>"A server whose every House is let shows an empty Market, which is
	 * itself information", so the empty case says so in words.
	 */
	public static Dialog market(List<MarketRow> rows, int page) {
		Config config = ModConfig.get();
		List<MarketRow> sorted = new ArrayList<>(rows);
		sorted.sort(Comparator.comparingDouble((MarketRow row) -> value(config, row)).reversed());

		double median = medianValue(config, sorted);
		int pages = Math.max(1, (sorted.size() + MARKET_PAGE - 1) / MARKET_PAGE);
		int shown = Math.min(Math.max(0, page), pages - 1);
		int from = shown * MARKET_PAGE;
		int to = Math.min(sorted.size(), from + MARKET_PAGE);

		List<DialogBody> body = Dialogs.body();
		body.add(Dialogs.plain(Lang.raw("ifybi.market.body")));

		if (sorted.isEmpty()) {
			body.add(Dialogs.quiet(Lang.raw("ifybi.market.empty")));
		} else {
			body.add(Dialogs.plain(Lang.raw(
					sorted.size() == 1 ? "ifybi.market.page.one" : "ifybi.market.page",
					shown + 1, pages, sorted.size())));
		}

		List<ActionButton> actions = new ArrayList<>();

		for (MarketRow row : sorted.subList(from, to)) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.market.row",
							row.plotName(),
							row.townName(),
							tierName(row.tier()),
							row.grade(),
							row.appeal(),
							Money.perWeekText(config, row.priceMarksPerDay()),
							medianText(config, row, median)),
					// Read-only: a row leads nowhere. It re-opens the page it is
					// on, so a mis-tap on a touch screen costs nothing.
					"/town ui market " + shown,
					Dialogs.WIDE));
		}

		if (shown > 0) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.market.button.previous"), "/town ui market " + (shown - 1)));
		}

		if (shown < pages - 1) {
			actions.add(Dialogs.button(
					Lang.raw("ifybi.market.button.next"), "/town ui market " + (shown + 1)));
		}

		actions.add(Dialogs.button(Lang.raw("ifybi.plot.button.town"), "/town ui town"));

		return Dialogs.screen(
				Lang.raw("ifybi.market.title"),
				Lang.raw("ifybi.market.external"),
				body,
				actions,
				Dialogs.exit(Lang.raw("ifybi.button.close")));
	}

	/** [05]: {@code value = (quality / price) x desirability}, unit-free. */
	static double value(Config config, MarketRow row) {
		if (row.priceMarksPerDay() <= 0) {
			return 0;
		}

		return MarketRules.quality(config, row.grade(), row.appeal())
				/ row.priceMarksPerDay() * row.desirability();
	}

	private static double medianValue(Config config, List<MarketRow> sorted) {
		if (sorted.isEmpty()) {
			return 0;
		}

		int middle = sorted.size() / 2;

		// The list is already sorted by value, which is what a median wants.
		return sorted.size() % 2 == 1
				? value(config, sorted.get(middle))
				: (value(config, sorted.get(middle - 1)) + value(config, sorted.get(middle))) / 2;
	}

	// =====================================================================
	// The lines the Town screen, /town status and the Notice Board share
	// =====================================================================

	/**
	 * Every line of the Town screen as plain text: {@code /town status} and the
	 * Notice Board show the same words the screen does ([07], "Monitoring" —
	 * "Notice Board and /town status show all three scores with their thresholds
	 * and the single largest penalty on each, in words").
	 */
	public static List<String> statusLines(Town town, TownAccess access) {
		Config config = ModConfig.get();
		List<String> out = new ArrayList<>();
		out.add(Lang.raw("ifybi.status.header", town.name(), tierName(town.tier())));
		out.add(borderLine(config, town));

		for (StatusLine line : needsLines(config, town, access)) {
			out.add(line.text());
		}

		if (town.inDistress()) {
			out.add(Lang.raw("ifybi.town.distress", town.distressSince()));
		}

		out.add(linkLine(access.link(town)));
		out.add(Lang.raw("ifybi.town.households",
				town.households().size(), town.residentCount(), town.tier().residentCap(config)));
		out.add(jobsLine(access.employment(town)));
		out.add(leaseLine(town));
		out.add(scoreLine(town.score()));
		out.addAll(noticeTexts(access.notices(town)));

		Integer nextVisit = access.nextVisitDay(town);
		out.add(nextVisit == null
				? Lang.raw("ifybi.town.visit.none")
				: Lang.raw("ifybi.town.visit.next", nextVisit));

		BuildingCount buildings = access.buildings(town);
		out.add(Lang.raw("ifybi.town.tier.buildings",
				tierName(town.tier()), buildings.count(), buildings.cap()));
		return out;
	}

	/** A Town screen line with the Need level that decides its colour. */
	public record StatusLine(NeedLevel level, String text) {
	}

	/**
	 * The three Needs with their thresholds and the single largest penalty on
	 * each, in words ([07], "Monitoring"). Safety and Shelter are scores;
	 * Provisions is days of reserve, and its line carries the Granary's own
	 * stock so an owner can see what a delivery bought.
	 */
	public static List<StatusLine> needsLines(Config config, Town town, TownAccess access) {
		List<NeedPenalty> penalties = access.needPenalties(town);
		List<StatusLine> out = new ArrayList<>();

		double safety = town.needs().safety();
		NeedLevel safetyLevel = NeedsRules.safetyLevel(config, safety);
		out.add(new StatusLine(safetyLevel, withPenalty(Lang.raw("ifybi.town.needs.safety",
				Math.round(safety),
				levelName(safetyLevel),
				config.i("needs.safety.greenScore"),
				config.i("needs.safety.yellowScore")), Need.SAFETY, penalties)));

		double days = NeedsRules.provisionsDays(config, town);
		NeedLevel provisionsLevel = NeedsRules.provisionsLevel(config, days);
		out.add(new StatusLine(provisionsLevel, withPenalty(Lang.raw("ifybi.town.needs.provisions",
				Math.round(days),
				levelName(provisionsLevel),
				config.i("needs.provisions.greenDays"),
				config.i("needs.provisions.yellowDays"),
				Math.round(town.needs().granaryHungerPoints())), Need.PROVISIONS, penalties)));

		double shelter = town.needs().shelter();
		NeedLevel shelterLevel = NeedsRules.shelterLevel(config, shelter);
		out.add(new StatusLine(shelterLevel, withPenalty(Lang.raw("ifybi.town.needs.shelter",
				Math.round(shelter),
				levelName(shelterLevel),
				config.i("needs.shelter.greenScore"),
				config.i("needs.shelter.yellowScore")), Need.SHELTER, penalties)));

		return out;
	}

	/** "Safety 62 (yellow, …)" plus ": spawnable ground north of the mill." */
	private static String withPenalty(String line, Need need, List<NeedPenalty> penalties) {
		for (NeedPenalty penalty : penalties) {
			if (penalty.need() == need && !penalty.text().isBlank()) {
				return Lang.raw("ifybi.town.needs.penalty", line, penalty.text());
			}
		}

		return Lang.raw("ifybi.town.needs.plain", line);
	}

	public static String levelName(NeedLevel level) {
		return Lang.raw("ifybi.need." + level.name().toLowerCase(Locale.ROOT));
	}

	/**
	 * "Jobs free" beside "School places free" ([11], Screens, Town). Jobs and
	 * not beds are what cap a town ([06], "Arrivals"), so the number is on the
	 * Town screen and not only in a report.
	 */
	static String jobsLine(Employment employment) {
		return Lang.raw("ifybi.town.jobs",
				employment.jobsFree(), employment.jobsTotal(),
				employment.placesFree(), employment.placesTotal(), employment.children());
	}

	/** Active notices, each naming where it is ([07], "Monitoring"). */
	static List<String> noticeTexts(List<NoticeLine> notices) {
		List<String> out = new ArrayList<>();

		if (notices.isEmpty()) {
			out.add(Lang.raw("ifybi.town.notices.none"));
			return out;
		}

		for (NoticeLine notice : notices) {
			out.add(notice.position() == null || notice.position().isBlank()
					? Lang.raw("ifybi.town.notice", notice.text())
					: Lang.raw("ifybi.town.notice.at", notice.text(), notice.position()));
		}

		return out;
	}

	static String borderLine(Config config, Town town) {
		if (town.claim().breached()) {
			return Lang.raw("ifybi.town.border.open", town.claim().breachSince());
		}

		return Lang.raw("ifybi.town.border.sealed",
				town.claim().area(), town.tier().claimArea(config));
	}

	/** "Score 62: Safety 80, Roads 48, Housing 70, Work 55, Beauty 50" ([08]). */
	static String scoreLine(Score score) {
		return Lang.raw("ifybi.town.score",
				Math.round(score.total()),
				Math.round(score.safety()),
				Math.round(score.roads()),
				Math.round(score.housing()),
				Math.round(score.work()),
				Math.round(score.beauty()));
	}

	/** "Road link: reaches spawn, 1,240 blocks, 62% lit. Travel 0.87." ([03], [06]). */
	static String linkLine(LinkInfo link) {
		return Lang.raw("ifybi.town.link", link.text(), link.travel());
	}

	static String leaseLine(Town town) {
		int open = 0;
		int held = 0;
		int awaiting = 0;

		for (Plot plot : town.housePlots()) {
			if (plot.lease() == null) {
				continue;
			}

			LeaseState state = plot.lease().state(
					plot.appraisal() != null && plot.appraisal().appraised());

			switch (state) {
				case OPEN -> open++;
				case HELD -> held++;
				case AWAITING_AGENT -> awaiting++;
			}
		}

		return Lang.raw("ifybi.town.leases", open, held, awaiting);
	}

	// ---- Plot lines ------------------------------------------------------

	static String certificationLine(Plot plot) {
		if (!plot.certified()) {
			return Lang.raw("ifybi.plot.uncertified", kindName(plot.kind()));
		}

		return Lang.raw("ifybi.plot.certified",
				kindName(plot.kind()), plot.grade(), plot.capacity());
	}

	static String agentLine(Config config, Plot plot, int today) {
		Appraisal appraisal = plot.appraisal();

		if (appraisal == null) {
			return Lang.raw("ifybi.plot.agent.none");
		}

		if (appraisal.bookedFor() != null) {
			return Lang.raw("ifybi.plot.agent.due",
					Math.max(0, appraisal.bookedFor() - today));
		}

		int appeal = appraisal.appealOrNeutral(AgentRules.neutralAppeal(config));

		if (appraisal.advice() == null || appraisal.advice().isBlank()) {
			return Lang.raw("ifybi.plot.agent.appeal.noadvice", appeal);
		}

		return Lang.raw("ifybi.plot.agent.appeal", appeal, appraisal.advice());
	}

	static String appraisalLine(Config config, Plot plot, int today) {
		if (appraisalReady(config, plot, today)) {
			return Lang.raw("ifybi.plot.appraisal.available");
		}

		return Lang.raw("ifybi.plot.appraisal.wait", appraisalDaysLeft(config, plot, today));
	}

	/** True when {@code agent.reappraisalDays} has passed and no visit is booked. */
	static boolean appraisalReady(Config config, Plot plot, int today) {
		Appraisal appraisal = plot.appraisal();

		if (appraisal == null || appraisal.bookedFor() != null) {
			return false;
		}

		return AgentRules.intervalPassed(config, appraisal, today);
	}

	public static int appraisalDaysLeft(Config config, Plot plot, int today) {
		Appraisal appraisal = plot.appraisal();

		if (appraisal == null) {
			return AgentRules.reappraisalDays(config);
		}

		if (appraisal.bookedFor() != null) {
			return Math.max(0, appraisal.bookedFor() - today);
		}

		if (appraisal.appraisedOn() == null) {
			return AgentRules.reappraisalDays(config);
		}

		return Math.max(0,
				appraisal.appraisedOn() + AgentRules.reappraisalDays(config) - today);
	}

	private static List<DialogBody> leaseLines(Config config, Town town, Plot plot) {
		List<DialogBody> out = new ArrayList<>();
		Lease lease = plot.lease();

		if (!plot.certified()) {
			return out;
		}

		Range range = effectiveRange(config, town, plot);
		out.add(Dialogs.plain(Lang.raw("ifybi.plot.range", Money.rangeText(config, range))));

		if (lease == null) {
			out.add(Dialogs.plain(Lang.raw("ifybi.plot.lease.none")));
			return out;
		}

		if (lease.held()) {
			out.add(Dialogs.plain(Lang.raw("ifybi.plot.lease.held",
					Money.perWeekText(config, lease.price()),
					Math.max(0, termDaysLeft(lease, town.lastDawn())))));
		} else {
			out.add(Dialogs.plain(Lang.raw("ifybi.plot.lease.open",
					Money.perWeekText(config, lease.price()))));
		}

		if (lease.queuedPrice() != null) {
			out.add(Dialogs.plain(Lang.raw("ifybi.plot.lease.queued",
					Money.perWeekText(config, lease.queuedPrice()))));
		}

		return out;
	}

	static int termDaysLeft(Lease lease, int today) {
		return lease.termEndsOn() == null ? 0 : lease.termEndsOn() - today;
	}

	/** The Inspector's range with the Agent's Appeal multiplier on its top (04, 14). */
	public static Range effectiveRange(Config config, Town town, Plot plot) {
		return MarketRules.rangeFor(config, town.rentTier(), plot.grade(), appeal(config, plot));
	}

	static int appeal(Config config, Plot plot) {
		return plot.appraisal() == null
				? AgentRules.neutralAppeal(config)
				: plot.appraisal().appealOrNeutral(AgentRules.neutralAppeal(config));
	}

	// ---- names -----------------------------------------------------------

	public static String tierName(Tier tier) {
		return Lang.raw("ifybi.tier." + tier.key());
	}

	public static String roleName(MemberRole role) {
		return Lang.raw("ifybi.role." + role.key());
	}

	public static String kindName(PlotKind kind) {
		return Lang.raw("ifybi.plotkind." + kind.name().toLowerCase(Locale.ROOT));
	}

	public static String plotStatus(Plot plot) {
		if (!plot.certified()) {
			return Lang.raw("ifybi.plots.status.uncertified");
		}

		// [11], Screens, Mine: the Plot list — and the Town screen through it —
		// names the product and the halted state, not the generic Job/Grade
		// line every other Workplace gets.
		if (plot.kind() == PlotKind.MINE) {
			String product = plot.product() == null ? "" : productName(plot.product().key());
			OreMine mine = plot.mine();

			return mine != null && mine.halted() != null
					? Lang.raw("ifybi.plots.status.mine.halted", product, plot.grade(),
							haltedText(mine.halted()))
					: Lang.raw("ifybi.plots.status.mine", product, plot.grade());
		}

		if (plot.employs()) {
			// A Workplace has no Lease; what the list wants to say about one is
			// its Job and whether anyone can be hired ([03], [06]).
			return Lang.raw("ifybi.plots.status.work", jobName(plot.job()), plot.grade());
		}

		if (plot.lease() == null) {
			return Lang.raw("ifybi.plots.status.unpriced", plot.grade());
		}

		LeaseState state = plot.lease().state(
				plot.appraisal() != null && plot.appraisal().appraised());

		return switch (state) {
			case AWAITING_AGENT -> Lang.raw("ifybi.plots.status.awaiting", plot.grade());
			case OPEN -> Lang.raw("ifybi.plots.status.open", plot.grade());
			case HELD -> Lang.raw("ifybi.plots.status.held", plot.grade());
		};
	}

	/** "33% better value than the median", or "at the median". */
	private static String medianText(Config config, MarketRow row, double median) {
		if (median <= 0) {
			return Lang.raw("ifybi.market.median.at");
		}

		double share = value(config, row) / median;
		int percent = (int) Math.round(Math.abs(share - 1) * 100);

		if (percent == 0) {
			return Lang.raw("ifybi.market.median.at");
		}

		return share < 1
				? Lang.raw("ifybi.market.median.under", percent)
				: Lang.raw("ifybi.market.median.over", percent);
	}

	// ---- Workplace lines -------------------------------------------------

	/**
	 * [11], Screens, Plot, for a Workplace, and [03], "Grade and capacity": the
	 * Job, the building grade and the work area grade with the Grade as the
	 * lower of the two, the capacity and the workers on it, and — for a School —
	 * Teachers on staff, places, and the children in them.
	 *
	 * <p>Both grades are shown and not only the Grade, because "a Grade 5 field
	 * behind a shack is a Grade 2 farm" and the owner has to know which half to
	 * build.
	 */
	static List<DialogBody> workplaceLines(Config config, Town town, WorkplaceInfo work) {
		List<DialogBody> out = new ArrayList<>();
		out.add(Dialogs.plain(Lang.raw("ifybi.plot.work.grade",
				jobName(work.job()), work.grade(), work.buildingGrade(), work.areaGrade())));
		out.add(Dialogs.plain(Lang.raw("ifybi.plot.work.capacity",
				work.capacity(), work.workers())));

		if (work.area() != null && !work.area().isBlank()) {
			out.add(Dialogs.plain(Lang.raw("ifybi.plot.work.area", work.area())));
		}

		if (work.school()) {
			out.add(Dialogs.plain(Lang.raw("ifybi.plot.work.school",
					work.teachers(), work.capacity(), work.places(), work.children())));
		}

		if (work.ownerPaid()) {
			out.add(Dialogs.plain(Lang.raw("ifybi.plot.work.wage",
					Money.perWeekText(config, work.wageMarksPerDay()),
					Money.rangeText(config, work.wageRange()))));
		} else {
			out.add(Dialogs.plain(Lang.raw("ifybi.plot.work.income",
					Money.perWeekText(config, work.attraction()))));
		}

		if (work.bestCompeting() > 0) {
			out.add(Dialogs.plain(Lang.raw("ifybi.plot.work.competing",
					work.bestCompetingName(),
					Money.perWeekText(config, work.bestCompeting()))));

			if (work.ownerPaid() && work.attraction() < work.bestCompeting()) {
				out.add(Dialogs.warn(Lang.raw("ifybi.plot.work.nohire")));
			}
		}

		return out;
	}

	public static String jobName(JobKind job) {
		return job == null
				? Lang.raw("ifybi.job.none")
				: Lang.raw("ifybi.job." + job.key());
	}
}
