package ifybi.mod.gametest;

import ifybi.mod.dawn.DawnLoop;
import ifybi.mod.dawn.SafetyClock;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.world.PlotSigns;
import ifybi.mod.world.WorldModule;
import ifybi.rules.Config;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * The scenery M1b's GameTests are run on, built into the {@code ifybi:hamlet}
 * structure rather than shipped as a second template.
 *
 * <p>The hamlet is a 25-column stone plate, a 17-column oak fence square, a lit
 * stone-brick house with a bed and a {@code [House]} sign, a cobblestone road
 * along z = 12, and two barrels for the Treasury and the Granary. Everything
 * M1b needs on top of that — a barn with a workstation, a fenced yard of crops,
 * a quarry office — is put down here with {@code setBlock}, because a Workplace
 * is a building <em>and</em> a work area and encoding four of those as templates
 * would be four more files nobody reads.
 *
 * <p>Positions are structure-relative and are the only place they are written
 * down; see the map in {@link #farm}.
 */
public final class Scenes {

	/** The Hamlet search box for a test: the whole survey sits on the plate. */
	public static final int SEARCH_BOX = 21;

	// The hamlet template's own furniture.
	public static final BlockPos HALL = new BlockPos(12, 1, 12);
	public static final BlockPos HOUSE_SIGN = new BlockPos(9, 2, 12);
	public static final BlockPos BED = new BlockPos(8, 1, 15);
	public static final BlockPos TREASURY = new BlockPos(16, 1, 16);
	public static final BlockPos TREASURY_SIGN = new BlockPos(16, 2, 16);
	public static final BlockPos GRANARY = new BlockPos(18, 1, 16);
	public static final BlockPos GRANARY_SIGN = new BlockPos(18, 2, 16);
	public static final BlockPos FENCE_GAP = new BlockPos(8, 1, 4);
	/** The template's own gate, on the north fence, at x = 12. */
	public static final BlockPos FENCE_GATE = new BlockPos(12, 1, 4);
	/**
	 * The town's flag, standing on the gate's east fence post: its line runs
	 * along the fence through the gate to the west post at x = 11, closing
	 * the gate's column as Border (02, "Flags"). A closed gate is a passage
	 * like any other since the seventh pass, so every scene founded on this
	 * plate needs it.
	 */
	public static final BlockPos GATE_FLAG = new BlockPos(13, 2, 4);

	/** The hamlet template's plate, 25 columns square and 6 blocks tall. */
	private static final int PLATE = 25;

	/** The first y above everything the template builds; see {@link #openSky}. */
	private static final int PLATE_TOP = 5;

	// The barn: walls x 5..10, z 5..10, interior x 6..9, z 6..9, roof at y 4.
	public static final BlockPos ANCHOR = new BlockPos(6, 1, 6);
	public static final BlockPos BARN_DOOR = new BlockPos(7, 1, 10);
	public static final BlockPos YARD_DOOR = new BlockPos(10, 1, 7);
	public static final BlockPos WORK_SIGN = new BlockPos(7, 2, 11);

	// A mine's own building, entirely clear of the barn and of every fixed
	// template fixture (the House's door and bed, the Town Hall, the
	// Treasury and Granary barrels), so a mine scene never has to route a
	// corridor around any of them: walls x 11..16, z 5..10, interior x
	// 12..15, z 6..9, roof at y 4, door south at (13,1,10).
	public static final BlockPos MINE_ANCHOR = new BlockPos(12, 1, 6);
	public static final BlockPos MINE_DOOR = new BlockPos(13, 1, 10);
	public static final BlockPos MINE_SIGN = new BlockPos(13, 2, 11);
	public static final BlockPos OUTPUT_CHEST = new BlockPos(15, 1, 11);
	public static final BlockPos OUTPUT_SIGN = new BlockPos(15, 2, 11);
	public static final BlockPos SUPPLIES_CHEST = new BlockPos(11, 1, 11);
	public static final BlockPos SUPPLIES_SIGN = new BlockPos(11, 2, 11);

	private Scenes() {
	}

	/**
	 * A fresh, empty server, the small search box, and a Founder with a Charter.
	 * {@code extraConfig} overrides tuning values for the length of the test.
	 */
	public static ServerPlayer setUp(GameTestHelper helper, Map<String, Object> extraConfig) {
		Towns.reset(helper.getLevel().getServer());
		// A cross-town move waits for the last dawn of the tick to land
		// (ifybi.mod.dawn.Market); a scene that ends before that must not leave
		// one for the next scene's towns.
		ifybi.mod.dawn.Market.forget();
		// GameTests have no real players, so rule 12 — no member online, no dawn
		// — is turned off for the duration rather than faked. The hourly Safety
		// clock is off for the same reason: a test drives dawns, not hours.
		DawnLoop.requireMemberOnline(false);
		SafetyClock.enabled(false);
		Map<String, Object> config = new HashMap<>();
		config.put("tiers.hamlet.searchBox", SEARCH_BOX);
		// The plate stands three blocks proud of the flat test world, so a box
		// grown past its edge has no outside that can climb onto it and every
		// gap would read sealed: the scenes keep their fixed box (the growth
		// itself is BorderRulesTest.anEnclosureTheBoxEdgeCutsThroughReadsOpenAndGrowsTheBox).
		config.put("claims.searchBoxGrowth", 1);
		// Test towns stand millions of blocks from world spawn, the default hub,
		// so a real Travel would let one arrival in eight through and a scene
		// that waits eleven dawns for a Household would be a coin flip. Scenes
		// that do not test the road link run at Travel 1.0, as M1a and M1b did:
		// no distance penalty for being unconnected, and a route counted as lit.
		// A scene that tests the link sets roads.hubs itself (M2GameTest).
		config.put("travel.unconnectedDistanceFactor", 0.0);
		config.put("travel.litBase", 1.0);
		config.putAll(extraConfig);
		ModConfig.set(Config.defaults().with(config));
		// Deprecated for removal in 1.21.8 with no supported replacement; see
		// docs/m1/integration-notes.md, "Housekeeping".
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setItemInHand(InteractionHand.MAIN_HAND, WorldModule.charter("Wickford"));
		// The Charter's own emblem is a plain white banner (WorldModule#charter),
		// so the flag beside the template's gate must be one too, or the gate —
		// a passage for everyone now — leaves every scene open (02, "Flags").
		helper.setBlock(GATE_FLAG, Blocks.WHITE_BANNER);
		return player;
	}

	public static ServerPlayer setUp(GameTestHelper helper) {
		return setUp(helper, Map.of());
	}

	/** Place the Charter and found the Hamlet. */
	public static void found(GameTestHelper helper, ServerPlayer player) {
		WorldModule.place(helper.getLevel(), player, InteractionHand.MAIN_HAND,
				helper.absolutePos(HALL));
	}

	public static TownState town(GameTestHelper helper) {
		return Towns.hallAt(helper.getLevel(), helper.absolutePos(HALL));
	}

	// ---- the farm --------------------------------------------------------

	/**
	 * A Farmer's Workplace: a barn with a composter, and a fenced yard of
	 * hydrated crops that shares a wall with it (03, "The work area").
	 *
	 * <pre>
	 *   z 4   ##################   the town's own fence
	 *   z 5   #  BBBBBB YYYYYYYYY#  B = barn, Y = yard
	 *  ...    #  B    B YYYYYYYYY#
	 *   z 7   #  B    D YYYYYYYYY#  D = the yard door, east wall
	 *   z10   #  BBBdBB YYYYYYYYY#  d = the entry door, south wall
	 *   z11   #     s   fffffffff#  s = the [Work] sign, f = the yard fence
	 *   z12   #    ccccccccc     #  the template's cobblestone road
	 * </pre>
	 *
	 * <p>The yard is sealed by the town's own fence on the north and east, by the
	 * barn's east wall on the west, and by a fence of its own on the south, which
	 * is exactly the "barn is part of the fence" of 03.
	 *
	 * @param anchor the workstation to put inside: a composter for a Farmer, a
	 *               stonecutter for a Quarrier
	 * @param withYard whether to fence the yard and plant it
	 */
	public static void barn(GameTestHelper helper, Block anchor, boolean withYard) {
		// A work area is outdoors: a field, a pen, a quarry at the rim. See openSky.
		openSky(helper);
		// Walls and interior.
		for (int x = 5; x <= 10; x++) {
			for (int z = 5; z <= 10; z++) {
				for (int y = 1; y <= 3; y++) {
					boolean wall = x == 5 || x == 10 || z == 5 || z == 10;
					set(helper, x, y, z, wall ? Blocks.STONE_BRICKS : Blocks.AIR);
				}
				set(helper, x, 4, z, Blocks.STONE_BRICKS);
			}
		}
		// Two glowstones in the roof: every floor block lit to 8 or more.
		set(helper, 7, 4, 7, Blocks.GLOWSTONE);
		set(helper, 8, 4, 8, Blocks.GLOWSTONE);

		// The anchor, and three furnishings so the building can be graded.
		set(helper, ANCHOR.getX(), ANCHOR.getY(), ANCHOR.getZ(), anchor);
		set(helper, 9, 1, 6, Blocks.CHEST);
		set(helper, 9, 1, 9, Blocks.CRAFTING_TABLE);
		set(helper, 6, 1, 9, Blocks.LANTERN);

		// The entry door, on the south wall, and the road spur to it.
		door(helper, BARN_DOOR, Direction.SOUTH);
		set(helper, 7, 0, 11, Blocks.COBBLESTONE);
		set(helper, 7, 0, 12, Blocks.COBBLESTONE);
		set(helper, 6, 1, 11, Blocks.LANTERN);

		if (withYard) {
			door(helper, YARD_DOOR, Direction.EAST);
			yard(helper);
		}
	}

	/**
	 * The fenced yard east of the barn, watered, lit and planted.
	 *
	 * <p>The sky over it is load-bearing, and so are the water and the light, and
	 * none of the three is decoration. Wheat survives
	 * {@code CropBlock#canSurvive} only at a raw brightness of 8, so the four
	 * lanterns are what stop the crop popping off the moment it is placed — the
	 * sky {@link #openSky} opens over the yard would do it by day, and the
	 * lanterns do it at any hour. The four water sources in the corners keep the
	 * farmland <em>hydrated</em>,
	 * which is what 03 counts: dry farmland loses its moisture on a random tick
	 * and the yard would quietly stop counting a few dawns in.
	 */
	private static void yard(GameTestHelper helper) {
		// The template's spare lectern stands where the yard goes.
		set(helper, 16, 1, 10, Blocks.AIR);
		for (int x = 11; x <= 19; x++) {
			set(helper, x, 1, 11, Blocks.OAK_FENCE);
		}
		for (int[] at : new int[][] {{11, 5}, {19, 5}, {11, 10}, {19, 10}}) {
			set(helper, at[0], 0, at[1], Blocks.WATER);
		}
		for (int[] at : new int[][] {{12, 6}, {12, 9}, {16, 6}, {16, 9}}) {
			set(helper, at[0], 1, at[1], Blocks.LANTERN);
		}
		for (int x = 11; x <= 19; x++) {
			for (int z = 5; z <= 10; z++) {
				if (!helper.getBlockState(new BlockPos(x, 1, z)).isAir()
						|| !helper.getBlockState(new BlockPos(x, 0, z)).is(Blocks.STONE)) {
					continue; // a lantern or a water source
				}
				helper.setBlock(new BlockPos(x, 0, z), Blocks.FARMLAND.defaultBlockState()
						.setValue(FarmBlock.MOISTURE, 7));
				set(helper, x, 1, z, Blocks.WHEAT);
			}
		}
	}

	/**
	 * The other yard of 03: "a yard that does not touch the building fails with
	 * 'Yard does not touch the building'". The barn's east door opens onto a
	 * fenced <b>corridor</b> two columns long, and the corridor opens onto a
	 * sealed, lit, planted pen. Every column of the pen is clear of the barn, so
	 * the only building column the area holds is the doorstep's own — which is
	 * how the yard was entered and therefore never a shared wall
	 * (docs/m1b/geometry-notes.md, note 2).
	 *
	 * <pre>
	 *   z 4   ####################   the town's own fence
	 *   z 5   #  BBBBBB fPPPPPPP #   B = barn, P = the pen, f = its fence
	 *   z 6   #  B    B ff       #
	 *   z 7   #  B    D ..PPPPPP #   the corridor, out of the yard door
	 *   z 8   #  B    B ff       #
	 *   z10   #  BBBdBB fPPPPPPP #
	 *   z11   #        ffffffffff#
	 * </pre>
	 */
	public static void detachedPen(GameTestHelper helper) {
		openSky(helper);
		// The template's spare lectern stands where the pen goes.
		set(helper, 16, 1, 10, Blocks.AIR);
		door(helper, YARD_DOOR, Direction.EAST);

		// The corridor: two columns at z 7, walled north and south.
		for (int x = 11; x <= 12; x++) {
			set(helper, x, 1, 6, Blocks.OAK_FENCE);
			set(helper, x, 1, 8, Blocks.OAK_FENCE);
		}
		// The pen's west fence, with the corridor's mouth at z 7, and its south.
		for (int z = 5; z <= 10; z++) {
			if (z != 7) {
				set(helper, 12, 1, z, Blocks.OAK_FENCE);
			}
		}
		for (int x = 11; x <= 19; x++) {
			set(helper, x, 1, 11, Blocks.OAK_FENCE);
		}
		for (int[] at : new int[][] {{14, 6}, {14, 9}, {18, 6}, {18, 9}}) {
			set(helper, at[0], 1, at[1], Blocks.LANTERN);
		}
		for (int[] at : new int[][] {{13, 5}, {19, 5}, {13, 10}, {19, 10}}) {
			set(helper, at[0], 0, at[1], Blocks.WATER);
		}
		for (int x = 13; x <= 19; x++) {
			for (int z = 5; z <= 10; z++) {
				if (!helper.getBlockState(new BlockPos(x, 1, z)).isAir()
						|| !helper.getBlockState(new BlockPos(x, 0, z)).is(Blocks.STONE)) {
					continue; // a lantern or a water source
				}
				helper.setBlock(new BlockPos(x, 0, z), Blocks.FARMLAND.defaultBlockState()
						.setValue(FarmBlock.MOISTURE, 7));
				set(helper, x, 1, z, Blocks.WHEAT);
			}
		}
	}

	/**
	 * A fenced, lit, open-sky pen east of the barn — the same footprint
	 * {@link #yard} plants with crops, empty ground instead, with
	 * {@code count} of {@code type} spawned inside it. What a Butcher's or a
	 * Shepherd's yard counts (03, "The work area").
	 */
	public static void pen(GameTestHelper helper, net.minecraft.world.entity.EntityType<?> type,
			int count) {
		set(helper, 16, 1, 10, Blocks.AIR);
		for (int x = 11; x <= 19; x++) {
			set(helper, x, 1, 11, Blocks.OAK_FENCE);
		}
		for (int[] at : new int[][] {{12, 6}, {12, 9}, {16, 6}, {16, 9}}) {
			set(helper, at[0], 1, at[1], Blocks.LANTERN);
		}
		// GameTestHelper#spawn(EntityType, BlockPos) takes a *structure-relative*
		// position and translates it to absolute itself (absoluteVec, inside the
		// helper); passing helper.absolutePos(BlockPos.ZERO).offset(x, 1, z) — an
		// already-absolute position, the convention setBlock and other callers
		// need — double-translates it, landing the animal some 58 blocks under
		// the structure and nowhere near the pen. Every other placement in this
		// file goes through setBlock, which does its own relative-to-absolute
		// translation and so does need the offset; spawn does not.
		int placed = 0;
		for (int x = 11; x <= 19 && placed < count; x++) {
			for (int z = 5; z <= 10 && placed < count; z++) {
				helper.spawn(type, new BlockPos(x, 1, z));
				placed++;
			}
		}
	}

	/**
	 * {@code count} columns of an oak log with oak leaves directly above,
	 * south-east of the barn — what a Lumberjack's radius counts (03, "The
	 * work area"). Spaced two blocks apart, well inside the small radius a
	 * GameTest overrides {@code structures.workplace.radius.lumberjack} to,
	 * since the shipped default (24) reaches past the hamlet's own 25-column
	 * plate.
	 */
	public static void forest(GameTestHelper helper, int count) {
		int placed = 0;
		for (int z = 6; z <= 16 && placed < count; z += 2) {
			for (int x = 11; x <= 17 && placed < count; x += 2) {
				set(helper, x, 1, z, Blocks.OAK_LOG);
				set(helper, x, 2, z, Blocks.OAK_LEAVES);
				placed++;
			}
		}
	}

	/**
	 * A 5x8 pool of water east of the barn, open to the sky — 40 water
	 * surface blocks, what a Fisher's radius counts (03, "The work area").
	 * Within the default {@code structures.workplace.radius.fisher} (12) of
	 * {@link #BARN_DOOR}, unlike {@link #forest}, whose default radius (24
	 * for a Lumberjack) does not fit the hamlet's own 25-column plate at all.
	 */
	public static void pool(GameTestHelper helper) {
		for (int x = 11; x <= 15; x++) {
			for (int z = 6; z <= 13; z++) {
				set(helper, x, 0, z, Blocks.WATER);
			}
		}
		// Lit the way the yard's own lanterns light its farmland (see #yard):
		// a counted block open to the sky reads lit from the sun (03, note 6),
		// but a lamp makes it certain rather than dependent on the barrier
		// shell's clearing being read back the same tick it runs.
		for (int[] at : new int[][] {{12, 7}, {12, 12}, {14, 7}, {14, 12}}) {
			set(helper, at[0], 1, at[1], Blocks.LANTERN);
		}
	}

	/**
	 * Take the roof off.
	 *
	 * <p>The GameTest framework wraps every test in a barrier shell, roof
	 * included (docs/m1/world-notes.md, note 18): the surface heightmap over a
	 * test structure is that roof, six blocks up, and so <b>no column in a
	 * GameTest is sky-visible</b> until this runs. M1a's checks never noticed —
	 * an entry door is boundary because it is signed, and a house with a real
	 * roof passes the Roof row either way — but M1b's Workplace does at once. A
	 * yard is "a sealed area outside one of the building's <em>outdoor</em>
	 * doors" and an outdoor door is one with a sky-visible column beside it (03),
	 * so under the shell the barn has no outdoor door, its fill walks out of the
	 * yard door and into the world, and the yard is never found. A work area
	 * counted at night is dark for the same reason.
	 *
	 * <p>So the hamlet opens its own sky, exactly as its yard waters its own
	 * farmland: the shell's barriers over the plate are cleared and the town is
	 * outdoors, as it would be on any server. The Border and the Claim are
	 * unmoved by it — {@link ifybi.rules.world.Snapshot#groundY} already walked
	 * down through the shell to the plate — and no House gains the window
	 * criterion, because the template holds no glass. The <b>road graph</b> does
	 * move: under the shell it found no road at all and every Structure fell back
	 * on its own door path, and now it measures the hamlet's road for real
	 * (docs/m1b/integration-notes.md). The shell's walls are left alone: they are
	 * what keeps a Puppet in the test.
	 */
	static void openSky(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos origin = helper.absolutePos(BlockPos.ZERO);
		for (int x = 1; x <= PLATE - 2; x++) {
			for (int z = 1; z <= PLATE - 2; z++) {
				for (int y = PLATE_TOP; y <= PLATE_TOP + 8; y++) {
					BlockPos at = origin.offset(x, y, z);
					if (level.getBlockState(at).is(Blocks.BARRIER)) {
						level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
					}
				}
			}
		}
	}

	// ---- signs -----------------------------------------------------------

	/**
	 * Mark the town's House, Treasury and Granary, as a player would.
	 *
	 * <p>The template ships one barrel, for the Treasury. The Granary is a
	 * second barrel put down here, because M1b's Residents eat and "Farmer
	 * Residents deliver their rent here rather than to the Treasury" (02,
	 * "Shared containers").
	 */
	public static UUID markHouse(GameTestHelper helper, ServerPlayer player) {
		TownState town = town(helper);
		helper.setBlock(GRANARY, Blocks.BARREL);
		helper.setBlock(GRANARY_SIGN, Blocks.OAK_SIGN);
		sign(helper, player, HOUSE_SIGN, "[House]");
		sign(helper, player, TREASURY_SIGN, "[Treasury]");
		sign(helper, player, GRANARY_SIGN, "[Granary]");
		for (PlotWorld plot : town.plotWorlds.values()) {
			if (plot.isHouse()) {
				PlotSigns.requestInspection(helper.getLevel(),
						helper.absolutePos(HOUSE_SIGN), player);
				return plot.plotId();
			}
		}
		helper.fail(Component.literal("the [House] sign marked no Plot"));
		return null;
	}

	/** Put the {@code [Work]} sign beside the barn door and ask for an inspection. */
	public static UUID markWork(GameTestHelper helper, ServerPlayer player, String job) {
		BlockPos at = helper.absolutePos(WORK_SIGN);
		helper.setBlock(WORK_SIGN, Blocks.OAK_WALL_SIGN.defaultBlockState()
				.setValue(WallSignBlock.FACING, Direction.SOUTH));
		sign(helper, player, WORK_SIGN, "[Work]", job);
		TownState town = town(helper);
		for (PlotWorld plot : town.plotWorlds.values()) {
			if (plot.isWorkplace()) {
				PlotSigns.requestInspection(helper.getLevel(), at, player);
				return plot.plotId();
			}
		}
		helper.fail(Component.literal("the [Work] sign marked no Plot"));
		return null;
	}

	/**
	 * Write a sign the way a player does and hand it to the validator. The mixin
	 * that calls this on a real edit is glue; the rule is in
	 * {@link PlotSigns}.
	 */
	public static void sign(GameTestHelper helper, ServerPlayer player, BlockPos relative,
			String... lines) {
		ServerLevel level = helper.getLevel();
		BlockPos pos = helper.absolutePos(relative);
		if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign)) {
			helper.fail(Component.literal("no sign at " + relative), pos);
			return;
		}
		sign.updateText(text -> {
			var out = text;
			for (int i = 0; i < lines.length; i++) {
				out = out.setMessage(i, Component.literal(lines[i]));
			}
			return out;
		}, true);
		PlotSigns.onSignEdited(level, pos, sign, player);
	}

	// ---- mines -------------------------------------------------------------

	/**
	 * A mine's own entrance building, the same shape {@link #barn} makes but
	 * at its own position — clear of the barn and of every fixed template
	 * fixture, so a mine scene's own shaft never has to route around the
	 * House's door, its bed, the Town Hall, or the Treasury and Granary
	 * barrels: walls x 11..16, z 5..10, roof at y 4, a smithing table
	 * anchor, three furnishings, and a door south at {@link #MINE_DOOR}
	 * (docs/mechanics/13, "The building").
	 */
	public static void mineBuilding(GameTestHelper helper) {
		openSky(helper);
		for (int x = 11; x <= 16; x++) {
			for (int z = 5; z <= 10; z++) {
				for (int y = 1; y <= 3; y++) {
					boolean wall = x == 11 || x == 16 || z == 5 || z == 10;
					set(helper, x, y, z, wall ? Blocks.STONE_BRICKS : Blocks.AIR);
				}
				set(helper, x, 4, z, Blocks.STONE_BRICKS);
			}
		}
		set(helper, 13, 4, 7, Blocks.GLOWSTONE);
		set(helper, 14, 4, 8, Blocks.GLOWSTONE);
		set(helper, MINE_ANCHOR.getX(), MINE_ANCHOR.getY(), MINE_ANCHOR.getZ(), Blocks.SMITHING_TABLE);
		set(helper, 15, 1, 6, Blocks.CHEST);
		set(helper, 15, 1, 9, Blocks.CRAFTING_TABLE);
		set(helper, 12, 1, 9, Blocks.LANTERN);
		door(helper, MINE_DOOR, Direction.SOUTH);
		set(helper, MINE_DOOR.getX(), 0, 11, Blocks.COBBLESTONE);
	}

	/**
	 * The Output and Supplies chests within 4 blocks of the {@code [Mine]}
	 * sign (docs/mechanics/13, "Marking a mine"), beside the mine door's own
	 * spur — the barrel-then-sign pattern {@link #markHouse} already uses for
	 * the Treasury and the Granary.
	 */
	public static void mineChests(GameTestHelper helper, ServerPlayer player) {
		helper.setBlock(OUTPUT_CHEST, Blocks.CHEST);
		helper.setBlock(OUTPUT_SIGN, Blocks.OAK_SIGN);
		sign(helper, player, OUTPUT_SIGN, "[Output]");
		helper.setBlock(SUPPLIES_CHEST, Blocks.CHEST);
		helper.setBlock(SUPPLIES_SIGN, Blocks.OAK_SIGN);
		sign(helper, player, SUPPLIES_SIGN, "[Supplies]");
	}

	/** Put the {@code [Mine]} sign beside the barn door and ask for an inspection. */
	public static UUID markMine(GameTestHelper helper, ServerPlayer player, String product) {
		BlockPos at = helper.absolutePos(MINE_SIGN);
		helper.setBlock(MINE_SIGN, Blocks.OAK_WALL_SIGN.defaultBlockState()
				.setValue(WallSignBlock.FACING, Direction.SOUTH));
		sign(helper, player, MINE_SIGN, "[Mine]", product);
		TownState town = town(helper);
		for (PlotWorld plot : town.plotWorlds.values()) {
			if (plot.isMine()) {
				PlotSigns.requestInspection(helper.getLevel(), at, player);
				return plot.plotId();
			}
		}
		helper.fail(Component.literal("the [Mine] sign marked no Plot"));
		return null;
	}

	/**
	 * A flat, lit, cobblestone corridor south of the barn's own door spur —
	 * "the shaft is a road" (13) needs no change of level to pass;
	 * {@link ifybi.rules.structures.Walks} allows a level step wherever the
	 * floor is standable, which every cell here is, so a wide lit plaza
	 * certifies exactly as a winding tunnel would. {@code skip} lets a caller
	 * route around a fixed fixture (the template's own bed, the Treasury, the
	 * Granary) without breaking connectivity — the grid is dense enough that
	 * one missing cell has plenty of ways around it.
	 *
	 * @return how many cells were actually laid, excluding {@code skip}
	 */
	public static int mineCorridor(GameTestHelper helper, int x0, int z0, int width, int length,
			Set<BlockPos> skip) {
		int placed = 0;
		for (int dz = 0; dz < length; dz++) {
			for (int dx = 0; dx < width; dx++) {
				int x = x0 + dx;
				int z = z0 + dz;
				if (skip.contains(new BlockPos(x, 0, z))) {
					continue;
				}
				set(helper, x, 0, z, Blocks.COBBLESTONE);
				set(helper, x, 1, z, Blocks.AIR);
				set(helper, x, 2, z, Blocks.AIR);
				// A torch every 3rd cell in BOTH directions: an even 2D grid,
				// not a running count over the (dz, dx) scan order, whose own
				// stride can alias into gaps of open floor no torch reaches
				// (found the hard way — a handful of cells came up "Dark").
				if (dx % 3 == 0 && dz % 3 == 0) {
					set(helper, x, 1, z, Blocks.TORCH);
				}
				placed++;
			}
		}
		return placed;
	}

	/**
	 * Extends a flat {@link #mineCorridor} deeper, one free one-block drop
	 * per level ({@code Walks}: "a drop of one block is a step down and
	 * costs nothing"), continuing straight south of the corridor's own
	 * footprint at a single column so the new depth line is unambiguous —
	 * a real re-dig, not {@code OreMine.deepened} driven directly, so this
	 * exercises {@code ShaftRules.checkFromDoor}'s own depth-line reading
	 * (docs/m3/rules-notes.md, "5.5").
	 *
	 * @param x      the single column the descent continues at
	 * @param z0     the corridor's own last row plus one — where the first
	 *               new, deeper cell begins
	 * @param levels how many one-block drops to add
	 * @return the new depth line: the walker's foot y at the lowest cell
	 */
	public static int mineCorridorDeeper(GameTestHelper helper, int x, int z0, int levels) {
		int walkY = 1; // the flat corridor's own walker foot position
		for (int level = 0; level < levels; level++) {
			int z = z0 + level;
			walkY -= 1;
			set(helper, x, walkY - 1, z, Blocks.COBBLESTONE);
			set(helper, x, walkY, z, Blocks.AIR);
			set(helper, x, walkY + 1, z, Blocks.AIR);
			set(helper, x, walkY, z, Blocks.TORCH);
		}
		return walkY;
	}

	/**
	 * A field of {@code width x length} columns, the 7 rock levels straight
	 * under the corridor's own floor (y -1 to -7), {@code oreCount} of them
	 * the given ore, spread through the volume in scan order so a sample of
	 * any size reads close to the whole field's own density
	 * (docs/mechanics/13, "The field"; 15, "The survey").
	 *
	 * <p>The corridor's own floor is at y 0 and its walker's foot position —
	 * the depth line {@code ShaftRules} reads off a flat shaft — is y 1, so
	 * the survey's 17-level band is y -7 to y 9 ({@code mines.bandBelow}/
	 * {@code bandAbove}, both 8, around that line). Seven levels, not eight,
	 * keeps every placed block inside the band without touching the floor
	 * itself, which must stay the shaft's own road palette.
	 *
	 * @return the field's own rock blocks: {@code width * length * 7}
	 */
	public static long mineField(GameTestHelper helper, int x0, int z0, int width, int length,
			Block ore, int oreCount) {
		return mineField(helper, x0, z0, width, length, Set.of(), ore, oreCount)[0];
	}

	/**
	 * The same field, laid <em>around</em> the shaft/tunnel rather than under
	 * it: any column in {@code skip} — the sign's own cell, a chest, the
	 * Treasury, the Granary, the same set {@link #mineCorridor} already
	 * routes around — is left out of the field entirely, not merely un-
	 * floored, since ore under a fixture's own footprint was never really
	 * "the field" a live survey would count either. Read back live after
	 * every {@code helper.setBlock} call returned, rather than assumed to
	 * have held, so a caller can assert against what actually landed.
	 *
	 * @return {@code {rock cells placed (ore + stone), ore cells placed}}
	 */
	public static long[] mineField(GameTestHelper helper, int x0, int z0, int width, int length,
			Set<BlockPos> skip, Block ore, int oreCount) {
		List<int[]> cells = new ArrayList<>();
		for (int dx = 0; dx < width; dx++) {
			for (int dz = 0; dz < length; dz++) {
				if (skip.contains(new BlockPos(x0 + dx, 0, z0 + dz))) {
					continue;
				}
				for (int y = -7; y <= -1; y++) {
					cells.add(new int[] {x0 + dx, y, z0 + dz});
				}
			}
		}
		int total = cells.size();
		// Evenly distribute oreCount marks over total cells by exact integer
		// division (the same running-remainder trick a line-drawing algorithm
		// uses), not a floating stride: a double stride whose period happens
		// to divide evenly into the cell list's own per-column length (here,
		// both 7) can alias onto only a few of the seven y-levels instead of
		// spreading through all of them, which a placed-density test needs.
		int before = 0;
		for (int i = 0; i < total; i++) {
			int[] c = cells.get(i);
			int after = (int) ((long) (i + 1) * oreCount / total);
			boolean isOre = after > before;
			before = after;
			set(helper, c[0], c[1], c[2], isOre ? ore : Blocks.STONE);
		}
		long rockPlaced = 0;
		long orePlaced = 0;
		for (int[] c : cells) {
			var st = helper.getBlockState(new BlockPos(c[0], c[1], c[2]));
			if (st.is(ore)) {
				rockPlaced++;
				orePlaced++;
			} else if (st.is(Blocks.STONE)) {
				rockPlaced++;
			}
		}
		return new long[] {rockPlaced, orePlaced};
	}

	/**
	 * Seat a single-adult Household directly into a certified House, bypassing
	 * the Agent and the server-wide market: "a Lease is not listed until the
	 * Agent has called, about a week after certification" (05, "Opening a
	 * Lease"), which every mine test would otherwise have to wait out just to
	 * get a worker at all. The Resident arrives unemployed; the next dawn's
	 * own Jobs phase (06, "Jobs") takes it from there onto whatever
	 * certified, connected Workplace has the best attraction, exactly as a
	 * organically-arrived Household's worker would.
	 */
	public static UUID addWorker(GameTestHelper helper, UUID housePlotId) {
		TownState town = town(helper);
		int today = town.town.lastDawn();
		UUID householdId = UUID.randomUUID();
		UUID residentId = UUID.randomUUID();
		var made = ifybi.rules.residents.HouseholdRules.make(
				ifybi.rules.domain.HouseholdShape.SINGLE, householdId, List.of(residentId),
				housePlotId, today, "Worker");
		Map<UUID, ifybi.rules.domain.Household> households =
				new HashMap<>(town.town.households());
		households.put(householdId, made.household());
		Map<UUID, ifybi.rules.domain.Resident> residents = new HashMap<>(town.town.residents());
		for (ifybi.rules.domain.Resident r : made.residents()) {
			residents.put(r.id(), r);
		}
		ifybi.rules.domain.Plot house = town.town.plots().get(housePlotId);
		ifybi.rules.domain.Lease lease =
				ifybi.rules.domain.Lease.priced(house.certification().rentRange().min(), today)
						.signedBy(householdId, today + 3650);
		town.town = town.town.withHouseholds(households).withResidents(residents)
				.withPlot(house.withLease(lease));
		return residentId;
	}

	// ---- dawns -----------------------------------------------------------

	/**
	 * One dawn, driven the way the world drives one: move the clock a day on and
	 * let the mod's tick handler notice. Called once a tick from a wait, so a
	 * dawn starts as soon as the last one has come back from the worker.
	 */
	public static void dawn(GameTestHelper helper, long[] day) {
		if (DawnLoop.busy()) {
			return;
		}
		day[0]++;
		helper.setDayTime((int) (24000L * day[0]));
	}

	// ---- blocks ----------------------------------------------------------

	private static void set(GameTestHelper helper, int x, int y, int z, Block block) {
		helper.setBlock(new BlockPos(x, y, z), block);
	}

	/** A two-block bed, foot then head one step further in {@code facing}. */
	static void bed(GameTestHelper helper, BlockPos foot, Direction facing) {
		helper.setBlock(foot, Blocks.WHITE_BED.defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
				.setValue(net.minecraft.world.level.block.BedBlock.PART,
						net.minecraft.world.level.block.state.properties.BedPart.FOOT));
		helper.setBlock(foot.relative(facing), Blocks.WHITE_BED.defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
				.setValue(net.minecraft.world.level.block.BedBlock.PART,
						net.minecraft.world.level.block.state.properties.BedPart.HEAD));
	}

	/** A two-block door, lower and upper, facing out of the building. */
	static void door(GameTestHelper helper, BlockPos lower, Direction facing) {
		BlockState state = Blocks.OAK_DOOR.defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
				.setValue(DoorBlock.OPEN, false);
		helper.setBlock(lower, state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		helper.setBlock(lower.above(), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}
}
