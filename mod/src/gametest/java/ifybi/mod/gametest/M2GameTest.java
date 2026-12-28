package ifybi.mod.gametest;

import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.reader.UnloadedReader;
import ifybi.mod.reader.WorldRouteReader;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.world.Containers;
import ifybi.mod.world.PlotSigns;
import ifybi.mod.world.Promotion;
import ifybi.rules.Config;
import ifybi.rules.claim.RoadLinkRules;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.HouseholdRole;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Review;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.world.Column;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;

/**
 * Layer 2 for M2's world half (docs/07-testing.md): the road link search over
 * the real level, the Reviewer's Visit, promotion, and the per-Tier Building
 * cap.
 *
 * <p>Every test builds its scenery into the {@code ifybi:hamlet} structure
 * with {@link Scenes}, founds the town with a real Charter placement, and
 * drives dawns by moving the world clock, exactly as {@link WorldGameTest}
 * and {@link WorkGameTest} do.
 */
public class M2GameTest {

	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("ifybi/reader");

	// ------------------------------------------------------------------ cost

	/**
	 * Times {@link UnloadedReader#read} over 100 chunks nobody has generated,
	 * far from every GameTest structure on the shared test level, for
	 * docs/m2/world-notes.md's own cost line. Not a correctness test — it only
	 * asserts every chunk answered {@link java.util.Optional#empty()}, which a
	 * never-generated chunk always does (docs/m0/chunk-reads.md).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:read_cost",
			maxTicks = 100, setupTicks = 20)
	public void unloadedChunkReadCostIsLogged(GameTestHelper helper) {
		helper.startSequence()
				.thenExecute(() -> {
					UnloadedReader reader = new UnloadedReader(helper.getLevel());
					int side = 10;
					int baseChunkX = 200_000;
					int baseChunkZ = 200_000;
					int generated = 0;
					long start = System.nanoTime();
					for (int cx = 0; cx < side; cx++) {
						for (int cz = 0; cz < side; cz++) {
							var result = reader.read(new net.minecraft.world.level.ChunkPos(
									baseChunkX + cx, baseChunkZ + cz));
							if (result.isPresent()) {
								generated++;
							}
						}
					}
					long elapsedNanos = System.nanoTime() - start;
					double perChunkMs = elapsedNanos / 1_000_000.0 / (side * side);
					LOG.info("UnloadedReader: {} chunks, {} generated, {} ms total, "
									+ "{} ms/chunk (docs/m0/chunk-reads.md)",
							side * side, generated, elapsedNanos / 1_000_000.0, perChunkMs);
					helper.assertTrue(generated == 0, Component.literal(
							side * side + " chunks 200000,200000 away from every structure "
									+ "were not all ungenerated; " + generated + " were"));
				})
				.thenSucceed();
	}

	// ------------------------------------------------------------- road link

	/**
	 * A road from the plate to a hub column, found by {@link WorldRouteReader}
	 * reading the real, loaded test level (03, "Road link"). The hub is placed
	 * a few steps beyond a short cobblestone spur built inside the Claim, and
	 * {@code roads.hubs} names it.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:road_link",
			maxTicks = 400, setupTicks = 40)
	public void aRoadLinkToAHubIsFound(GameTestHelper helper) {
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, Scenes.setUp(helper)))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.openSky(helper);
					// The hub sits two columns past the last column the Claim
					// itself seals at z=6 (found at runtime rather than assumed,
					// since the fence's exact extent is the template's, not
					// this test's): a road from inside the Claim to a hub
					// outside it, exactly as 03 describes.
					int boundary = lastInsideClaimX(helper, 6);
					int hubX = boundary + 3;
					BlockPos hubAbs = helper.absolutePos(new BlockPos(hubX, 1, 6));
					Map<String, Object> config = Map.of(
							"roads.hubs", List.of("world:" + hubAbs.getX() + ","
									+ hubAbs.getY() + "," + hubAbs.getZ()),
							"roads.hubRadius", 1);
					// Re-asserted atomically with the road, the search and the
					// road: a batch runs several tests' setups side by side in
					// one level (see PuppetGameTest), and the static ModConfig
					// is shared, so the last write before the read below must
					// be this test's own.
					ModConfig.set(Config.defaults().with(config));
					for (int x = 6; x <= hubX; x++) {
						helper.setBlock(new BlockPos(x, 1, 6), Blocks.COBBLESTONE);
					}
					Link result = search(helper);
					helper.assertTrue(result.connected(),
							Component.literal("the road link was not found; Claim ends near x="
									+ boundary));
					helper.assertValueEqual("hub", result.via(),
							Component.literal("via"));
				})
				.thenSucceed();
	}

	/**
	 * The same road with one full-block step partway along it: "a full-block
	 * step, up or down, ends the segment, because a road is walked both ways"
	 * (03, "Road"). {@code endsAt} names the column just before the step.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:road_step",
			maxTicks = 400, setupTicks = 40)
	public void aFullBlockStepBreaksTheLink(GameTestHelper helper) {
		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, Scenes.setUp(helper)))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.openSky(helper);
					int boundary = lastInsideClaimX(helper, 6);
					int stepX = boundary + 1;
					int hubX = boundary + 3;
					BlockPos hubAbs = helper.absolutePos(new BlockPos(hubX, 1, 6));
					Map<String, Object> config = Map.of(
							"roads.hubs", List.of("world:" + hubAbs.getX() + ","
									+ hubAbs.getY() + "," + hubAbs.getZ()),
							"roads.hubRadius", 1);
					ModConfig.set(Config.defaults().with(config));
					for (int x = 6; x <= hubX; x++) {
						helper.setBlock(new BlockPos(x, 1, 6), Blocks.COBBLESTONE);
					}
					// One full block of rise at the column just outside the
					// Claim, plain cobblestone on both sides of it: not a slab
					// or a stair, so the step is not walkable and the segment
					// ends at the Claim's own last road column (03, "Road").
					helper.setBlock(new BlockPos(stepX, 1, 6), Blocks.AIR);
					helper.setBlock(new BlockPos(stepX, 2, 6), Blocks.COBBLESTONE);

					Link result = search(helper);
					helper.assertFalse(result.connected(),
							Component.literal("a full-block step was walked over"));
					helper.assertTrue(result.endsAt() != null,
							Component.literal("no endsAt on an unconnected link"));
					BlockPos end = helper.absolutePos(new BlockPos(boundary, 1, 6));
					helper.assertValueEqual(end.getX(), result.endsAt().x(),
							Component.literal("endsAt x, boundary=" + boundary));
					helper.assertValueEqual(end.getZ(), result.endsAt().z(),
							Component.literal("endsAt z"));
				})
				.thenSucceed();
	}

	/** The largest relative x, at this relative z, the Claim itself contains. */
	private static int lastInsideClaimX(GameTestHelper helper, int z) {
		TownState town = Scenes.town(helper);
		int last = 6;
		for (int x = 6; x <= 20; x++) {
			BlockPos abs = helper.absolutePos(new BlockPos(x, 1, z));
			if (town.town.claim().contains(abs.getX(), abs.getZ())) {
				last = x;
			}
		}
		return last;
	}

