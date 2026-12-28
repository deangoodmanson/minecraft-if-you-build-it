package ifybi.mod.reader;

import ifybi.mod.puppet.Professions;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Product;
import ifybi.rules.world.Block;
import ifybi.rules.world.Fluid;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * Block state id to {@link Block}, computed once per state and never again.
 *
 * <p>This is the whole of ADR-0005's boundary in one array. Block state ids are
 * dense and small — about 30,000 on 1.21.8 — so the catalogue is a few hundred
 * kilobytes of immutable objects the worker indexes directly. A rule therefore
 * never touches a {@code BlockState}, a tag, or a registry, which is what makes
 * it safe off the server thread; and the tag lookups, which are the expensive
 * part, are paid once at startup rather than once per block per dawn.
 *
 * <p>Built on the server thread, after the registries are frozen.
 */
public final class BlockCatalog {

	private static volatile BlockCatalog instance;

	private final Block[] byStateId;

	private BlockCatalog(Block[] byStateId) {
		this.byStateId = byStateId;
	}

	/** The catalogue, building it on first use. Server thread only. */
	public static BlockCatalog get() {
		BlockCatalog cached = instance;
		if (cached == null) {
			cached = build();
			instance = cached;
		}
		return cached;
	}

	public int size() {
		return byStateId.length;
	}

	/** The Block for a state id, or {@link Block#OUTSIDE} for an unknown one. */
	public Block of(int stateId) {
		if (stateId < 0 || stateId >= byStateId.length) {
			return Block.OUTSIDE;
		}
		Block b = byStateId[stateId];
		return b == null ? Block.OUTSIDE : b;
	}

	/**
	 * Every product's own block ids ({@link Product#blockIds()}), reversed: an
	 * ore's regular and deepslate variants, or the one id a stone product is,
	 * to the {@link Product} it is (docs/mechanics/13-mines.md, "The field").
	 * A product's block ids are fixed per enum constant, not config, so this
	 * needs no {@code Config} and is built once alongside the rest of the
	 * catalogue.
	 */
	private static Map<String, Product> productsByBlockId() {
		Map<String, Product> out = new HashMap<>();
		for (Product product : Product.values()) {
			for (String id : product.blockIds()) {
				out.put(id, product);
			}
		}
		return out;
	}

	public static BlockCatalog build() {
		int size = net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY.size();
		Block[] out = new Block[size];
		Map<String, Product> products = productsByBlockId();
		// "Every anchor is a vanilla workstation, so the Resident's Puppet takes
		// the matching profession and works the block with vanilla behaviour"
		// (03, "The building"). The states are the profession's own
		// point-of-interest type's, read out of the registry rather than listed
		// here, so a data pack that moves a workstation moves the anchor with it.
		// The rules ask only "is this block that workstation?" (Block#isWorkstation),
		// so what the flag carries is the block's own id and not the Job: one
		// string comparison against WorkplaceSpec.anchorId.
		boolean[] workstation = new boolean[size];
		Set<String> professions = new HashSet<>();
		for (JobKind job : JobKind.values()) {
			professions.add(Professions.of(job));
		}
		for (var entry : BuiltInRegistries.POINT_OF_INTEREST_TYPE.entrySet()) {
			String poi = entry.getKey().location().getPath().toLowerCase(Locale.ROOT);
			if (!professions.contains(poi)) {
				continue;
			}
			PoiType type = entry.getValue();
			for (BlockState state : type.matchingStates()) {
				int id = net.minecraft.world.level.block.Block.getId(state);
				if (id >= 0 && id < size) {
					workstation[id] = true;
				}
			}
		}
		for (BlockState state : net.minecraft.world.level.block.Block.BLOCK_STATE_REGISTRY) {
			int id = net.minecraft.world.level.block.Block.getId(state);
			if (id < 0 || id >= size) {
				continue;
			}
			out[id] = describe(state, workstation[id], products);
		}
		return new BlockCatalog(out);
	}

