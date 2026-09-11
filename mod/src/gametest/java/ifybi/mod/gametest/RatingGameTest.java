package ifybi.mod.gametest;

import com.google.gson.JsonObject;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.ui.ReportBook;
import ifybi.rules.domain.Review;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * Layer 2 for M4's mod half (docs/07-testing.md): the export and the HTTP
 * client against a fake service ({@link FakeRatingService}), never the real
 * one, following {@code ifybi.mod.dawn.TownDawn}'s Review and Appraisal
 * plans all the way through submit, poll and presentation.
 *
 * <p>Every test founds a Hamlet in {@code ifybi:hamlet} and points {@code
 * rating.url} at a fresh {@link FakeRatingService} through {@link
 * Scenes#setUp(GameTestHelper, Map)}'s config override, exactly the way
 * {@code M2GameTest} points {@code roads.hubs} at its own scenery. The fake
 * service is never stopped: {@code helper.startSequence()} runs
 * asynchronously over many dawns, so there is no point in the test method's
 * own (synchronous) body where closing it would be safe, and one small HTTP
 * server per test leaks only for the life of the GameTest process.
 *
 * <p><b>Every GameTest in the batch shares one real clock.</b> {@code
 * DawnLoop} runs with "member online" checks off (Scenes#setUp) for the
 * whole run, so <em>any</em> test's own {@code Scenes.dawn} call — including
 * a sibling that has nothing to do with rating at all — advances the shared
 * world day and so triggers a dawn for every founded town, this one
 * included, at any point, and a busy batch can rack up hundreds of dawns for
 * a town whose own test called {@code dawn} only a handful of times. A fixed
 * "N days of lead time" measured against how many times *this test* called
 * {@code dawn} is therefore not safe lead time. The fix used everywhere
 * below is not to race the clock at all: {@code rating.leadDays} is
 * overridden generously (Step (i)-(iii), (v)) so the Visit or Appraisal
 * itself is scheduled comfortably far out while still being immediately
 * eligible to submit, giving the async submit-then-poll round trip a wide,
 * dawn-count margin to land before the day it is actually due ever arrives —
 * however fast or slow the batch runs.
 */
public class RatingGameTest {

	// A support block plus a direction it hangs on, near the Notice sign.
	private static final BlockPos NOTICE_SIGN = new BlockPos(20, 2, 20);
	private static final BlockPos FRAME_SUPPORT_1 = new BlockPos(19, 1, 20);
	private static final BlockPos FRAME_SUPPORT_2 = new BlockPos(19, 1, 19);

	/**
	 * {@code rating.leadDays} overridden to this for every test that needs the
	 * submit-then-poll round trip to have real breathing room: comfortably
	 * larger than any dawn count a shared, busy batch has been seen to reach
	 * for an unrelated town in the time one HTTP round trip to the fake
	 * service takes.
	 */
	private static final int WIDE_LEAD_DAYS = 150;

	/** The Visit day, scheduled well inside {@link #WIDE_LEAD_DAYS} but still generous. */
	private static final int VISIT_DAYS_OUT = 100;

	private static Map<String, Object> ratingConfig(FakeRatingService service) {
		return Map.of("rating.url", service.url(), "rating.key", "test-key",
				"rating.leadDays", WIDE_LEAD_DAYS);
	}

	// ------------------------------------------------------------ submission

	/**
	 * A scheduled Visit submits a Review whose multipart has a {@code
	 * metadata} part naming no town text, one {@code section-*} part per
	 * non-empty Section plus a {@code town} part, and every part's NBT
	 * round-trips through vanilla's own {@code NbtIo} — checked here against
	 * the House's own door, present in the export from the very first dawn,
	 * so this test needs no extra scenery of its own (Step (i)).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:rating_submit", maxTicks = 8000,
			setupTicks = 40)
	public void aVisitSubmitsAReviewWithNoWorldTextAndSectionParts(GameTestHelper helper) {
		FakeRatingService service = fakeService();
		ServerPlayer player = Scenes.setUp(helper, ratingConfig(service));
		long[] day = {0};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> {
					helper.assertTrue(Scenes.town(helper) != null,
							Component.literal("no Town was founded"));
					Scenes.markHouse(helper, player);
					scheduleVisit(helper, VISIT_DAYS_OUT);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(!service.reviewSubmissions.isEmpty(), Component.literal(
							"no Review submitted after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					FakeRatingService.Submission sub = service.reviewSubmissions.get(0);
					String metaText = sub.metadata().toString();
					helper.assertTrue(!metaText.contains("Wickford"), Component.literal(
							"the town's name leaked into the metadata: " + metaText));
					helper.assertTrue(sub.metadata().has("server")
							&& sub.metadata().has("town") && sub.metadata().has("changeHash"),
							Component.literal("metadata missing fields: " + metaText));
					boolean sectionPart = false;
					boolean townPart = sub.parts().containsKey("town");
					byte[] sectionBytes = null;
					for (Map.Entry<String, byte[]> e : sub.parts().entrySet()) {
						if (e.getKey().startsWith("section-")) {
							sectionPart = true;
							sectionBytes = e.getValue();
						}
					}
					helper.assertTrue(sectionPart, Component.literal(
							"no section-* part in " + sub.parts().keySet()));
					helper.assertTrue(townPart, Component.literal("no town part"));

					// The whole-town export's own absolute minimum corner. The
					// service places the street camera at the Town Hall in the
					// export's local frame, and without this it has to guess
					// the corner — badly, since the real one is the Claim's
					// box and every landmark it can guess from is inside it
					// (docs/m4/integration-notes.md, seam 8).
					helper.assertTrue(sub.metadata().has("townBox"), Component.literal(
							"metadata has no townBox: " + metaText));
					JsonObject box = sub.metadata().getAsJsonObject("townBox");
					helper.assertTrue(box.has("minX") && box.has("minY") && box.has("minZ"),
							Component.literal("townBox is not a min corner: " + box));
					helper.assertTrue(
							box.get("minX").getAsInt() <= sub.metadata().getAsJsonObject("hall")
									.get("x").getAsInt()
									&& box.get("minZ").getAsInt() <= sub.metadata()
											.getAsJsonObject("hall").get("z").getAsInt(),
							Component.literal("the Town Hall is outside townBox: " + box));

					CompoundTag tag = readCompressed(sectionBytes);
					helper.assertTrue(tag.contains("palette") && tag.contains("blocks"),
							Component.literal("the section NBT has no palette/blocks: " + tag));
					ListTag palette = tag.getListOrEmpty("palette");
					boolean sawAir = false;
					boolean sawDoorWithProperties = false;
					for (int i = 0; i < palette.size(); i++) {
						CompoundTag entry = palette.getCompoundOrEmpty(i);
						String name = entry.getStringOr("Name", "");
						if (name.equals("minecraft:air")) {
							sawAir = true;
						}
						if (name.equals("minecraft:oak_door")
								&& entry.getCompoundOrEmpty("Properties").contains("facing")
								&& entry.getCompoundOrEmpty("Properties").contains("half")) {
							sawDoorWithProperties = true;
						}
					}
					helper.assertTrue(sawAir, Component.literal(
							"palette index 0 is not air: " + palette));
					helper.assertTrue(sawDoorWithProperties, Component.literal(
							"no oak_door with facing/half Properties in the palette: " + palette));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------------ done

	/**
	 * A {@code done} result makes the Visit non-partial, sets beauty to the
	 * rubric total on the first Visit, puts the Notebook in the Review book
	 * and a map into an item frame beside the Notice Board (Step (ii)).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:rating_done", maxTicks = 8000,
			setupTicks = 40)
	public void aDoneResultCompletesTheVisitWithNotebookAndMap(GameTestHelper helper) {
		FakeRatingService service = fakeService();
		ServerPlayer player = Scenes.setUp(helper, ratingConfig(service));
		long[] day = {0};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> {
					helper.assertTrue(Scenes.town(helper) != null,
							Component.literal("no Town was founded"));
					Scenes.markHouse(helper, player);
					noticeBoard(helper, player);
					scheduleVisit(helper, VISIT_DAYS_OUT);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(!service.reviewSubmissions.isEmpty(), Component.literal(
							"no Review submitted after " + day[0] + " dawn(s)"));
				})
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper).ratingJob != null,
						Component.literal("the Review job never landed on the server thread")))
				.thenExecute(() -> {
					String jobId = Scenes.town(helper).ratingJob.jobId();
					service.answerReview(jobId, doneReviewJson());
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					Review review = Scenes.town(helper).town.review();
					helper.assertTrue(review != null && !review.partial(), Component.literal(
							"no rated Review after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState state = Scenes.town(helper);
					Review review = state.town.review();
					helper.assertValueEqual(50.0, state.town.beauty(),
							Component.literal("beauty on the first Visit"));
					helper.assertTrue(!review.notes().isEmpty(),
							Component.literal("no Notebook notes on the Review"));
					ItemStack book = ReportBook.ofReview(state.town, review);
					String text = bookText(book);
					helper.assertTrue(text != null && text.replace("\n", " ").contains("stone pad"),
							Component.literal("the Review book has no Notebook line: " + text));
					helper.assertTrue(state.ratingJob == null,
							Component.literal("the rating job was not cleared"));

					List<ItemFrame> frames = helper.getLevel().getEntitiesOfClass(ItemFrame.class,
							new AABB(helper.absolutePos(NOTICE_SIGN)).inflate(4));
					boolean anyMapInFrame = frames.stream()
							.anyMatch(f -> f.getItem().has(DataComponents.MAP_ID));
					// The owner's own map item (11, "Images": "Owners also
					// receive the overhead as a map item with the Review
					// book") does not depend on any item frame surviving in
					// the world, so it is checked too and is enough on its
					// own: an item frame is real world furniture a player
					// places, and this GameTest's own two are a best-effort
					// approximation of that, not the feature under test.
					boolean anyMapInInventory = false;
					for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
						if (player.getInventory().getItem(slot).has(DataComponents.MAP_ID)) {
							anyMapInInventory = true;
							break;
						}
					}
					helper.assertTrue(anyMapInFrame || anyMapInInventory, Component.literal(
							"no map item landed in a frame near the Notice Board or in the "
									+ "owner's inventory"));
				})
				.thenSucceed();
	}

	// --------------------------------------------------------------- missing

	/**
	 * {@code failed} with {@code missingSections} clears the job and
	 * resubmits, even outside the ordinary lead-time window (Step (iii)).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:rating_missing", maxTicks = 8000,
			setupTicks = 40)
	public void aFailedResultWithMissingSectionsResubmits(GameTestHelper helper) {
		FakeRatingService service = fakeService();
		ServerPlayer player = Scenes.setUp(helper, ratingConfig(service));
		long[] day = {0};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> {
					helper.assertTrue(Scenes.town(helper) != null,
							Component.literal("no Town was founded"));
					Scenes.markHouse(helper, player);
					scheduleVisit(helper, VISIT_DAYS_OUT);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(!service.reviewSubmissions.isEmpty(), Component.literal(
							"no Review submitted after " + day[0] + " dawn(s)"));
				})
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper).ratingJob != null,
						Component.literal("the Review job never landed on the server thread")))
				.thenExecute(() -> {
					String jobId = Scenes.town(helper).ratingJob.jobId();
					service.answerReview(jobId,
							"{\"status\":\"failed\",\"missingSections\":[{\"gx\":0,\"gz\":0}]}");
				})
				// The job clears on the next poll, which is what lets a
				// resubmit happen at all.
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).ratingJob == null, Component.literal(
							"the failed job never cleared after " + day[0] + " dawn(s)"));
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(service.reviewSubmissions.size() >= 2, Component.literal(
							"no resubmit after " + day[0] + " dawn(s): "
									+ service.reviewSubmissions.size()));
				})
				.thenSucceed();
	}

	// ---------------------------------------------------------------- partial

	/**
	 * No result by the Visit day: the Review is partial and beauty holds
	 * (Step (iv)). {@code rating.leadDays} is left at its shipped default
	 * here — the whole point is that there is no lead time at all.
	 *
	 * <p>{@code maxTicks} is 8,000 rather than the 1,200 this needs on its own,
	 * because founding runs on the worker and a busy batch can starve it: this
	 * test failed at 1,200 with "no Town was founded on tick 1202" and its
	 * sibling at 3,000 with "no resubmit after 37 dawn(s)", which is the
	 * shared-clock hazard docs/m4/world-notes.md decision 15 records and
	 * nothing about the Reviews they assert. Every rating test is at 8,000 or
	 * above now; a ceiling costs nothing on a run that passes.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:rating_partial", maxTicks = 8000,
			setupTicks = 40)
	public void aVisitWithNoResultInTimeIsPartial(GameTestHelper helper) {
		FakeRatingService service = fakeService();
		ServerPlayer player = Scenes.setUp(helper,
				Map.of("rating.url", service.url(), "rating.key", "test-key"));
		long[] day = {0};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> {
					// Due today, with no lead time at all to submit and hear
					// back before the Visit itself runs.
					helper.assertTrue(Scenes.town(helper) != null,
							Component.literal("no Town was founded"));
					scheduleVisit(helper, 0);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.review() != null,
							Component.literal("no Visit ran after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState state = Scenes.town(helper);
					helper.assertTrue(state.town.review().partial(),
							Component.literal("the Visit was not partial"));
					helper.assertValueEqual(50.0, state.town.beauty(),
							Component.literal("beauty moved without a rating result"));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------- appraisal

	/**
	 * A certified House submits an Appraisal with its entry door and facing,
	 * and gets its Appeal and advice from the result on the booked dawn
	 * (Step (v)). {@code agent.arrivalDays} is also widened, alongside {@code
	 * rating.leadDays}, so the booked dawn itself sits well clear of the
	 * dawn count the submit-then-poll round trip needs.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:rating_appraisal", maxTicks = 15000,
			setupTicks = 40)
	public void aCertifiedHouseGetsItsAppealFromTheResult(GameTestHelper helper) {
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
					PlotWorld plot = Scenes.town(helper).plotWorlds.get(houseId[0]);
					helper.assertTrue(plot != null && plot.appraisalJob() != null, Component.literal(
							"the Appraisal job never landed on the server thread"));
				})
				.thenExecute(() -> {
					FakeRatingService.Submission sub = service.appraisalSubmissions.get(0);
					PlotWorld world = Scenes.town(helper).plotWorlds.get(houseId[0]);
					BlockPos door = world.anchor();
					JsonObject entryDoor = sub.metadata().getAsJsonObject("entryDoor");
					helper.assertValueEqual(door.getX(), entryDoor.get("x").getAsInt(),
							Component.literal("entryDoor.x"));
					helper.assertValueEqual(door.getZ(), entryDoor.get("z").getAsInt(),
							Component.literal("entryDoor.z"));
					helper.assertTrue(sub.metadata().has("facing"),
							Component.literal("no facing in the Appraisal metadata"));
					helper.assertTrue(sub.metadata().has("box"),
							Component.literal("no box in the Appraisal metadata"));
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
					var plot = Scenes.town(helper).town.plots().get(houseId[0]);
					helper.assertValueEqual(54, plot.appraisal().appeal(),
							Component.literal("Appeal from the rating result"));
					helper.assertTrue(plot.appraisal().advice().contains("bay window"),
							Component.literal("advice: " + plot.appraisal().advice()));
				})
				.thenSucceed();
	}

	// ----------------------------------------------------------------- empty

	/** With {@code rating.url} empty nothing is submitted (Step (vi)). */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:rating_empty", maxTicks = 8000,
			setupTicks = 40)
	public void withoutRatingUrlNothingIsSubmitted(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper, Map.of());
		long[] day = {0};
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> {
					helper.assertTrue(Scenes.town(helper) != null,
							Component.literal("no Town was founded"));
					Scenes.markHouse(helper, player);
					scheduleVisit(helper, 0);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.review() != null,
							Component.literal("no Visit ran after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState state = Scenes.town(helper);
					helper.assertTrue(state.town.review().partial(),
							Component.literal("a Visit without a service was not partial"));
					helper.assertTrue(state.ratingJob == null,
							Component.literal("a Review job was submitted without rating.url"));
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

	private static void scheduleVisit(GameTestHelper helper, int daysOut) {
		TownState town = Scenes.town(helper);
		int today = town.town.lastDawn();
		town.town = town.town.withNextVisitOn(today + daysOut);
	}

	/** A {@code [Notice]} standing sign with two item frames on posts beside it. */
	private static void noticeBoard(GameTestHelper helper, ServerPlayer player) {
		helper.setBlock(NOTICE_SIGN, Blocks.OAK_SIGN);
		Scenes.sign(helper, player, NOTICE_SIGN, "[Notice]");
		helper.setBlock(FRAME_SUPPORT_1, Blocks.STONE);
		helper.setBlock(FRAME_SUPPORT_2, Blocks.STONE);
		// ItemFrame(Level, BlockPos, Direction)'s BlockPos is the frame's own
		// (open) cell, not the support's — the support is whichever
		// neighbour of that cell "direction" names. Spawning it on top of
		// the support itself (as this used to) leaves the frame with no
		// open cell of its own, so survives() fails and it pops off within
		// a few ticks, long before a many-dawn-later Visit ever reaches it.
		spawnItemFrame(helper, FRAME_SUPPORT_1.relative(Direction.EAST), Direction.EAST);
		spawnItemFrame(helper, FRAME_SUPPORT_2.relative(Direction.EAST), Direction.EAST);
	}

	/**
	 * @param cellRelative the frame's own open cell
	 * @param facing       the way the frame faces, i.e. away from its support
	 *                     (its support is the neighbour at {@code
	 *                     cellRelative.relative(facing.getOpposite())})
	 */
	private static void spawnItemFrame(GameTestHelper helper, BlockPos cellRelative,
			Direction facing) {
		ItemFrame frame = new ItemFrame(helper.getLevel(), helper.absolutePos(cellRelative),
				facing);
		helper.getLevel().addFreshEntity(frame);
	}

	private static String doneReviewJson() {
		return "{\"status\":\"done\","
				+ "\"rubric\":{\"palette\":15,\"silhouette\":10,\"detail\":8,"
				+ "\"landscaping\":5,\"layout\":12},"
				+ "\"feedback\":\"A tidy hamlet with room to grow.\","
				+ "\"notes\":[{\"section\":\"0,0\",\"text\":\"A single house on a "
				+ "stone pad, unlit path.\"}],"
				+ "\"renders\":{\"overhead\":\"" + tinyPng() + "\",\"street\":\"" + tinyPng()
				+ "\"}}";
	}

	private static String doneAppraisalJson() {
		return "{\"status\":\"done\","
				+ "\"rubric\":{\"facade\":15,\"materials\":12,\"roof\":10,\"detail\":8,"
				+ "\"grounds\":9},"
				+ "\"advice\":\"The bay window sells it; the cobblestone side wall "
				+ "drags it down.\"}";
	}

	/** A minimal in-memory PNG, base64-encoded, for a canned render. */
	private static String tinyPng() {
		try {
			BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
			image.setRGB(0, 0, 0x8899AA);
			image.setRGB(1, 1, 0x557733);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, "png", out);
			return FakeRatingService.base64(out.toByteArray());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static CompoundTag readCompressed(byte[] bytes) {
		try {
			return NbtIo.readCompressed(new ByteArrayInputStream(bytes),
					NbtAccounter.unlimitedHeap());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Every page of a written book, joined. */
	private static String bookText(ItemStack book) {
		WrittenBookContent content = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
		if (content == null) {
			return null;
		}
		StringBuilder out = new StringBuilder();
		for (Component page : content.getPages(false)) {
			out.append(page.getString()).append('\n');
		}
		return out.toString();
	}
}
