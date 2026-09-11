package ifybi.rules.structures;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.world.Block;
import ifybi.rules.world.EntitySpot;
import ifybi.rules.world.GridLegend;
import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Grids for the Workplace tests (docs/07-testing.md, "Layer 1"). Two characters
 * are added to the shipped legend per Job, so one grid reads for every row of
 * 03's tables:
 *
 * <ul>
 * <li>{@code @} is the Job's <b>anchor</b>: a composter for a Farmer, a lectern
 *     for a Teacher.
 * <li>{@code 1} to {@code 9} are the Job's <b>furnishings</b>, in the order 03
 *     lists them. {@code 1} for a Farmer is a hay bale and for a Smith an anvil.
 * </ul>
 */
final class Work {

    private Work() {
    }

    static WorkplaceSpec spec(JobKind job) {
        return WorkplaceSpec.required(job);
    }

    /** The shipped legend plus this Job's anchor and furnishing characters. */
    static GridLegend legend(JobKind job) {
        WorkplaceSpec spec = spec(job);
        GridLegend legend = GridLegend.DEFAULT
                .with('@', Block.workstation(spec.anchorId(), spec.anchorCategory()));
        char c = '1';
        for (String category : spec.furnishings()) {
            legend = furnishing(legend, c++, category);
        }
        // '%' is a [House] sign, so a Workplace can stand next door to a dwelling.
        return legend.withSign('%', Sign.HOUSE, "", "", "");
    }

    /** One block, or one entity, of a furnishing category. */
    private static GridLegend furnishing(GridLegend legend, char c, String category) {
        if (Block.PAINTING.equals(category)) {
            // Item frames and paintings are entities, not blocks (03, "Grade").
            return legend.withEntity(c, EntitySpot.ITEM_FRAME);
        }
        return legend.with(c, BLOCKS.get(category));
    }

    /** A representative block per furnishing category of 03's per-Job lists. */
    private static final Map<String, Block> BLOCKS = blocks();

    private static Map<String, Block> blocks() {
        Map<String, Block> m = new LinkedHashMap<>();
        m.put(Block.CRAFTING, Block.furnishing("minecraft:crafting_table", Block.CRAFTING));
        m.put(Block.FURNACE, Block.furnishing("minecraft:furnace", Block.FURNACE));
        m.put(Block.CHEST, Block.furnishing("minecraft:chest", Block.CHEST));
        m.put(Block.BOOKSHELF, Block.furnishing("minecraft:bookshelf", Block.BOOKSHELF));
        m.put(Block.FLOWER_POT, Block.softFurnishing("minecraft:flower_pot", Block.FLOWER_POT));
        m.put(Block.LANTERN, Block.builder("minecraft:lantern").passable(true).lightSource(true)
                .furnishing(Block.LANTERN).build());
        m.put(Block.CARPET, Block.softFurnishing("minecraft:white_carpet", Block.CARPET));
        m.put(Block.BANNER, Block.softFurnishing("minecraft:white_banner", Block.BANNER));
        m.put(Block.HAY_BALE, Block.furnishing("minecraft:hay_block", Block.HAY_BALE));
        m.put(Block.BARREL, Block.workstation("minecraft:barrel", Block.BARREL));
        m.put(Block.CAULDRON, Block.furnishing("minecraft:cauldron", Block.CAULDRON));
        m.put(Block.WOOL, Block.furnishing("minecraft:white_wool", Block.WOOL));
        m.put(Block.STRIPPED_LOG, Block.builder("minecraft:stripped_oak_log").solid(true).log(true)
                .furnishing(Block.STRIPPED_LOG).build());
        m.put(Block.CAMPFIRE, Block.builder("minecraft:campfire").solid(true).lightSource(true)
                .furnishing(Block.CAMPFIRE).build());
        m.put(Block.GRINDSTONE, Block.workstation("minecraft:grindstone", Block.GRINDSTONE));
        m.put(Block.SMITHING_TABLE,
                Block.workstation("minecraft:smithing_table", Block.SMITHING_TABLE));
        m.put(Block.ANVIL, Block.furnishing("minecraft:anvil", Block.ANVIL));
        m.put(Block.BLAST_FURNACE, Block.workstation("minecraft:blast_furnace",
                Block.BLAST_FURNACE));
        m.put(Block.SMOKER, Block.workstation("minecraft:smoker", Block.SMOKER));
        m.put(Block.LOOM, Block.workstation("minecraft:loom", Block.LOOM));
        m.put(Block.FLETCHING_TABLE,
                Block.workstation("minecraft:fletching_table", Block.FLETCHING_TABLE));
        m.put(Block.STONECUTTER, Block.workstation("minecraft:stonecutter", Block.STONECUTTER));
        m.put(Block.COMPOSTER, Block.workstation("minecraft:composter", Block.COMPOSTER));
        m.put(Block.LECTERN, Block.workstation("minecraft:lectern", Block.LECTERN));
        m.put(Block.BREWING_STAND, Block.workstation("minecraft:brewing_stand",
                Block.BREWING_STAND));
        m.put(Block.ENCHANTING_TABLE, Block.furnishing("minecraft:enchanting_table",
                Block.ENCHANTING_TABLE));
        m.put(Block.CANDLE, Block.softFurnishing("minecraft:candle", Block.CANDLE));
        m.put(Block.TORCH, Block.builder("minecraft:wall_torch").passable(true).lightSource(true)
                .furnishing(Block.TORCH).build());
        return m;
    }

