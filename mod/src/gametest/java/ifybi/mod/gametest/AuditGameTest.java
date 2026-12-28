package ifybi.mod.gametest;

import ifybi.mod.audit.Audit;
import ifybi.mod.state.TownState;
import ifybi.rules.domain.Review;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Layer 2 for the audit trail (docs/07-testing.md, "Audit trail"):
 * {@code ifybi.mod.audit.Audit} writes plain Markdown under the world save,
 * followed here the same way {@code RatingGameTest} follows the rating
 * service — a real dawn, a real {@link FakeRatingService} where one is
 * needed, and the files read back off disk rather than trusted from memory.
 *
 * <p>Shares {@code RatingGameTest}'s own hazard: every GameTest in the batch
 * advances the one shared world clock (its class javadoc explains why), so a
 * Visit or an Appraisal here is scheduled with the same wide, generous lead
 * time and due day that class uses, for the same reason.
 */
public class AuditGameTest {

	private static final int WIDE_LEAD_DAYS = 150;
	private static final int VISIT_DAYS_OUT = 100;

	private static Map<String, Object> ratingConfig(FakeRatingService service) {
		return Map.of("rating.url", service.url(), "rating.key", "test-key",
				"rating.leadDays", WIDE_LEAD_DAYS);
	}

	// ---------------------------------------------------------------- inspect