	/** Runs {@code RoadLinkRules.search} directly over the loaded level. */
	private static Link search(GameTestHelper helper) {
		return search(helper, false);
	}

	/**
	 * The same search, over a {@link SnapshotReader.Copy} decoded with ({@code
	 * fillFromDisk}) or without ({@link SnapshotReader.Copy#decode()}) the
	 * missing-chunk fill {@link #aDawnReadsUnloadedChunksFromDisk} exercises.
	 * With nothing forced missing the two give the same answer, which is what
	 * that test's own "before" report relies on.
	 */
	private static Link search(GameTestHelper helper, boolean fillFromDisk) {
		Config cfg = ModConfig.get();
		TownState town = Scenes.town(helper);
		BlockPos hall = helper.absolutePos(Scenes.HALL);
		SnapshotReader.Copy copy = SnapshotReader.copy(helper.getLevel(), hall.getX(), hall.getZ(),
				Scenes.SEARCH_BOX);
		var snapshot = fillFromDisk ? copy.decode(helper.getLevel()) : copy.decode();
		WorldRouteReader reader = new WorldRouteReader(helper.getLevel(), snapshot);
		List<Column> hubs = ifybi.mod.world.Hubs.of(helper.getLevel(), cfg);
		return RoadLinkRules.search(cfg, reader, town.town.claim(), town.hallColumn(), hubs,
				List.of(), 1);
	}