	/**
	 * One block state as the rules see it. Every flag on
	 * {@link Block} is filled here, once, at startup: the geometry
	 * contract's work-area flags — a crop, hydrated farmland, a log, stone — are
	 * properties of the block <em>state</em> and are unavailable anywhere else.
	 * Moisture in particular cannot be recovered from a decoded Block at all.
	 *
	 * @param workstation this state is some profession's workstation, so the
	 *                    Workplace anchor row can match it by id (03)
	 * @param products    every product's own block ids, reversed
	 *                    ({@link #productsByBlockId()}), so a mine's field
	 *                    sweep can tell an ore or a stone product's own block
	 *                    from plain rock (13, "The field")
	 */
	private static Block describe(BlockState state, boolean workstation,
			Map<String, Product> products) {
		net.minecraft.world.level.block.Block block = state.getBlock();
		ResourceLocation key = BuiltInRegistries.BLOCK.getKey(block);
		String id = key == null ? "minecraft:air" : key.toString();

		boolean solid = state.blocksMotion();
		boolean fluidPresent = !state.getFluidState().isEmpty();
		Fluid fluid = !fluidPresent ? Fluid.NONE
				: state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)
						? Fluid.LAVA : Fluid.WATER;

		boolean door = state.is(BlockTags.DOORS);
		boolean trapdoor = state.is(BlockTags.TRAPDOORS);
		boolean gate = state.is(BlockTags.FENCE_GATES);
		boolean open = state.hasProperty(BlockStateProperties.OPEN)
				&& state.getValue(BlockStateProperties.OPEN);

		boolean doorLike = door || trapdoor || gate;