    // ---- the farm: a barn whose back wall is part of the yard fence --------

    /** Columns across the yard, which is also the barn's inside width plus two. */
    static final int YARD_WIDTH = 8;

    /**
     * A farm: a fenced yard of {@code farmed} farmland columns with a crop on
     * each, and a barn whose back wall is the fence and whose front door is on
     * the road, with the {@code [Work]} sign beside it. Four layers, because the
     * yard must not be roofed: ground, plan, the barn's upper course, its roof.
     *
     * <p>With the default thirty-two farmed columns the plan reads:
     *
     * <pre>
     * .FFFFFFFFFF.......   z1  the fence
     * .FqqqqqqqqF.......   z2  eight farmed columns
     * .FqqqqqqqqF.......   z3
     * .FqqqqqqqqF.......   z4
     * .FqqqqqqqqF.......   z5
     * .#####D####.......   z6  the barn's back wall, with the yard door
     * .#@.......#.......   z7  the composter
     * .#........#.......   z8
     * .#........#.......   z9
     * .#####D####.......   z10 the front door
     * ......S...........   z11 the sign, on the road
     * </pre>
     */
    static List<List<String>> farmLayers(int farmed) {
        return farmLayers(farmed, true);
    }

    static List<List<String>> farmLayers(int farmed, boolean road) {
        return farmLayers(farmed, road, YARD_WIDTH);
    }

    static List<List<String>> farmLayers(int farmed, boolean road, int yardWidth) {
        int rows = Math.max(1, (farmed + yardWidth - 1) / yardWidth);
        int width = yardWidth + 10;
        List<String> ground = new ArrayList<>();
        List<String> plan = new ArrayList<>();
        List<String> upper = new ArrayList<>();
        List<String> roof = new ArrayList<>();
        String blank = pad("", width);
        String dirt = pad("", width).replace('.', ',');

        ground.add(dirt);
        plan.add(blank);
        upper.add(blank);
        roof.add(blank);

        plan.add(pad("." + "F".repeat(yardWidth + 2), width));
        ground.add(dirt);
        upper.add(blank);
        roof.add(blank);

        int placed = 0;
        for (int r = 0; r < rows; r++) {
            StringBuilder g = new StringBuilder(",,");
            StringBuilder p = new StringBuilder(".F");
            for (int x = 0; x < yardWidth; x++) {
                boolean sown = placed < farmed;
                g.append(sown ? 'f' : ',');
                p.append(sown ? 'q' : '.');
                placed += sown ? 1 : 0;
            }
            p.append('F');
            ground.add(pad(g.toString(), width).replace('.', ','));
            plan.add(pad(p.toString(), width));
            upper.add(blank);
            roof.add(blank);
        }

        String wall = pad("." + "#".repeat(yardWidth + 2), width);
        String walled = pad("." + "#" + ".".repeat(yardWidth) + "#", width);
        String door = wall.substring(0, 6) + "D" + wall.substring(7);
        String cap = wall;

        addRow(ground, plan, upper, roof, dirt, door, door, cap);
        addRow(ground, plan, upper, roof, dirt,
                walled.substring(0, 2) + "@" + walled.substring(3), walled, cap);
        addRow(ground, plan, upper, roof, dirt, walled, walled, cap);
        addRow(ground, plan, upper, roof, dirt, walled, walled, cap);
        addRow(ground, plan, upper, roof, dirt, door, door, cap);
        addRow(ground, plan, upper, roof,
                road ? pad("", width).replace('.', ':') : dirt,
                pad("......S", width), blank, blank);
        addRow(ground, plan, upper, roof, dirt, blank, blank, blank);
        return List.of(ground, plan, upper, roof);
    }

    private static void addRow(List<String> ground, List<String> plan, List<String> upper,
                               List<String> roof, String g, String p, String u, String r) {
        ground.add(g);
        plan.add(p);
        upper.add(u);
        roof.add(r);
    }