	/**
	 * The road report survives half the Claim's own chunks being unloaded, once
	 * the worker fills them back in from disk (docs/m2/integration-notes.md,
	 * "Phase three"). Same scene as {@link #aRoadLinkToAHubIsFound}: a spur road
	 * from the plate to a hub, found by {@link WorldRouteReader} over a {@link
	 * SnapshotReader.Copy} of the Hamlet's own 21-column search box, which spans
	 * several chunks (21 &gt; 16 in both directions).
	 *
	 * <p>{@link SnapshotReader#forceMissing} makes roughly half the box's chunks
	 * (a checkerboard over the chunk grid, not just one) answer {@code null}
	 * from {@code getChunkNow} exactly as an unloaded chunk would, even though
	 * the GameTest framework keeps them loaded; the level is saved first
	 * ({@code save(null, true, false)}, a synchronous flush) so the disk read
	 * {@link ifybi.mod.reader.UnloadedReader} makes for each of those chunks
	 * finds the same content the loaded copy already has, not an empty region
	 * file. The road report from the forced-missing search must be byte-for-
	 * byte the report from the ordinary one: same connectedness, same hub, same
	 * route length and lit share.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:road_link_disk",
			maxTicks = 400, setupTicks = 40)
	public void aDawnReadsUnloadedChunksFromDisk(GameTestHelper helper) {
		Link[] before = new Link[1];
		java.util.Set<net.minecraft.world.level.ChunkPos>[] missingHolder = new java.util.Set[1];

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, Scenes.setUp(helper)))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					Scenes.openSky(helper);
					int boundary = lastInsideClaimX(helper, 6);
					int hubX = boundary + 3;
					BlockPos hubAbs = helper.absolutePos(new BlockPos(hubX, 1, 6));
					Map<String, Object> config = Map.of(
							"roads.hubs", List.of("world:" + hubAbs.getX() + ","
									+ hubAbs.getY() + "," + hubAbs.getZ()),
							"roads.hubRadius", 1);
					ModConfig.set(Config.defaults().with(config));
					for (int x = 6; x <= hubX; x++) {
						helper.setBlock(new BlockPos(x, 1, 6), Blocks.COBBLESTONE);
					}
				})
				.thenExecute(() -> {
					before[0] = search(helper, true);
					helper.assertTrue(before[0].connected(), Component.literal(
							"the road link was not found with every chunk loaded"));

					BlockPos hall = helper.absolutePos(Scenes.HALL);
					int half = Scenes.SEARCH_BOX / 2;
					int minX = hall.getX() - half;
					int maxX = hall.getX() + Scenes.SEARCH_BOX - 1 - half;
					int minZ = hall.getZ() - half;
					int maxZ = hall.getZ() + Scenes.SEARCH_BOX - 1 - half;
					int chunkMinX = minX >> 4;
					int chunkMinZ = minZ >> 4;
					int countX = (maxX >> 4) - chunkMinX + 1;
					int countZ = (maxZ >> 4) - chunkMinZ + 1;
					helper.assertTrue(countX > 1 || countZ > 1, Component.literal(
							"the search box did not span several chunks: " + countX + "x" + countZ));
					java.util.Set<net.minecraft.world.level.ChunkPos> missing =
							new java.util.HashSet<>();
					for (int cx = 0; cx < countX; cx++) {
						for (int cz = 0; cz < countZ; cz++) {
							if (((cx + cz) & 1) == 1) {
								missing.add(new net.minecraft.world.level.ChunkPos(
										chunkMinX + cx, chunkMinZ + cz));
							}
						}
					}
					helper.assertTrue(!missing.isEmpty(),
							Component.literal("no chunk was picked to force missing"));
					missingHolder[0] = missing;
					// Only these chunks, and nothing else in the shared batch
					// level (see PuppetGameTest): write each one's current
					// content into the level's own pending-write map, which
					// ChunkMap.read (UnloadedReader's own read) answers from
					// before it ever opens a region file. The level's one
					// IOWorker only drains a pending write in between its own
					// foreground read tasks, and every other test's own
					// dawn-triggered disk reads (docs/m2/integration-notes.md,
					// "Phase three") keep that queue busy for as long as this
					// whole batched run lasts, so a queued-and-polled write can
					// starve indefinitely (found the hard way: it still had
					// not landed after 4000 ticks); joined here instead, which
					// forces it through right away.
					for (net.minecraft.world.level.ChunkPos pos : missing) {
						saveOneChunk(helper.getLevel(), pos).join();
					}
				})
				.thenExecute(() -> {
					java.util.Set<net.minecraft.world.level.ChunkPos> missing = missingHolder[0];
					SnapshotReader.forceMissing(missing);
					try {
						Link after = search(helper, true);
						helper.assertTrue(after.connected(), Component.literal(
								"the road link was lost once " + missing.size()
										+ " chunk(s) were forced missing and filled from disk"));
						helper.assertValueEqual(before[0].via(), after.via(),
								Component.literal("via"));
						helper.assertValueEqual(before[0].length(), after.length(),
								Component.literal("length"));
						helper.assertValueEqual(before[0].litShare(), after.litShare(),
								Component.literal("litShare"));
						helper.assertValueEqual(before[0].route().size(), after.route().size(),
								Component.literal("route size"));
					} finally {
						// Test-only state on a class shared by the whole batch
						// (see PuppetGameTest); every other scene must see a
						// clean getChunkNow again.
						SnapshotReader.forceMissing(java.util.Set.of());
					}
				})
				.thenSucceed();
	}

	/**
	 * Queue one loaded chunk's current content into the level's own
	 * pending-write map, the same way {@code ChunkMap.save(ChunkAccess)} does
	 * (it is private, so this mirrors its two lines rather than calling it),
	 * without touching any other chunk in the shared batch level. {@link
	 * ifybi.mod.reader.UnloadedReader#read} answers from the pending-write map
	 * first (docs/m0/chunk-reads.md), so a chunk written here reads back
	 * through it as though it had really been saved and unloaded, once the
	 * returned future completes — the caller joins it rather than polling, for
	 * the reason given at the one call site.
	 */
	private static java.util.concurrent.CompletableFuture<Void> saveOneChunk(
			net.minecraft.server.level.ServerLevel level, net.minecraft.world.level.ChunkPos pos) {
		net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunk(pos.x, pos.z);
		net.minecraft.world.level.chunk.storage.SerializableChunkData data =
				net.minecraft.world.level.chunk.storage.SerializableChunkData.copyOf(level, chunk);
		return level.getChunkSource().chunkMap.write(pos, data::write);
	}

