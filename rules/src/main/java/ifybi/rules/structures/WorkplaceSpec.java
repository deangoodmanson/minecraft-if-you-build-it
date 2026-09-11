package ifybi.rules.structures;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.world.Block;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One row of the two Workplace tables in docs/mechanics/03-structures.md: the
 * Job's anchor and vanilla profession, the furnishings its building is graded on,
 * and what its work area is and counts. The tables are the design, so they are
 * code; the <em>numbers</em> in them are tuning values and live in
 * {@code config/ifybi.toml} ({@link #grade1}, {@link #grade3}, {@link #grade5},
 * {@link #radius}), as docs/07-testing.md requires.
 *
 * @param job         the Job this row is for
 * @param anchorId    the vanilla workstation the building must contain
 * @param anchorName  how the anchor reads in a fault: "composter"
 * @param anchorCategory the furnishing category the anchor block carries, which is
 *                    what the reader gives it and what a Job's list names when the
 *                    anchor is also a furnishing (a lectern for a Scholar)
 * @param profession  the vanilla profession the Resident's Puppet takes (06)
 * @param furnishings the categories the building's furnishing criterion counts
 * @param area        yard, radius, or the building itself
 * @param counted     what the work area counts
 * @param countedName how the count reads in a fault: "sheep"
 */
public record WorkplaceSpec(
        JobKind job,
        String anchorId,
        String anchorName,
        String anchorCategory,
        String profession,
        Set<String> furnishings,
        Area area,
        Counted counted,
        String countedName) {

    /** Where the work is (03, "The work area"). */
    public enum Area {
        /** Farmer, Butcher, Shepherd: a sealed area outside one of the building's outdoor doors. */
        YARD,
        /** Lumberjack, Fisher, Quarrier: everything within a radius of the entry door. */
        RADIUS,
        /** Smith, Teacher, Scholar: the building itself. */
        BUILDING
    }

    /** What the work area counts (03, the work-area table). */
    public enum Counted {
        /** Hydrated farmland with a crop above it. */
        HYDRATED_FARMLAND,
        /** Cows, pigs, chickens, or rabbits inside the yard. */
        MEAT_ANIMALS,
        /** Sheep inside the yard. */
        SHEEP,
        /** Log blocks with leaves above them. */
        LOGS_UNDER_LEAVES,
        /** Water surface blocks. */
        WATER_SURFACE,
        /** Exposed stone or deepslate faces. */
        EXPOSED_STONE,
        /** Blocks of the Job's counted furnishing categories, inside the building. */
        BLOCKS
    }

    private static final Map<JobKind, WorkplaceSpec> TABLE = table();

    /** The row for a Job, or null for one that has none: {@code mineWorker} (13, M3). */
    public static WorkplaceSpec of(JobKind job) {
        return TABLE.get(job);
    }

    /** The row for a Job, or an explanation of why there is none. */
    public static WorkplaceSpec required(JobKind job) {
        WorkplaceSpec spec = TABLE.get(job);
        if (spec == null) {
            throw new IllegalArgumentException("no Workplace checklist for " + job.key()
                    + ": an Ore Mine has its own, in docs/mechanics/13-mines.md");
        }
        return spec;
    }

    /** Every Job with a Workplace checklist, in the order of 03's table. */
    public static List<WorkplaceSpec> all() {
        return List.copyOf(TABLE.values());
    }

    /** The anchor as the House checklist's bed-shaped requirement (03, "The building"). */
    public Anchor anchor() {
        return Anchor.workstation(anchorId, anchorName);
    }

    /** The blocks {@link Counted#BLOCKS} counts: the Job's own counted categories. */
    public Set<String> countedCategories() {
        return switch (job) {
            case SMITH -> Set.of(Block.ANVIL, Block.FURNACE, Block.GRINDSTONE,
                    Block.SMITHING_TABLE);
            case TEACHER -> Set.of(Block.BOOKSHELF, Block.LECTERN);
            case SCHOLAR -> Set.of(Block.BOOKSHELF, Block.LECTERN, Block.BREWING_STAND);
            default -> Set.of();
        };
    }

    /** The work area's radius in blocks from the entry door; 0 when it has none. */
    public int radius(Config c) {
        return area == Area.RADIUS ? c.i("structures.workplace.radius." + job.key()) : 0;
    }

    public int grade1(Config c) {
        return c.i("structures.workplace.count." + job.key() + ".g1");
    }

    public int grade3(Config c) {
        return c.i("structures.workplace.count." + job.key() + ".g3");
    }

    public int grade5(Config c) {
        return c.i("structures.workplace.count." + job.key() + ".g5");
    }

    /**
     * The count each Grade wants, 1 to 5. 03 gives Grade 1, 3 and 5; 2 and 4 are
     * the midpoints, rounded up, the way every other pair of Grades in the game
     * interpolates (docs/mechanics/06-residents-and-jobs.md, the Grade curve).
     */
    public int threshold(Config c, int grade) {
        int g1 = grade1(c);
        int g3 = grade3(c);
        int g5 = grade5(c);
        return switch (grade) {
            case 1 -> g1;
            case 2 -> midpoint(g1, g3);
            case 3 -> g3;
            case 4 -> midpoint(g3, g5);
            case 5 -> g5;
            default -> throw new IllegalArgumentException("grade out of 1..5: " + grade);
        };
    }

    /** The Grade a count earns, 5 down to 1, or 0 below the Grade 1 count. */
    public int gradeFor(Config c, int count) {
        for (int g = 5; g >= 1; g--) {
            if (count >= threshold(c, g)) {
                return g;
            }
        }
        return 0;
    }

    private static int midpoint(int low, int high) {
        return (low + high + 1) / 2;
    }

    private static Map<JobKind, WorkplaceSpec> table() {
        Map<JobKind, WorkplaceSpec> m = new EnumMap<>(JobKind.class);
        put(m, JobKind.FARMER, "minecraft:composter", "composter", Block.COMPOSTER, "farmer",
                set(Block.HAY_BALE, Block.BARREL, Block.CHEST, Block.FLOWER_POT, Block.LANTERN,
                        Block.CARPET),
                Area.YARD, Counted.HYDRATED_FARMLAND, "hydrated farmland with a crop");
        put(m, JobKind.BUTCHER, "minecraft:smoker", "smoker", Block.SMOKER, "butcher",
                set(Block.SMOKER, Block.CAULDRON, Block.HAY_BALE, Block.BARREL, Block.CHEST,
                        Block.LANTERN),
                Area.YARD, Counted.MEAT_ANIMALS, "cows, pigs, chickens or rabbits");
        put(m, JobKind.SHEPHERD, "minecraft:loom", "loom", Block.LOOM, "shepherd",
                set(Block.LOOM, Block.WOOL, Block.HAY_BALE, Block.BARREL, Block.CHEST,
                        Block.LANTERN),
                Area.YARD, Counted.SHEEP, "sheep");
        put(m, JobKind.LUMBERJACK, "minecraft:fletching_table", "fletching table", Block.FLETCHING_TABLE, "fletcher",
                set(Block.STRIPPED_LOG, Block.BARREL, Block.CHEST, Block.LANTERN, Block.CAMPFIRE),
                Area.RADIUS, Counted.LOGS_UNDER_LEAVES, "logs under leaves");
        // "Item frame" in the Fisher's and the Teacher's lists is Block.PAINTING:
        // paintings and item frames are one furnishing kind (03; EntitySpot).
        put(m, JobKind.FISHER, "minecraft:barrel", "barrel", Block.BARREL, "fisherman",
                set(Block.BARREL, Block.CHEST, Block.LANTERN, Block.CAMPFIRE, Block.PAINTING),
                Area.RADIUS, Counted.WATER_SURFACE, "water surface blocks");
        put(m, JobKind.QUARRIER, "minecraft:stonecutter", "stonecutter", Block.STONECUTTER, "mason",
                set(Block.STONECUTTER, Block.GRINDSTONE, Block.CHEST, Block.LANTERN, Block.TORCH),
                Area.RADIUS, Counted.EXPOSED_STONE, "exposed stone faces");
        put(m, JobKind.SMITH, "minecraft:blast_furnace", "blast furnace", Block.BLAST_FURNACE, "armorer",
                set(Block.ANVIL, Block.GRINDSTONE, Block.FURNACE, Block.SMITHING_TABLE,
                        Block.CHEST, Block.LANTERN),
                Area.BUILDING, Counted.BLOCKS,
                "anvils, furnaces, grindstones or smithing tables");
        put(m, JobKind.TEACHER, "minecraft:lectern", "lectern", Block.LECTERN, "librarian",
                set(Block.BOOKSHELF, Block.LECTERN, Block.CHEST, Block.LANTERN, Block.CARPET,
                        Block.PAINTING, Block.FLOWER_POT),
                Area.BUILDING, Counted.BLOCKS, "bookshelves and lecterns");
        put(m, JobKind.SCHOLAR, "minecraft:brewing_stand", "brewing stand", Block.BREWING_STAND, "cleric",
                set(Block.BOOKSHELF, Block.LECTERN, Block.BREWING_STAND, Block.CAULDRON,
                        Block.ENCHANTING_TABLE, Block.CANDLE, Block.CARPET),
                Area.BUILDING, Counted.BLOCKS, "bookshelves, lecterns and brewing stands");
        return java.util.Collections.unmodifiableMap(m);
    }

    private static void put(Map<JobKind, WorkplaceSpec> m, JobKind job, String anchorId,
                            String anchorName, String anchorCategory, String profession,
                            Set<String> furnishings, Area area, Counted counted,
                            String countedName) {
        m.put(job, new WorkplaceSpec(job, anchorId, anchorName, anchorCategory, profession,
                furnishings, area, counted, countedName));
    }

    private static Set<String> set(String... values) {
        return java.util.Collections.unmodifiableSet(new LinkedHashSet<>(List.of(values)));
    }
}