		// docs/mechanics/02, "Barrier columns": a fence, wall, pane or bars is a
		// barrier at the surface, and a door, trapdoor or gate is one when it is
		// shut. This matches Block#door, #trapdoor and #gate in the contract,
		// which set barrier(!open) — the Border rule reads barrier() and nothing
		// else, so a shut door has to carry the flag itself.
		boolean barrier = state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS)
				|| block instanceof IronBarsBlock || (doorLike && !open);

		boolean bed = state.is(BlockTags.BEDS);
		boolean head = bed && state.hasProperty(BlockStateProperties.BED_PART)
				&& state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD;

		boolean halfStep = block instanceof StairBlock
				|| (block instanceof SlabBlock
						&& state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM);

		boolean sign = state.is(BlockTags.ALL_SIGNS);
		boolean ladder = block instanceof LadderBlock || state.is(BlockTags.CLIMBABLE);
		// Vanilla marks banners and pressure plates forceSolidOn for their old
		// material's sake, so blocksMotion says solid; a player walks straight
		// through a banner and over a plate, and so must the walker — a flag
		// on a gatepost is not a wall, and a plate under a doorway is not a step.
		boolean walkedThrough = state.is(BlockTags.BANNERS) || state.is(BlockTags.PRESSURE_PLATES);

		// Four families where vanilla's blocksMotion is not what the checklists
		// mean, and where the contract's own factories say otherwise. A sign, a
		// ladder, a banner and a plate are things a walker passes through — a
		// sign hung over a doorstep must not make the doorstep unwalkable — and
		// a door is passable exactly when it is open, whatever its collision
		// box says.
		if (sign || ladder || walkedThrough) {
			solid = false;
		} else if (doorLike) {
			solid = false;
		}
		boolean passable = doorLike ? open : (!solid && !fluidPresent);

		// The work-area flags of docs/mechanics/03: what a Farmer, a Lumberjack
		// and a Quarrier count. Water and exposed rock are NOT here: both are a
		// property of a block and its neighbour, and a state has no neighbours,
		// so the rules derive them from Snapshot#waterSurface and
		// Snapshot#exposedStoneFace over Block#stone and Block#fluid
		// (docs/m1b/geometry-notes.md, note 7).
		boolean crop = block instanceof CropBlock || state.is(BlockTags.CROPS);
		boolean hydratedFarmland = block instanceof FarmBlock
				&& state.hasProperty(FarmBlock.MOISTURE)
				&& state.getValue(FarmBlock.MOISTURE) > 0;
		boolean log = state.is(BlockTags.LOGS);
		boolean stone = state.is(BlockTags.BASE_STONE_OVERWORLD)
				|| state.is(BlockTags.STONE_ORE_REPLACEABLES)
				|| state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
				|| block == Blocks.DEEPSLATE || block == Blocks.COBBLED_DEEPSLATE;

		// "What a mine's field sweep matches" (13, "The field"): an ore's
		// regular or deepslate variant, or the block a stone product itself
		// is. Both are simply this block's id looked up in the reversed
		// product table; every ore state and every plain stone/deepslate/
		// andesite/diorite/granite/tuff state carries exactly one id, so
		// there is nothing state-specific to read here.
		Product product = products.get(id);

		// "Any rail: plain, powered, detector, or activator" (13, "Inspection
		// and Grade" — the shaft's rail bonus): every vanilla rail block
		// shares this one base class.
		boolean rail = block instanceof BaseRailBlock;

		return Block.builder(id)
				.solid(solid)
				.passable(passable)
				.fluid(fluid)
				.barrier(barrier)
				.door(door)
				.trapdoor(trapdoor)
				.gate(gate)
				.open(open)
				.bed(bed)
				.head(head)
				.sign(sign)
				.ladder(ladder)
				.halfStep(halfStep)
				.leaves(state.is(BlockTags.LEAVES))
				.transparent(transparent(state, block))
				.lightSource(state.getLightEmission() > 0)
				.furnishing(furnishing(state, block))
				.workstation(workstation ? id : null)
				.crop(crop)
				.hydratedFarmland(hydratedFarmland)
				.log(log)
				.stone(stone)
				.product(product)
				.rail(rail)
				.build();
	}

	/**
	 * The furnishing category a block carries, or null. Two lists are drawn from
	 * the same vocabulary: the House's "three distinct furnishing blocks" (03,
	 * "Grade"), which counts every category, and the per-Job lists of 03, "The
	 * building", which count their own. A category is therefore as specific as
	 * the most specific list that names it — a barrel is a {@code BARREL} and not
	 * a chest, because a Farmer's list names barrels — and anything a player
	 * clearly placed to furnish a room and no list names falls into
	 * {@code OTHER}. Nothing that is simply the building carries one at all.
	 *
	 * <p>Paintings, item frames and armour stands are entities, not blocks, so
	 * {@link Block#PAINTING} and {@link Block#ARMOR_STAND} are filled from the
	 * snapshot's entity list and never from here
	 * ({@link ifybi.rules.world.EntitySpot#furnishing()}).
	 */
	private static String furnishing(BlockState state,
			net.minecraft.world.level.block.Block block) {
		// The Job anchors first: each is its own kind on its own Job's list.
		if (block == Blocks.COMPOSTER) {
			return Block.COMPOSTER;
		}
		if (block == Blocks.SMOKER) {
			return Block.SMOKER;
		}
		if (block == Blocks.LOOM) {
			return Block.LOOM;
		}
		if (block == Blocks.FLETCHING_TABLE) {
			return Block.FLETCHING_TABLE;
		}
		if (block == Blocks.BARREL) {
			return Block.BARREL;
		}
		if (block == Blocks.STONECUTTER) {
			return Block.STONECUTTER;
		}
		if (block == Blocks.BLAST_FURNACE) {
			return Block.BLAST_FURNACE;
		}
		if (block == Blocks.LECTERN) {
			return Block.LECTERN;
		}
		if (block == Blocks.BREWING_STAND) {
			return Block.BREWING_STAND;
		}
		// The rest of the per-Job lists.
		if (block == Blocks.SMITHING_TABLE) {
			return Block.SMITHING_TABLE;
		}
		if (block == Blocks.GRINDSTONE) {
			return Block.GRINDSTONE;
		}
		if (state.is(BlockTags.ANVIL)) {
			return Block.ANVIL;
		}
		if (block instanceof AbstractCauldronBlock) {
			return Block.CAULDRON;
		}
		if (block == Blocks.HAY_BLOCK) {
			return Block.HAY_BALE;
		}
		if (state.is(BlockTags.WOOL)) {
			return Block.WOOL;
		}
		if (state.is(BlockTags.CAMPFIRES)) {
			return Block.CAMPFIRE;
		}
		if (block == Blocks.ENCHANTING_TABLE) {
			return Block.ENCHANTING_TABLE;
		}
		if (state.is(BlockTags.CANDLES) || state.is(BlockTags.CANDLE_CAKES)) {
			return Block.CANDLE;
		}
		// "The Quarrier's torch wall" (03): a torch on the floor or on a wall.
		if (block instanceof BaseTorchBlock || block instanceof WallTorchBlock) {
			return Block.TORCH;
		}
		// A stripped log is the Lumberjack's furnishing (03). It is still a log,
		// which is what his work area counts out in the forest.
		if (isStrippedLog(state)) {
			return Block.STRIPPED_LOG;
		}
		// The House's own vocabulary.
		if (block == Blocks.CRAFTING_TABLE || block == Blocks.CARTOGRAPHY_TABLE) {
			return Block.CRAFTING;
		}
		if (block == Blocks.FURNACE) {
			return Block.FURNACE;
		}
		if (block == Blocks.CHEST || block == Blocks.TRAPPED_CHEST
				|| state.is(BlockTags.SHULKER_BOXES)) {
			return Block.CHEST;
		}
		if (block == Blocks.BOOKSHELF || block == Blocks.CHISELED_BOOKSHELF) {
			return Block.BOOKSHELF;
		}
		if (state.is(BlockTags.FLOWER_POTS)) {
			return Block.FLOWER_POT;
		}
		if (block == Blocks.LANTERN || block == Blocks.SOUL_LANTERN
				|| block == Blocks.SEA_LANTERN) {
			return Block.LANTERN;
		}
		if (state.is(BlockTags.WOOL_CARPETS) || block == Blocks.MOSS_CARPET) {
			return Block.CARPET;
		}
		if (state.is(BlockTags.BANNERS)) {
			return Block.BANNER;
		}
		if (block == Blocks.DECORATED_POT) {
			return Block.OTHER;
		}
		return null;
	}

	/**
	 * "Glass and the like: a window can see through it" (the Snapshot contract;
	 * 03, "Grade"). <b>Not</b> simply a block that does not occlude: a door, a
	 * fence, a slab, a sign and a torch are all non-occluding, and a door at eye
	 * height is not a window. The contract's own factories say what is meant —
	 * {@link Block#glass} and the legend's glass pane — so this is glass, stained
	 * and tinted glass, glass panes, and bars.
	 *
	 * <p>Worth its own method because reading it as {@code !canOcclude()} gave
	 * every GameTest hamlet a window the moment the sky over it became real, and
	 * a Grade with it (docs/m1b/integration-notes.md).
	 */
	private static boolean transparent(BlockState state,
			net.minecraft.world.level.block.Block block) {
		return state.is(BlockTags.IMPERMEABLE) || block instanceof IronBarsBlock;
	}

	/**
	 * A stripped log or stripped wood. There is no vanilla tag for them, and the
	 * id is what the player sees, so the id is what is read.
	 */
	private static boolean isStrippedLog(BlockState state) {
		if (!state.is(BlockTags.LOGS)) {
			return false;
		}
		ResourceLocation key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		return key != null && key.getPath().startsWith("stripped_");
	}
}