	// ---------------------------------------------------------------- review

	/**
	 * A Visit's book names the three lowest-scoring items, from the same
	 * {@link ifybi.rules.domain.Score#lowest()} the dimension table comes from
	 * (08, "The written Review").
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:review",
			maxTicks = 900, setupTicks = 40)
	public void aReviewBookNamesThreeLowestItems(GameTestHelper helper) {
		ServerPlayer player = Scenes.setUp(helper);
		long[] day = {0};

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					TownState town = Scenes.town(helper);
					int today = town.town.lastDawn();
					town.town = town.town.withNextVisitOn(today + 1);
				})
				.thenWaitUntil(() -> {
					Scenes.dawn(helper, day);
					helper.assertTrue(Scenes.town(helper).town.review() != null,
							Component.literal("no Visit ran after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					Review review = Scenes.town(helper).town.review();
					helper.assertValueEqual(3, review.score().lowest().size(),
							Component.literal("lowest items"));
					helper.assertTrue(review.partial(),
							Component.literal("a Visit without the rating service was not partial"));
					String bookText = bookText(player);
					helper.assertTrue(bookText != null,
							Component.literal("no Review book reached the player"));
					for (String line : review.score().lowest()) {
						helper.assertTrue(bookText.contains(line),
								Component.literal("the book is missing '" + line + "': "
										+ bookText));
					}
				})
				.thenSucceed();
	}

	/** Every page of the newest written book in the player's inventory, joined. */
	private static String bookText(ServerPlayer player) {
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			if (!stack.is(Items.WRITTEN_BOOK)) {
				continue;
			}
			WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
			if (content == null) {
				continue;
			}
			StringBuilder out = new StringBuilder();
			for (Component page : content.getPages(false)) {
				out.append(page.getString()).append('\n');
			}
			return out.toString();
		}
		return null;
	}

	// ------------------------------------------------------------- promotion

	/**
	 * A Hamlet that meets every Village requirement is promoted: the fee
	 * leaves the Treasury, the Tier becomes Village, and the Claim is
	 * re-surveyed (09, "The process"). Residents and Workplaces are direct
	 * records, as the task allows; the road link and the one certified House
	 * are real, so the 100%-connectivity requirement is measured, not assumed.
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:promote",
			maxTicks = 900, setupTicks = 40)
	public void aHamletIsPromotedToVillage(GameTestHelper helper) {
		BlockPos hallAbs = helper.absolutePos(Scenes.HALL);
		Map<String, Object> config = Map.of(
				"roads.hubs", List.of("world:" + hallAbs.getX() + "," + hallAbs.getY() + ","
						+ hallAbs.getZ()),
				"roads.hubRadius", 20,
				"tiers.village.searchBox", Scenes.SEARCH_BOX,
				"tiers.hamlet.searchBox", Scenes.SEARCH_BOX,
				"claims.searchBoxGrowth", 1);
		ServerPlayer player = Scenes.setUp(helper, config);
		long[] day = {0};
		int[] areaBefore = {0};

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					// Every dawn below reads roads.hubs, roads.hubRadius and
					// tiers.village.searchBox off the static ModConfig; a batch
					// runs several tests' setups side by side in one level (see
					// PuppetGameTest), so this is re-asserted at every step that
					// is sensitive to it rather than trusted from setUp alone.
					Scenes.openSky(helper);
					Scenes.markHouse(helper, player);
				})
				.thenWaitUntil(() -> {
					ModConfig.set(Config.defaults().with(config));
					Scenes.dawn(helper, day);
					TownState town = Scenes.town(helper);
					boolean certified = town.town.plots().values().stream()
							.anyMatch(Plot::certified);
					helper.assertTrue(certified,
							Component.literal("the House was not certified after " + day[0]
									+ " dawn(s)"));
				})
				.thenExecute(() -> {
					ModConfig.set(Config.defaults().with(config));
					TownState town = Scenes.town(helper);
					areaBefore[0] = town.town.claim().area();
					helper.assertTrue(town.town.roads().connectivity() >= 1.0 - 1e-9,
							Component.literal("the House is not measured as connected: "
									+ town.town.roads()));
					int today = town.town.lastDawn();
					makeVillageReady(town, today);
					// 16 lanterns, the Village fee's materials, and comfortably
					// more than the 9 diamonds the fee's marks need.
					var chest = Containers.at(helper.getLevel(),
							helper.absolutePos(Scenes.TREASURY));
					Containers.insert(chest, new ItemStack(Blocks.LANTERN.asItem(), 16));
					Containers.insert(chest, new ItemStack(Items.DIAMOND, 20));
					Promotion.Outcome outcome = Promotion.request(town, player);
					helper.assertTrue(outcome.success(), Component.literal(
							"the promotion request was refused: " + outcome.unmet()));
				})
				.thenWaitUntil(() -> {
					ModConfig.set(Config.defaults().with(config));
					Scenes.dawn(helper, day);
					helper.assertValueEqual(Tier.VILLAGE, Scenes.town(helper).town.tier(),
							Component.literal("Tier after " + day[0] + " dawn(s)"));
				})
				.thenExecute(() -> {
					TownState town = Scenes.town(helper);
					helper.assertTrue(town.town.claim().area() >= areaBefore[0],
							Component.literal("the Claim shrank on promotion"));
					helper.assertTrue(
							Tier.VILLAGE.claimArea(ModConfig.get())
									> Tier.HAMLET.claimArea(ModConfig.get()),
							Component.literal("Village's Claim cap is not bigger than Hamlet's"));
					var chest = Containers.at(helper.getLevel(),
							helper.absolutePos(Scenes.TREASURY));
					helper.assertTrue(Containers.count(chest, Items.DIAMOND) <= 11,
							Component.literal("the fee's marks did not leave the Treasury"));
					helper.assertTrue(Containers.count(chest, Blocks.LANTERN.asItem()) == 0,
							Component.literal("the fee's 16 lanterns did not leave the Treasury"));
					helper.assertFalse(town.promotionRequested,
							Component.literal("the promotion request was not cleared"));
				})
				.thenSucceed();
	}

	/**
	 * Everything Village asks for besides the real House and its real road
	 * link: 5 Residents across 5 single-adult Households, and 3 certified
	 * Workplaces of 2 Job types, connected and certified so the Score and the
	 * employment count both read them (09, "Promotion requirements").
	 */
	private static void makeVillageReady(TownState state, int today) {
		Town town = state.town;

		UUID w1 = UUID.randomUUID();
		UUID w2 = UUID.randomUUID();
		UUID w3 = UUID.randomUUID();
		town = town.withPlot(Plot.workplace(w1, JobKind.QUARRIER,
				Certification.workplace(3, 2, today)).withConnected(true));
		town = town.withPlot(Plot.workplace(w2, JobKind.QUARRIER,
				Certification.workplace(3, 2, today)).withConnected(true));
		town = town.withPlot(Plot.workplace(w3, JobKind.FARMER,
				Certification.workplace(3, 2, today)).withConnected(true));

		UUID[] workplaceOf = {w1, w2, w3, w1, w2};
		JobKind[] jobOf = {JobKind.QUARRIER, JobKind.QUARRIER, JobKind.FARMER, JobKind.QUARRIER,
				JobKind.QUARRIER};
		Map<UUID, Household> households = new LinkedHashMap<>(town.households());
		Map<UUID, Resident> residents = new LinkedHashMap<>(town.residents());
		for (int i = 0; i < 5; i++) {
			UUID householdId = UUID.randomUUID();
			UUID residentId = UUID.randomUUID();
			UUID lease = UUID.randomUUID();
			households.put(householdId, new Household(householdId, HouseholdShape.SINGLE, lease,
					List.of(residentId), today, 0));
			Resident r = Resident.of(residentId, "Villager " + i, householdId,
					HouseholdRole.WORKER, lease, today).withJob(workplaceOf[i], jobOf[i], today);
			residents.put(residentId, r);
		}
		town = town.withHouseholds(households).withResidents(residents);
		// "Basics green for 7 days" (09): set well past it directly, since the
		// point of this scene is promotion, not a week of simulated dawns.
		town = town.withClocks(10, 0, null);
		town = town.withLink(Link.connected(0, 1.0, today));
		state.town = town;
	}

	// ---------------------------------------------------------- buildings

	/**
	 * The per-Tier Building cap (09, the ladder). Six standalone doors, each
	 * its own building, fill a cap of 6; the seventh is refused with "Building
	 * cap" in the words (02, "Plots and signs"; 09).
	 */
	@GameTest(structure = "ifybi:hamlet", environment = "ifybi:building_cap",
			maxTicks = 400, setupTicks = 40)
	public void theSeventhBuildingIsRefusedAtHamlet(GameTestHelper helper) {
		Map<String, Object> config = Map.of("tiers.hamlet.buildingCap", 6);
		ServerPlayer player = Scenes.setUp(helper, config);

		// [Work] signs, not [House]: a Workplace sign only joins another Plot
		// on the exact same door (PlotSigns#workplace), never through
		// Apartments' same-enclosure fill a [House] sign runs. That fill
		// bounds itself between whichever two entry doors are nearest each
		// other once a second standalone door exists on the open plate, which
		// beats each door's own tiny reach and joins every one of these into
		// one Plot regardless of spacing (found the hard way; see
		// world-notes.md) — a problem specific to [House]'s join rule, not to
		// BuildingRules' own covered-reachability this cap check runs on.
		int[] xs = {5, 8, 11, 14, 17, 5, 8};
		int[] zs = {5, 5, 5, 5, 5, 8, 8};

		helper.startSequence()
				.thenExecute(() -> Scenes.found(helper, player))
				.thenWaitUntil(() -> helper.assertTrue(Scenes.town(helper) != null,
						Component.literal("no Town was founded")))
				.thenExecute(() -> {
					// Every room and its cap check happen inside this one
					// callback, so nothing another test's setUp does on a later
					// tick can move the cap out from under this one (a batch
					// runs several tests' setups side by side in one level; see
					// PuppetGameTest). ModConfig is re-asserted first in case an
					// earlier tick already had.
					ModConfig.set(Config.defaults().with(config));
					Scenes.openSky(helper);
					for (int i = 0; i < 6; i++) {
						String refusal = standaloneHouse(helper, player, xs[i], zs[i]);
						helper.assertTrue(refusal == null, Component.literal(
								"building " + (i + 1) + " of 6 was refused: " + refusal));
						helper.assertValueEqual(i + 1, Scenes.town(helper).plotWorlds.size(),
								Component.literal("Plots after building " + (i + 1)
										+ " at " + xs[i] + "," + zs[i]));
					}
					String refusal = standaloneHouse(helper, player, xs[6], zs[6]);
					helper.assertTrue(refusal != null && refusal.contains("Building cap"),
							Component.literal("the seventh building was not refused: " + refusal));
					helper.assertValueEqual(6, Scenes.town(helper).plotWorlds.size(),
							Component.literal("a refused sign still marked a Plot"));
				})
				.thenSucceed();
	}

	/**
	 * A standalone door and a {@code [Work] quarrier} sign at {@code x, z},
	 * under the open sky so its own covered-reachability (03, "Buildings")
	 * never bridges to another one of these. {@link PlotSigns#adopt} runs the
	 * same validation a player's sign edit does and hands the refusal
	 * straight back, which {@code onSignEdited} does not.
	 *
	 * @return the refusal, or null when the sign was taken
	 */
	private static String standaloneHouse(GameTestHelper helper, ServerPlayer player, int x,
			int z) {
		BlockPos doorLower = new BlockPos(x, 1, z);
		Scenes.door(helper, doorLower, Direction.SOUTH);
		BlockPos signPos = doorLower.above().relative(Direction.SOUTH);
		helper.setBlock(signPos, Blocks.OAK_WALL_SIGN.defaultBlockState()
				.setValue(WallSignBlock.FACING, Direction.SOUTH));
		var level = helper.getLevel();
		var absSign = helper.absolutePos(signPos);
		if (!(level.getBlockEntity(absSign)
				instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign)) {
			return "no sign placed";
		}
		sign.updateText(text -> {
			var out = text.setMessage(0, Component.literal("[Work]"));
			return out.setMessage(1, Component.literal("quarrier"));
		}, true);
		return PlotSigns.adopt(level, absSign, Scenes.town(helper), player.getUUID());
	}
}
