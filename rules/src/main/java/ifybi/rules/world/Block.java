package ifybi.rules.world;

import ifybi.rules.domain.Product;

/**
 * One block, as the rules see it: a registry id plus the handful of properties
 * every geometry rule in docs/mechanics/02 and /03 asks about. The reader derives
 * the flags once per block state and hands over plain data (ADR-0005,
 * docs/m0/chunk-reads.md, "one int per block state id"); the rules never look at
 * a block state, a tag, or a registry.
 *
 * @param id          the registry id, e.g. {@code minecraft:oak_door}
 * @param solid       has a full or near-full collision top: a walker stands on it
 *                    and cannot walk through it
 * @param passable    a walker's body fits: air, plants, an open door, a ladder
 * @param fluid       water and lava are Border barriers (02)
 * @param barrier     fence, wall, pane, bars, and a closed gate: a walker cannot
 *                    cross it even where it is not full height (02)
 * @param door        a door, either half
 * @param trapdoor    a trapdoor
 * @param gate        a fence gate
 * @param open        the open state of a door, trapdoor, or gate
 * @param bed         part of a bed; {@link #head()} tells the two halves apart
 * @param head        the head half of a bed
 * @param sign        a sign; its text arrives in {@link Snapshot#signs()}
 * @param ladder      climbable, so a walker may change level on it (03)
 * @param halfStep    a bottom slab or a stair: the half-block rise a road and a
 *                    walker may climb (03)
 * @param leaves      excluded from the surface heightmap, so trees are not walls (02)
 * @param transparent glass and the like: a window can see through it (03, Grade)
 * @param lightSource emits light
 * @param furnishing  one of the categories below, or null; three distinct ones are
 *                    a Grade criterion for a House, and the per-Job lists of 03
 *                    are drawn from the same vocabulary (M1b)
 * @param workstation the vanilla profession workstation this block <em>is</em>,
 *                    as a registry id, or null. Every Workplace anchor is a
 *                    vanilla workstation (03, "The building"), so the anchor row
 *                    of the Workplace checklist is one string comparison and the
 *                    Puppet takes the matching profession
 *                    (06). A block that is a workstation
 *                    usually carries a {@link #furnishing()} category too: a
 *                    lectern is the Teacher's anchor and a Scholar's furnishing
 * @param crop        a planted crop a farmer harvests: wheat, carrots, potatoes,
 *                    beetroot. The Farmer's work area counts
 *                    {@link #hydratedFarmland()} with one of these above it (03)
 * @param hydratedFarmland farmland with any moisture: what "hydrated farmland"
 *                    means in the Farmer's count (03). Dry farmland is farmland
 *                    with this false
 * @param log         a log or stripped log, the Lumberjack's count: a log block
 *                    with {@link #leaves()} above it in the same column (03)
 * @param stone       stone or deepslate, the rock a Quarrier works. A stone
 *                    block with an open neighbour is an <em>exposed stone
 *                    face</em>, which the rules derive rather than the reader:
 *                    see {@link Snapshot#exposedStoneFace(int, int, int)}
 * @param product     the {@link Product} this block <em>is</em>: that product's
 *                    ore, deepslate variant included, or the block itself for a
 *                    stone product (stone, deepslate, andesite, diorite,
 *                    granite, tuff), or null. What a mine's field sweep
 *                    matches (docs/mechanics/13-mines.md, "The field")
 * @param rail        any rail block: a powered, detector, activator or plain
 *                    rail. The shaft's rail bonus reads this over the main
 *                    corridor (13, "Inspection and Grade")
 */