    private static String pad(String row, int width) {
        return row + ".".repeat(width - row.length());
    }

    /** The z of the barn's first interior row, where the anchor stands. */
    static int anchorRow(int farmed) {
        return 3 + Math.max(1, (farmed + YARD_WIDTH - 1) / YARD_WIDTH);
    }

    /** The canonical farm: thirty-two farmed columns, the Farmer's Grade 1 count. */
    static GridSnapshot farm() {
        return farm(farmLayers(32));
    }

    static GridSnapshot farm(List<List<String>> layers) {
        return GridSnapshot.layers(layers, legend(JobKind.FARMER))
                .withSign('S', Sign.WORK, JobKind.FARMER.key(), "", "")
                .withLight(12);
    }

    /**
     * A pen: the same barn and yard, with {@code animals} of one kind standing in
     * the yard. What a Butcher and a Shepherd are graded on (03).
     */
    static GridSnapshot pen(JobKind job, int animals, String kind) {
        List<List<String>> layers = farmLayers(64);
        GridSnapshot g = GridSnapshot.layers(layers, legend(job))
                .withSign('S', Sign.WORK, job.key(), "", "")
                .withLight(12);
        int placed = 0;
        for (int z = 2; placed < animals && z <= 9; z++) {
            for (int x = 2; placed < animals && x <= 9; x++) {
                g = g.withEntity(x, 65, z, kind);
                placed++;
            }
        }
        if (placed < animals) {
            throw new IllegalStateException("only " + placed + " of " + animals + " fit");
        }
        return g;
    }

    // ---- the radius work areas: a forest, a lake, a pit --------------------

    /**
     * A hut on the road with {@code count} of its Job's counted things inside the
     * radius: logs under leaves for a Lumberjack, water for a Fisher, exposed
     * stone for a Quarrier (03, the work-area table).
     *
     * <p>The hut sits in the middle of a grid two radii across. Nothing is placed
     * on the road or against the hut, so the door always keeps its lit walk to the
     * road.
     */
    static GridSnapshot radiusTown(Config cfg, JobKind job, int count) {
        WorkplaceSpec spec = spec(job);
        int r = spec.radius(cfg);
        int side = 2 * r + 13;
        int levels = job == JobKind.QUARRIER ? 8 : 4;
        char[][][] layers = new char[levels][side][side];
        for (int i = 0; i < levels; i++) {
            for (char[] row : layers[i]) {
                java.util.Arrays.fill(row, i == 0 ? ',' : '.');
            }
        }
        int hx = side / 2 - 3;
        int hz = side / 2 - 2;
        // The hut: seven by five, its door in the front wall, its sign on the road.
        for (int x = hx; x < hx + 7; x++) {
            layers[1][hz][x] = '#';
            layers[1][hz + 4][x] = '#';
            layers[2][hz][x] = '#';
            layers[2][hz + 4][x] = '#';
        }
        for (int z = hz; z < hz + 5; z++) {
            layers[1][z][hx] = '#';
            layers[1][z][hx + 6] = '#';
            layers[2][z][hx] = '#';
            layers[2][z][hx + 6] = '#';
        }
        for (int x = hx; x < hx + 7; x++) {
            for (int z = hz; z < hz + 5; z++) {
                layers[3][z][x] = '#';
            }
        }
        int doorX = hx + 3;
        int doorZ = hz + 4;
        layers[1][doorZ][doorX] = 'D';
        layers[2][doorZ][doorX] = 'D';
        layers[1][hz + 1][hx + 1] = '@';
        layers[1][doorZ + 1][doorX] = 'S';
        java.util.Arrays.fill(layers[0][doorZ + 1], ':');

        int placed = 0;
        for (int level = 0; level < levels && placed < count; level++) {
            for (int z = 0; z < side && placed < count; z++) {
                for (int x = 0; x < side && placed < count; x++) {
                    if (!candidate(job, x, z, doorX, doorZ, r, hx, hz, level)) {
                        continue;
                    }
                    placed += place(job, layers, level, x, z) ? 1 : 0;
                }
            }
        }
        if (placed < count) {
            throw new IllegalStateException("only " + placed + " of " + count + " fit for " + job);
        }
        List<List<String>> out = new ArrayList<>();
        for (char[][] layer : layers) {
            List<String> rows = new ArrayList<>();
            for (char[] row : layer) {
                rows.add(new String(row));
            }
            out.add(rows);
        }
        return GridSnapshot.layers(out, legend(job))
                .withSign('S', Sign.WORK, job.key(), "", "")
                .withLight(12);
    }