	/**
	 * A certified House's dawn writes an {@code [inspect]} line naming its
	 * Grade, and a row for it in {@code plots.md} (Step (i)).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:audit_inspect", maxTicks = 8000,
			setupTicks = 40)
	public void aCertifiedHouseWritesAnInspectLineAndAPlotsRow(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		UUID[] houseId = new UUID[1];
		long[] day = {0};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> {
					helper.assertTrue(Scenes.town(helper) != null,
							Component.literal("no Town was founded"));
					houseId[0] = Scenes.markHouse(helper, player);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					var plot = Scenes.town(helper).town.plots().get(houseId[0]);
					helper.assertTrue(plot != null && plot.certified(), Component.literal(
							"the House was not certified after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState state = Scenes.town(helper);
					var plot = state.town.plots().get(houseId[0]);
					String shortId = shortId(houseId[0]);
					String dawns = read(Audit.directory(state).resolve("dawns.md"));
					helper.assertTrue(dawns.contains("[inspect]"), Component.literal(
							"no [inspect] line in dawns.md:\n" + dawns));
					helper.assertTrue(dawns.contains("[inspect] " + shortId), Component.literal(
							"no [inspect] line for " + shortId + " in dawns.md:\n" + dawns));
					helper.assertTrue(dawns.contains("grade=" + plot.grade()), Component.literal(
							"no grade=" + plot.grade() + " in dawns.md:\n" + dawns));
					String plots = read(Audit.directory(state).resolve("plots.md"));
					helper.assertTrue(plots.contains(shortId), Component.literal(
							"no row for " + shortId + " in plots.md:\n" + plots));
					helper.assertTrue(plots.contains("| yes | " + plot.grade() + " |"),
							Component.literal("no certified grade row in plots.md:\n" + plots));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------------ score

	/** The state line's Score matches the town's own Score (Step (v)). */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:audit_score", maxTicks = 8000,
			setupTicks = 40)
	public void theStateLinesScoreMatchesTheTownsScore(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(day[0] >= 2, Component.literal("waiting for a second dawn"));
				})
				// The dawn lands on the server thread a tick or so after it is
				// asked for, and its audit line with it: wait for the line.
				.thenWaitUntil(() -> {
					TownState state = Scenes.town(helper);
					String expected = String.format(Locale.ROOT, "Score %.0f",
							state.town.score().total());
					String dawns = read(Audit.directory(state).resolve("dawns.md"));
					helper.assertTrue(dawns.contains(expected), Component.literal(
							"no \"" + expected + "\" in dawns.md:\n" + dawns));
				})
				.thenSucceed();
	}

	// ----------------------------------------------------------------- review

	/**
	 * With the {@link FakeRatingService} returning {@code done}, a Visit
	 * writes a {@code [review]} line carrying beauty before and after and the
	 * job id, and a Notebook line; the {@code [rating]} submit and poll lines
	 * name the same job id (Step (ii)).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:audit_review", maxTicks = 8000,
			setupTicks = 40)
	public void aRatedVisitWritesAReviewLineAndMatchingRatingLines(GameTestHelper helper) {
		FakeRatingService service = fakeService();
		ServerPlayer player = Scenes.setUp(helper, ratingConfig(service));
		long[] day = {0};
		String[] jobId = {null};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> {
					helper.assertTrue(Scenes.town(helper) != null,
							Component.literal("no Town was founded"));
					Scenes.markHouse(helper, player);
					TownState town = Scenes.town(helper);
					int today = town.town.lastDawn();
					town.town = town.town.withNextVisitOn(today + VISIT_DAYS_OUT);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(!service.reviewSubmissions.isEmpty(), Component.literal(
							"no Review submitted after " + day[0] + " dawn(s)"));
				})
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper).ratingJob != null,
						Component.literal("the Review job never landed on the server thread")))
				.thenExecute(() -> {
					jobId[0] = Scenes.town(helper).ratingJob.jobId();
					service.answerReview(jobId[0], doneReviewJson());
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					Review review = Scenes.town(helper).town.review();
					helper.assertTrue(review != null && !review.partial(), Component.literal(
							"no rated Review after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState state = Scenes.town(helper);
					String dawns = read(Audit.directory(state).resolve("dawns.md"));
					helper.assertTrue(dawns.contains("[review]"), Component.literal(
							"no [review] line in dawns.md:\n" + dawns));
					helper.assertTrue(dawns.contains("beauty "), Component.literal(
							"no beauty in the [review] line:\n" + dawns));
					helper.assertTrue(dawns.contains("job=" + jobId[0]), Component.literal(
							"the [review] line does not name job " + jobId[0] + ":\n" + dawns));
					helper.assertTrue(
							dawns.replace("\n", " ").contains("notebook") && dawns.contains("stone pad"),
							Component.literal("no Notebook line in dawns.md:\n" + dawns));
					helper.assertTrue(dawns.contains("[rating] submit review job=" + jobId[0]),
							Component.literal("no [rating] submit line for " + jobId[0] + ":\n"
									+ dawns));
					helper.assertTrue(dawns.contains("[rating] poll review job=" + jobId[0] + " done"),
							Component.literal("no [rating] poll line for " + jobId[0] + ":\n" + dawns));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------------ agent

	/**
	 * A certified House's Appraisal writes an {@code [agent]} line with
	 * {@code appraised} and the Appeal before and after (Step (iii)).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:audit_agent", maxTicks = 15000,
			setupTicks = 40)
	public void anAppraisalWritesAnAgentLineWithAppealBeforeAndAfter(GameTestHelper helper) {
		FakeRatingService service = fakeService();
		Map<String, Object> config = new java.util.HashMap<>(ratingConfig(service));
		config.put("agent.arrivalDays", VISIT_DAYS_OUT);
		ServerPlayer player = Scenes.setUp(helper, config);
		UUID[] houseId = new UUID[1];
		long[] day = {0};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> {
					helper.assertTrue(Scenes.town(helper) != null,
							Component.literal("no Town was founded"));
					houseId[0] = Scenes.markHouse(helper, player);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					var plot = Scenes.town(helper).town.plots().get(houseId[0]);
					helper.assertTrue(plot != null && plot.certified(), Component.literal(
							"the House was not certified after " + day[0] + " dawn(s)"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(!service.appraisalSubmissions.isEmpty(), Component.literal(
							"no Appraisal submitted after " + day[0] + " dawn(s)"));
				})
				.thenWaitUntil(() -> {
					var plot = Scenes.town(helper).plotWorlds.get(houseId[0]);
					helper.assertTrue(plot != null && plot.appraisalJob() != null, Component.literal(
							"the Appraisal job never landed on the server thread"));
				})
				.thenExecute(() -> {
					String jobId = Scenes.town(helper).plotWorlds.get(houseId[0])
							.appraisalJob().jobId();
					service.answerAppraisal(jobId, doneAppraisalJson());
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					var plot = Scenes.town(helper).town.plots().get(houseId[0]);
					helper.assertTrue(plot != null && plot.appraisal() != null
							&& plot.appraisal().appraised() && !plot.appraisal().advice().isBlank(),
							Component.literal("no Appraisal advice after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState state = Scenes.town(helper);
					String shortId = shortId(houseId[0]);
					String dawns = read(Audit.directory(state).resolve("dawns.md"));
					helper.assertTrue(dawns.contains("[agent] " + shortId), Component.literal(
							"no [agent] line for " + shortId + " in dawns.md:\n" + dawns));
					helper.assertTrue(dawns.contains("appraised"), Component.literal(
							"no \"appraised\" outcome in dawns.md:\n" + dawns));
					helper.assertTrue(dawns.contains("appeal=50->54"), Component.literal(
							"no Appeal before->after in dawns.md:\n" + dawns));
				})
				.thenSucceed();
	}

	// --------------------------------------------------------------- disabled

	/** {@code audit.enabled = false} writes nothing (Step (iv)). */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:audit_disabled", maxTicks = 8000,
			setupTicks = 40)
	public void auditDisabledWritesNothing(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper, Map.of("audit.enabled", false));
		UUID[] houseId = new UUID[1];
		long[] day = {0};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> {
					helper.assertTrue(Scenes.town(helper) != null,
							Component.literal("no Town was founded"));
					houseId[0] = Scenes.markHouse(helper, player);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					var plot = Scenes.town(helper).town.plots().get(houseId[0]);
					helper.assertTrue(plot != null && plot.certified(), Component.literal(
							"the House was not certified after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState state = Scenes.town(helper);
					Path dir = Audit.directory(state);
					helper.assertTrue(Files.notExists(dir), Component.literal(
							"the audit folder exists with audit.enabled = false: " + dir));
				})
				.thenSucceed();
	}

	// ---------------------------------------------------------------- helpers

	private static FakeRatingService fakeService() {
		try {
			return new FakeRatingService();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String shortId(UUID id) {
		String text = id.toString();
		return text.substring(0, Math.min(8, text.length()));
	}

	/**
	 * The file as it stands, or an empty string while it does not exist yet: a
	 * wait loop that reads the trail before the first dawn has written it must
	 * see "not there yet" as an assertion to retry, never as an exception, which
	 * would take the whole GameTest server down with it.
	 */
	private static String read(Path file) {
		if (!Files.exists(file)) {
			return "";
		}
		try {
			return Files.readString(file, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String doneReviewJson() {
		return "{\"status\":\"done\","
				+ "\"rubric\":{\"palette\":15,\"silhouette\":10,\"detail\":8,"
				+ "\"landscaping\":5,\"layout\":12},"
				+ "\"feedback\":\"A tidy hamlet with room to grow.\","
				+ "\"notes\":[{\"section\":\"0,0\",\"text\":\"A single house on a "
				+ "stone pad, unlit path.\"}],"
				+ "\"renders\":{}}";
	}

	private static String doneAppraisalJson() {
		return "{\"status\":\"done\","
				+ "\"rubric\":{\"facade\":15,\"materials\":12,\"roof\":10,\"detail\":8,"
				+ "\"grounds\":9},"
				+ "\"advice\":\"The bay window sells it; the cobblestone side wall "
				+ "drags it down.\"}";
	}
}
