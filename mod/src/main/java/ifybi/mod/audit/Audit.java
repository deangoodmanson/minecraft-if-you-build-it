package ifybi.mod.audit;

import ifybi.mod.dawn.TownDawn;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.PlotReport;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.rules.Config;
import ifybi.rules.core.Effect;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.NoticeKind;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.PlotKind;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Score;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The audit trail: a folder a person can walk through over time to find
 * problems in the Inspector's grading, the Agent's appraising, and the
 * Reviewer's reviewing (docs/07-testing.md, "Audit trail").
 *
 * <p>Plain Markdown under the world save,
 * {@code <world>/ifybi/audit/<town-name-slug>-<town8>/}: {@code dawns.md}
 * appended once per dawn, {@code plots.md} rewritten atomically every dawn,
 * and a {@code README.md} written once. Server thread only — called from
 * {@code ifybi.mod.dawn.DawnLoop.finish} once a dawn's {@code Result} has
 * been applied, and again from wherever an Appraisal or a Review result
 * lands (the rating service's submit and poll callbacks), since those are
 * not always the same tick as the dawn that asked for them.
 *
 * <p>Every failure here is logged and swallowed, never thrown: a Markdown
 * trail that could not be written must not break a dawn or a rating
 * callback.
 */
public final class Audit {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/audit");

	private static final String DAWNS = "dawns.md";
	private static final String PLOTS = "plots.md";
	private static final String README = "README.md";

	private static final DateTimeFormatter STAMP =
			DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

	private Audit() {
	}

	// ---- the per-dawn write -------------------------------------------------

	/**
	 * Called once, after a dawn's {@link TownDawn.Result} has been folded into
	 * the {@link TownState} it belongs to: the state line, this dawn's own
	 * {@link AuditEvent}s ({@code [inspect]}, {@code [agent]}, {@code
	 * [review]}, {@code [arrive]}), and the {@code [notice]}/{@code [leave]}
	 * lines derived from the dawn's own {@link Effect.PostNotice}s — a
	 * departure already carries its reason in the notice text (04, "the same
	 * dawn... a household leaves"), so there is no second, worker-side event
	 * to collect for it. Rewrites {@code plots.md} to match.
	 */
	public static void dawn(TownState state, TownDawn.Result result) {
		Config cfg = ModConfig.get();
		if (!cfg.bool("audit.enabled")) {
			return;
		}
		try {
			Path dir = townDir(state);
			Files.createDirectories(dir);
			writeReadmeIfMissing(dir);
			rollIfNeeded(dir, cfg, state.town.lastDawn());

			List<String> lines = new ArrayList<>();
			lines.add("");
			lines.add("## Day " + state.town.lastDawn() + " \u2014 " + LocalDateTime.now().format(STAMP));
			lines.add("");
			lines.add(stateLine(state, result));
			for (AuditEvent event : result.audit()) {
				lines.add(event.line());
			}
			for (Effect effect : result.effects()) {
				if (effect instanceof Effect.PostNotice n && n.town().equals(state.id)) {
					String tag = n.kind() == NoticeKind.RESIDENT_LEFT ? "leave" : "notice";
					lines.add(new AuditEvent(tag, n.text()).line());
				}
			}
			append(dir, lines);
			rewritePlots(dir, state);
		} catch (IOException | RuntimeException e) {
			LOG.warn("{}: could not write the audit trail: {}", state.town.name(), e.toString());
		}
	}

	/**
	 * One bullet line, appended on its own — for a rating-service submit or
	 * poll callback landing on a tick that is not this town's own dawn ({@code
	 * DawnLoop.submitAndPoll}, {@code applyReviewPoll}, {@code
	 * applyAppraisalPoll}), and for a Tier change a promotion Visit granted
	 * ({@code DawnLoop.finish}, after {@code Promotion.grant}).
	 */
	public static void event(TownState state, String tag, String text) {
		Config cfg = ModConfig.get();
		if (!cfg.bool("audit.enabled")) {
			return;
		}
		try {
			Path dir = townDir(state);
			Files.createDirectories(dir);
			writeReadmeIfMissing(dir);
			rollIfNeeded(dir, cfg, state.town.lastDawn());
			append(dir, List.of(new AuditEvent(tag, text).line()));
		} catch (IOException | RuntimeException e) {
			LOG.warn("{}: could not write the audit trail: {}", state.town.name(), e.toString());
		}
	}

	// ---- the state line ------------------------------------------------------

	/** "Tier, Claim, residents, Households, ledger marks, Treasury units, granary points, Safety/Provisions/Shelter levels, Score with its five dimensions, change hash." */
	private static String stateLine(TownState state, TownDawn.Result result) {
		ifybi.rules.domain.Town town = state.town;
		Score score = town.score();
		String safety = levelOf(result, "safety");
		String provisions = levelOf(result, "provisions");
		String shelter = levelOf(result, "shelter");
		return String.format(Locale.ROOT,
				"Tier %s | claim %d columns %s | residents %d | households %d | ledger %.2f marks | "
						+ "treasury %d units | "
						+ "granary %.1f pts | Safety %s | Provisions %s | Shelter %s | "
						+ "Score %.0f (Safety %.0f, Roads %.0f, Housing %.0f, Work %.0f, Beauty %.0f) | "
						+ "changeHash %d",
				town.tier().key(), town.claim().area(), town.claim().sealed() ? "sealed" : "open",
				town.residentCount(), town.households().size(),
				town.ledger().marks(), town.ledger().treasuryUnits(),
				town.needs().granaryHungerPoints(), safety, provisions, shelter, score.total(),
				score.safety(), score.roads(), score.housing(), score.work(), score.beauty(),
				town.changeHash());
	}

	private static String levelOf(TownDawn.Result result, String key) {
		NeedLevel level = result.needLevels().get(key);
		return level == null ? "-" : level.name().toLowerCase(Locale.ROOT);
	}

	// ---- plots.md --------------------------------------------------------

	private static void rewritePlots(Path dir, TownState state) throws IOException {
		StringBuilder out = new StringBuilder();
		out.append("# Plots\n\n");
		out.append("Rewritten every dawn; the current state of every Plot, before the timeline in ")
				.append("[dawns.md](dawns.md).\n\n");

		List<Plot> houses = new ArrayList<>();
		List<Plot> workplaces = new ArrayList<>();
		List<Plot> mines = new ArrayList<>();
		for (Plot plot : state.town.plots().values()) {
			if (plot.isHouse()) {
				houses.add(plot);
			} else if (plot.kind() == PlotKind.MINE) {
				mines.add(plot);
			} else {
				workplaces.add(plot);
			}
		}

		if (houses.isEmpty() && workplaces.isEmpty() && mines.isEmpty()) {
			out.append("No Plots yet.\n");
		}
		if (!houses.isEmpty()) {
			out.append("## Houses\n\n");
			out.append("| Plot | Name | Certified | Grade | Capacity | Rent | Appeal | "
					+ "Last Appraisal | Last Inspected | Faults |\n");
			out.append("|---|---|---|---|---|---|---|---|---|---|\n");
			for (Plot plot : houses) {
				houseRow(out, state, plot);
			}
			out.append("\n");
		}
		if (!workplaces.isEmpty()) {
			out.append("## Workplaces\n\n");
			out.append("| Plot | Name | Job | Certified | Grade | Capacity | Wage | "
					+ "Last Inspected | Faults |\n");
			out.append("|---|---|---|---|---|---|---|---|---|\n");
			for (Plot plot : workplaces) {
				workplaceRow(out, state, plot);
			}
			out.append("\n");
		}
		if (!mines.isEmpty()) {
			out.append("## Mines\n\n");
			out.append("| Plot | Name | Product | Certified | Grade | Capacity | Wage | "
					+ "Last Inspected | Faults |\n");
			out.append("|---|---|---|---|---|---|---|---|---|\n");
			for (Plot plot : mines) {
				mineRow(out, state, plot);
			}
			out.append("\n");
		}

		writeAtomically(dir.resolve(PLOTS), out.toString());
	}

	private static void houseRow(StringBuilder out, TownState state, Plot plot) {
		PlotWorld world = state.plotWorlds.get(plot.id());
		int neutral = ModConfig.get().i("agent.appeal.neutral");
		String appeal = plot.appraisal() == null ? "-"
				: String.valueOf(plot.appraisal().appealOrNeutral(neutral));
		String lastAppraisal = plot.appraisal() == null || plot.appraisal().appraisedOn() == null
				? "-" : String.valueOf(plot.appraisal().appraisedOn());
		String rent = plot.certified() && plot.certification().rentRange() != null
				? range(plot.certification().rentRange()) : "-";
		out.append("| ").append(shortId(plot.id())).append(" | ")
				.append(world == null ? "-" : escape(world.name())).append(" | ")
				.append(plot.certified() ? "yes" : "no").append(" | ")
				.append(plot.certified() ? plot.grade() : "-").append(" | ")
				.append(plot.certified() ? plot.capacity() : "-").append(" | ")
				.append(rent).append(" | ").append(appeal).append(" | ")
				.append(lastAppraisal).append(" | ")
				.append(lastInspected(world)).append(" | ")
				.append(faults(state, plot.id())).append(" |\n");
	}

	private static void workplaceRow(StringBuilder out, TownState state, Plot plot) {
		PlotWorld world = state.plotWorlds.get(plot.id());
		String wage = plot.certified() && plot.certification().wageRange() != null
				? range(plot.certification().wageRange()) : "-";
		out.append("| ").append(shortId(plot.id())).append(" | ")
				.append(world == null ? "-" : escape(world.name())).append(" | ")
				.append(plot.job() == null ? "-" : plot.job().name().toLowerCase(Locale.ROOT))
				.append(" | ").append(plot.certified() ? "yes" : "no").append(" | ")
				.append(plot.certified() ? plot.grade() : "-").append(" | ")
				.append(plot.certified() ? plot.capacity() : "-").append(" | ")
				.append(wage).append(" | ").append(lastInspected(world)).append(" | ")
				.append(faults(state, plot.id())).append(" |\n");
	}

	private static void mineRow(StringBuilder out, TownState state, Plot plot) {
		PlotWorld world = state.plotWorlds.get(plot.id());
		String wage = plot.certified() && plot.certification().wageRange() != null
				? range(plot.certification().wageRange()) : "-";
		out.append("| ").append(shortId(plot.id())).append(" | ")
				.append(world == null ? "-" : escape(world.name())).append(" | ")
				.append(plot.product() == null ? "-" : plot.product().key()).append(" | ")
				.append(plot.certified() ? "yes" : "no").append(" | ")
				.append(plot.certified() ? plot.grade() : "-").append(" | ")
				.append(plot.certified() ? plot.capacity() : "-").append(" | ")
				.append(wage).append(" | ").append(lastInspected(world)).append(" | ")
				.append(faults(state, plot.id())).append(" |\n");
	}

	private static String lastInspected(PlotWorld world) {
		return world == null || world.lastInspectedOn() == null ? "-"
				: String.valueOf(world.lastInspectedOn());
	}

	private static String faults(TownState state, UUID plotId) {
		PlotReport report = state.reports.get(plotId);
		if (report == null || report.faults().isEmpty()) {
			return "-";
		}
		return escape(String.join("; ", report.faults()));
	}

	private static String range(Range r) {
		return String.format(Locale.ROOT, "%.0f-%.0f", r.min(), r.max());
	}

	private static String escape(String s) {
		return s == null ? "" : s.replace("|", "\\|").replace("\n", " ");
	}

	// ---- README ------------------------------------------------------------

	private static void writeReadmeIfMissing(Path dir) throws IOException {
		Path readme = dir.resolve(README);
		if (Files.isRegularFile(readme)) {
			return;
		}
		String text = "# Audit trail\n\n"
				+ "This folder is a walkable record of what the Inspector, the Agent and the "
				+ "Reviewer decided for this town, over time, so a problem in a grade, an "
				+ "Appraisal, or a Review can be found and dated.\n\n"
				+ "- **dawns.md** \u2014 one section per dawn, oldest first: the town's state that "
				+ "day, then every event that happened. Rolls over at `audit.maxFileBytes` into "
				+ "`dawns-<first day>-<last day>.md`.\n"
				+ "- **plots.md** \u2014 rewritten every dawn: the current state of every Plot, so a "
				+ "reader sees where the town stands before opening the timeline.\n\n"
				+ "## Tags\n\n"
				+ "Every event line is prefixed with one of these, so `grep` finds every "
				+ "occurrence of a kind of event across every dawn:\n\n"
				+ "- `[inspect]` \u2014 the Inspector's checklist: plot, kind, pass or fail, grade, "
				+ "capacity, faults, rent or wage range, requested or a spot check.\n"
				+ "- `[agent]` \u2014 the Agent's visit: plot, booked day, outcome, Appeal and rent "
				+ "maximum before and after, the advice sentence, the rating-service job id.\n"
				+ "- `[review]` \u2014 the Reviewer's Visit: the dimension table before and after, "
				+ "beauty, whether partial, the change hash judged, the Notebook, the verdict, "
				+ "the rating-service job id.\n"
				+ "- `[rating]` \u2014 a submission to, or a poll of, the rating service: the job id, "
				+ "so this folder joins the service's own audit trail on it.\n"
				+ "- `[arrive]` / `[leave]` \u2014 Households moving in or out, with the reason.\n"
				+ "- `[promote]` \u2014 a Tier change.\n"
				+ "- `[notice]` \u2014 every other notice posted to the town.\n";
		Files.writeString(readme, text, StandardCharsets.UTF_8);
	}

	// ---- file plumbing -------------------------------------------------------

	private static Path townDir(TownState state) {
		MinecraftServer server = Towns.server();
		Path worldRoot = server.getWorldPath(LevelResource.ROOT);
		return worldRoot.resolve("ifybi").resolve("audit").resolve(folderName(state));
	}

	/** {@code <town-name-slug>-<town8>}, so a renamed town keeps its folder. */
	private static String folderName(TownState state) {
		String slug = state.town.name().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
				.replaceAll("^-+|-+$", "");
		if (slug.isEmpty()) {
			slug = "town";
		}
		return slug + "-" + town8(state.id);
	}

	private static String town8(UUID id) {
		String s = id.toString();
		return s.substring(0, Math.min(8, s.length()));
	}

	private static String shortId(UUID id) {
		return town8(id);
	}

	private static void append(Path dir, List<String> lines) throws IOException {
		StringBuilder out = new StringBuilder();
		for (String line : lines) {
			out.append(line).append('\n');
		}
		Files.writeString(dir.resolve(DAWNS), out.toString(), StandardCharsets.UTF_8,
				StandardOpenOption.CREATE, StandardOpenOption.APPEND);
	}

	private static void rollIfNeeded(Path dir, Config cfg, int today) {
		Path dawns = dir.resolve(DAWNS);
		try {
			if (!Files.isRegularFile(dawns) || Files.size(dawns) < cfg.i("audit.maxFileBytes")) {
				return;
			}
			int firstDay = firstDayIn(dawns);
			Path rolled = dir.resolve("dawns-" + firstDay + "-" + today + ".md");
			Files.move(dawns, rolled, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOG.warn("Could not roll over {}: {}", dawns, e.toString());
		}
	}

	private static int firstDayIn(Path dawns) throws IOException {
		for (String line : Files.readAllLines(dawns, StandardCharsets.UTF_8)) {
			if (line.startsWith("## Day ")) {
				String rest = line.substring("## Day ".length()).trim();
				int space = rest.indexOf(' ');
				String number = space < 0 ? rest : rest.substring(0, space);
				try {
					return Integer.parseInt(number.trim());
				} catch (NumberFormatException ignored) {
					// keep scanning
				}
			}
		}
		return 0;
	}

	/** {@code <world>/ifybi/audit/<town-name-slug>-<town8>/}: exposed for a GameTest. */
	public static Path directory(TownState state) {
		return townDir(state);
	}

	/** Write plots.md by temp file then atomic move (TownStore's own pattern). */
	private static void writeAtomically(Path target, String text) throws IOException {
		Path dir = target.getParent();
		Files.createDirectories(dir);
		Path temp = Files.createTempFile(dir, target.getFileName().toString(), ".tmp");
		try {
			Files.writeString(temp, text, StandardCharsets.UTF_8);
			try {
				Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE,
						StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}
}