    /** Inside the radius, off the road, and clear of the hut. */
    private static boolean candidate(JobKind job, int x, int z, int doorX, int doorZ, int r,
                                     int hx, int hz, int level) {
        int dx = x - doorX;
        int dz = z - doorZ;
        if (dx * dx + dz * dz > r * r) {
            return false;
        }
        if (x >= hx - 1 && x <= hx + 7 && z >= hz - 1 && z <= hz + 6) {
            return false;
        }
        // A Quarrier's pit stacks: stone on every other level, air between, so
        // every block of it has an open face.
        return job != JobKind.QUARRIER || level % 2 == 1;
    }

    private static boolean place(JobKind job, char[][][] layers, int level, int x, int z) {
        switch (job) {
            case LUMBERJACK -> {
                if (level != 0 || layers[1][z][x] != '.') {
                    return false;
                }
                layers[1][z][x] = 'x';
                layers[2][z][x] = '^';
                return true;
            }
            case FISHER -> {
                if (level != 0 || layers[0][z][x] != ',') {
                    return false;
                }
                layers[0][z][x] = '~';
                return true;
            }
            case QUARRIER -> {
                if (layers[level][z][x] != '.') {
                    return false;
                }
                layers[level][z][x] = 'R';
                return true;
            }
            default -> throw new IllegalArgumentException("no radius area for " + job);
        }
    }

    // ---- the building as the work area: a smithy, a school -----------------

    /**
     * A workshop with {@code counted} of its Job's counted blocks inside it: what
     * a Smith, a Teacher and a Scholar are graded on (03, the work-area table).
     * The blocks stand in every other row, so the floor stays one room.
     */
    static GridSnapshot workshop(JobKind job, int counted) {
        List<String> ground = new ArrayList<>();
        List<String> plan = new ArrayList<>();
        List<String> upper = new ArrayList<>();
        List<String> roof = new ArrayList<>();
        int width = 14;
        String dirt = ",".repeat(width);
        char[][] rows = new char[9][width];
        for (char[] row : rows) {
            java.util.Arrays.fill(row, '.');
        }
        for (int x = 1; x <= 10; x++) {
            rows[1][x] = '#';
            rows[7][x] = '#';
        }
        for (int z = 1; z <= 7; z++) {
            rows[z][1] = '#';
            rows[z][10] = '#';
        }
        rows[7][5] = 'D';
        rows[8][5] = 'S';
        rows[2][2] = '@';
        int placed = 0;
        char[] kinds = counted(job);
        for (int z = 2; z <= 6 && placed < counted; z += 2) {
            for (int x = 2; x <= 9 && placed < counted; x++) {
                if (rows[z][x] != '.') {
                    continue;
                }
                rows[z][x] = kinds[placed % kinds.length];
                placed++;
            }
        }
        if (placed < counted) {
            throw new IllegalStateException("only " + placed + " of " + counted + " fit");
        }
        for (int z = 0; z < 9; z++) {
            plan.add(new String(rows[z]));
            ground.add(z == 8 ? ":".repeat(width) : dirt);
            StringBuilder up = new StringBuilder();
            StringBuilder cap = new StringBuilder();
            for (int x = 0; x < width; x++) {
                char c = rows[z][x];
                boolean wall = c == '#' || c == 'D';
                up.append(wall ? c : '.');
                cap.append(z >= 1 && z <= 7 && x >= 1 && x <= 10 ? '#' : '.');
            }
            upper.add(up.toString());
            roof.add(cap.toString());
        }
        return GridSnapshot.layers(List.of(ground, plan, upper, roof), legend(job))
                .withSign('S', Sign.WORK, job.key(), "", "")
                .withLight(12);
    }

    /** The legend characters of the blocks this Job's work area counts. */
    private static char[] counted(JobKind job) {
        WorkplaceSpec spec = spec(job);
        List<String> list = new ArrayList<>(spec.furnishings());
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (spec.countedCategories().contains(list.get(i))) {
                out.append((char) ('1' + i));
            }
        }
        return out.toString().toCharArray();
    }

    /** Ground, plan, a roof, light, this Job's legend and a {@code [Work]} sign. */
    static GridSnapshot town(JobKind job, List<String> ground, List<String> plan) {
        return GridSnapshot.layers(List.of(ground, plan), legend(job))
                .withSign('S', Sign.WORK, job.key(), "", "")
                .withRoof()
                .withLight(12);
    }

    /** The Plot's {@code [Work]} or {@code [School]} sign. */
    static Sign sign(Snapshot snap) {
        for (Sign s : snap.signs()) {
            if (s.isWork() || s.isSchool()) {
                return s;
            }
        }
        throw new IllegalStateException("no [Work] sign in the grid");
    }

}