public record Block(
        String id,
        boolean solid,
        boolean passable,
        Fluid fluid,
        boolean barrier,
        boolean door,
        boolean trapdoor,
        boolean gate,
        boolean open,
        boolean bed,
        boolean head,
        boolean sign,
        boolean ladder,
        boolean halfStep,
        boolean leaves,
        boolean transparent,
        boolean lightSource,
        String furnishing,
        String workstation,
        boolean crop,
        boolean hydratedFarmland,
        boolean log,
        boolean stone,
        Product product,
        boolean rail) {

    // The furnishing categories: the House's list in docs/mechanics/03, "Grade",
    // and the per-Job lists in 03, "The building". A category is a small string
    // rather than a block id because a Grade counts DISTINCT KINDS, and because a
    // Job's list names kinds ("barrel", "hay bale"), never ids.
    public static final String CRAFTING = "crafting";
    public static final String FURNACE = "furnace";
    public static final String CHEST = "chest";
    public static final String BOOKSHELF = "bookshelf";
    public static final String FLOWER_POT = "flowerPot";
    public static final String LANTERN = "lantern";
    public static final String CARPET = "carpet";
    /**
     * Paintings, item frames and glow item frames. All three are <b>entities</b>,
     * not blocks (03, "Grade"), so nothing the reader hands over as a Block ever
     * carries this category; they arrive as {@link EntitySpot}s and
     * {@link EntitySpot#furnishing()} maps them here. One category, so a wall of
     * item frames beside a painting is still one of the three distinct kinds a
     * Grade wants, and "item frame" in the Fisher's and the Teacher's lists (03)
     * is satisfied by either.
     */
    public static final String PAINTING = "painting";
    public static final String BANNER = "banner";
    /** An armour stand, also an entity ({@link EntitySpot#ARMOR_STAND}). */
    public static final String ARMOR_STAND = "armorStand";
    public static final String OTHER = "other";

    // The per-Job furnishing lists of docs/mechanics/03, "The building".
    public static final String HAY_BALE = "hayBale";
    public static final String BARREL = "barrel";
    public static final String CAULDRON = "cauldron";
    public static final String WOOL = "wool";
    public static final String STRIPPED_LOG = "strippedLog";
    public static final String CAMPFIRE = "campfire";
    public static final String GRINDSTONE = "grindstone";
    public static final String SMITHING_TABLE = "smithingTable";
    public static final String ANVIL = "anvil";
    public static final String BLAST_FURNACE = "blastFurnace";
    public static final String SMOKER = "smoker";
    public static final String LOOM = "loom";
    public static final String FLETCHING_TABLE = "fletchingTable";
    public static final String STONECUTTER = "stonecutter";
    public static final String COMPOSTER = "composter";
    public static final String LECTERN = "lectern";
    public static final String BREWING_STAND = "brewingStand";
    public static final String ENCHANTING_TABLE = "enchantingTable";
    public static final String CANDLE = "candle";
    /** A torch or a wall torch: the Quarrier's "torch wall" (03). */
    public static final String TORCH = "torch";

    /** Beyond the snapshot. Neither solid nor passable, so every fill treats it as an edge. */
    public static final Block OUTSIDE = builder("ifybi:outside").build();

    public static final Block AIR = builder("minecraft:air").passable(true).build();

    public Block {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("a Block needs a registry id");
        }
        if (fluid == null) {
            fluid = Fluid.NONE;
        }
    }

    public static Builder builder(String id) {
        return new Builder(id);
    }

    // ---- the factories the reader and the grid legend use ------------------

    public static Block air() {
        return AIR;
    }

    /** A full solid block: stone, planks, wool. */
    public static Block solid(String id) {
        return builder(id).solid(true).build();
    }

    /** A solid block a window sees through: glass. */
    public static Block glass(String id) {
        return builder(id).solid(true).transparent(true).build();
    }

    /** Grass, flowers, a sapling: a walker's body fits and nothing stands on it. */
    public static Block plant(String id) {
        return builder(id).passable(true).build();
    }

    public static Block water(String id) {
        return builder(id).passable(true).fluid(Fluid.WATER).build();
    }

    public static Block lava(String id) {
        return builder(id).passable(true).fluid(Fluid.LAVA).build();
    }

    /** Fence, wall, pane, or bars: not full height, still uncrossable (02). */
    public static Block barrier(String id) {
        return builder(id).barrier(true).build();
    }

    public static Block door(String id, boolean open) {
        return builder(id).door(true).open(open).barrier(!open).passable(open).build();
    }

    public static Block trapdoor(String id, boolean open) {
        return builder(id).trapdoor(true).open(open).barrier(!open).passable(open).build();
    }

    public static Block gate(String id, boolean open) {
        return builder(id).gate(true).open(open).barrier(!open).passable(open).build();
    }

    public static Block bed(String id, boolean head) {
        return builder(id).bed(true).head(head).solid(true).build();
    }

    public static Block sign(String id) {
        return builder(id).sign(true).passable(true).build();
    }

    public static Block ladder(String id) {
        return builder(id).ladder(true).passable(true).build();
    }

    /** A bottom slab or a stair: the half-block rise of 03. */
    public static Block halfStep(String id) {
        return builder(id).solid(true).halfStep(true).build();
    }

    public static Block leaves(String id) {
        return builder(id).solid(true).leaves(true).build();
    }

    /** A furnishing that stands in the way, such as a crafting table or a chest. */
    public static Block furnishing(String id, String category) {
        return builder(id).solid(true).furnishing(category).build();
    }

    /** A furnishing a walker walks through: a carpet, a flower pot, a lantern. */
    public static Block softFurnishing(String id, String category) {
        return builder(id).passable(true).furnishing(category).build();
    }

    /**
     * A vanilla profession workstation, which is what every Workplace anchor is
     * (03, "The building"): a composter, a smoker, a loom, a barrel. The
     * workstation id is the block's own id, and the category is what it counts as
     * on a furnishing list.
     */
    public static Block workstation(String id, String category) {
        return builder(id).solid(true).furnishing(category).workstation(id).build();
    }

    /** Farmland; {@code hydrated} is any moisture above zero (03, the Farmer's count). */
    public static Block farmland(String id, boolean hydrated) {
        return builder(id).solid(true).hydratedFarmland(hydrated).build();
    }

    /** A planted crop: wheat, carrots, potatoes, beetroot. A walker walks through it. */
    public static Block crop(String id) {
        return builder(id).passable(true).crop(true).build();
    }

    /** A log or a stripped log: what the Lumberjack counts under leaves (03). */
    public static Block log(String id) {
        return builder(id).solid(true).log(true).build();
    }

    /** Stone or deepslate: the rock a Quarrier works (03). */
    public static Block stone(String id) {
        return builder(id).solid(true).stone(true).build();
    }

    /**
     * A product's ore, deepslate variant included: what a mine's sweep meets
     * and, on a delivery, swaps for plain rock (13, "The field").
     */
    public static Block ore(String id, Product product) {
        return builder(id).solid(true).product(product).build();
    }

    /**
     * A stone-type product's own block: stone, deepslate, andesite, diorite,
     * granite, tuff. Both the Quarrier's {@link #stone()} and the mine's
     * {@link #product()} are this block, because they are the same rock (13,
     * "The field"; 03, "The work area").
     */
    public static Block stoneProduct(String id, Product product) {
        return builder(id).solid(true).stone(true).product(product).build();
    }

    /** Any rail: plain, powered, detector, or activator (13, rail bonus). */
    public static Block rail(String id) {
        return builder(id).passable(true).rail(true).build();
    }

    // ---- what the rules ask ------------------------------------------------

    public boolean isOutside() {
        return this == OUTSIDE || OUTSIDE.id.equals(id);
    }

    public boolean isAir() {
        return AIR.id.equals(id);
    }

    /** True when this block is the given workstation, the Workplace anchor test (03). */
    public boolean isWorkstation(String workstationId) {
        return workstation != null && workstation.equals(workstationId);
    }

    /** A door, a trapdoor, or a gate: the three things the door rules treat alike. */
    public boolean doorLike() {
        return door || trapdoor || gate;
    }

    /** Blocks a walker: not passable, or a barrier, or a fluid. */
    public boolean blocksWalk() {
        return !passable || barrier || fluid.present();
    }

    /**
     * Solid and not air, water, or lava: what a mine's field sweep spends its
     * dig budget on. Air, water, lava and cave space cost nothing to pass
     * (docs/mechanics/13-mines.md, "The field").
     */
    public boolean rock() {
        return solid && !isAir() && !fluid.present();
    }

    /**
     * A wall-like block: what {@link GridSnapshot#withRoof()} carries upward and
     * what the exterior-variety criterion of 03 counts.
     */
    public boolean wallLike() {
        return (solid || barrier) && !bed && !halfStep && !ladder && furnishing == null;
    }

    /** A mutable builder; the reader fills one per block state, once. */
    public static final class Builder {
        private final String id;
        private boolean solid;
        private boolean passable;
        private Fluid fluid = Fluid.NONE;
        private boolean barrier;
        private boolean door;
        private boolean trapdoor;
        private boolean gate;
        private boolean open;
        private boolean bed;
        private boolean head;
        private boolean sign;
        private boolean ladder;
        private boolean halfStep;
        private boolean leaves;
        private boolean transparent;
        private boolean lightSource;
        private String furnishing;
        private String workstation;
        private boolean crop;
        private boolean hydratedFarmland;
        private boolean log;
        private boolean stone;
        private Product product;
        private boolean rail;

        private Builder(String id) {
            this.id = id;
        }

        public Builder solid(boolean v) {
            solid = v;
            return this;
        }

        public Builder passable(boolean v) {
            passable = v;
            return this;
        }

        public Builder fluid(Fluid v) {
            fluid = v;
            return this;
        }

        public Builder barrier(boolean v) {
            barrier = v;
            return this;
        }

        public Builder door(boolean v) {
            door = v;
            return this;
        }

        public Builder trapdoor(boolean v) {
            trapdoor = v;
            return this;
        }

        public Builder gate(boolean v) {
            gate = v;
            return this;
        }

        public Builder open(boolean v) {
            open = v;
            return this;
        }

        public Builder bed(boolean v) {
            bed = v;
            return this;
        }

        public Builder head(boolean v) {
            head = v;
            return this;
        }

        public Builder sign(boolean v) {
            sign = v;
            return this;
        }

        public Builder ladder(boolean v) {
            ladder = v;
            return this;
        }

        public Builder halfStep(boolean v) {
            halfStep = v;
            return this;
        }

        public Builder leaves(boolean v) {
            leaves = v;
            return this;
        }

        public Builder transparent(boolean v) {
            transparent = v;
            return this;
        }

        public Builder lightSource(boolean v) {
            lightSource = v;
            return this;
        }

        public Builder furnishing(String v) {
            furnishing = v;
            return this;
        }

        public Builder workstation(String v) {
            workstation = v;
            return this;
        }

        public Builder crop(boolean v) {
            crop = v;
            return this;
        }

        public Builder hydratedFarmland(boolean v) {
            hydratedFarmland = v;
            return this;
        }

        public Builder log(boolean v) {
            log = v;
            return this;
        }

        public Builder stone(boolean v) {
            stone = v;
            return this;
        }

        public Builder product(Product v) {
            product = v;
            return this;
        }

        public Builder rail(boolean v) {
            rail = v;
            return this;
        }

        public Block build() {
            return new Block(id, solid, passable, fluid, barrier, door, trapdoor, gate, open,
                    bed, head, sign, ladder, halfStep, leaves, transparent, lightSource,
                    furnishing, workstation, crop, hydratedFarmland, log, stone, product, rail);
        }
    }
}
