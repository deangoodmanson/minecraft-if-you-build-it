package ifybi.rules.world;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A {@link Snapshot} written as text: the grid DSL of docs/07-testing.md, and
 * what every Layer 1 rules test builds.
 *
 * <p>A grid is a list of <b>layers</b>, bottom to top, each a list of rows. Row
 * {@code r} is world {@code z = originZ + r} and character {@code c} of a row is
 * world {@code x = originX + c}; layer {@code i} is world {@code y = originY + i}.
 * One implicit <b>ground</b> plane of solid blocks sits at {@code originY - 1}, so
 * a one-layer grid is "air over oak planks" exactly as the doc's example reads,
 * and it is part of {@link #bounds()}.
 *
 * <p>Characters come from {@link GridLegend}. Rows are padded on the right with
 * air, so ragged text blocks are fine.
 *
 * <pre>{@code
 * GridSnapshot house = GridSnapshot.grid(
 *         ".........",
 *         ".#######.",
 *         ".#.....#.",
 *         ".#..B..#.",
 *         ".#.....#.",
 *         ".###D###.",
 *         "....S....").withRoof().withLight(12);
 * }</pre>
 *
 * <p>Every {@code with...} returns a new grid; a GridSnapshot is a value, as the
 * {@link Snapshot} contract requires.
 */
public final class GridSnapshot implements Snapshot {

    private static final int DEFAULT_LIGHT = 15;

    private final int originX;
    private final int originY;
    private final int originZ;
    private final int width;
    private final int depth;
    private final List<char[][]> layers;
    private final Block ground;
    private final GridLegend legend;
    private final int light;
    private final List<LightRegion> lightRegions;
    private final List<EntitySpot> placed;

    private final Box bounds;
    private final Block[] palette;
    private final int[] surface;
    private final List<Sign> signs;
    private final List<Banner> banners;
    private final List<EntitySpot> entities;
    private final long changeHash;

    private record LightRegion(Box box, int level) {
    }

    private GridSnapshot(int originX, int originY, int originZ, List<char[][]> layers,
                         Block ground, GridLegend legend, int light,
                         List<LightRegion> lightRegions, List<EntitySpot> placed) {
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.layers = List.copyOf(layers);
        this.depth = layers.get(0).length;
        this.width = layers.get(0)[0].length;
        this.ground = ground;
        this.legend = legend;
        this.light = light;
        this.lightRegions = List.copyOf(lightRegions);
        this.placed = List.copyOf(placed);

        this.bounds = new Box(originX, originY - 1, originZ,
                originX + width - 1, originY + layers.size() - 1, originZ + depth - 1);
        this.palette = buildPalette(legend);
        this.surface = buildSurface();
        this.signs = buildSigns();
        this.banners = buildBanners();
        this.entities = buildEntities();
        this.changeHash = buildHash();
    }

    // ---- building ---------------------------------------------------------

    /** One layer of rows, at the default origin. */
    public static GridSnapshot grid(String... rows) {
        return layers(List.of(List.of(rows)));
    }

    /** One layer of rows, at the default origin. */
    public static GridSnapshot grid(List<String> rows) {
        return layers(List.of(rows));
    }

    /** Layers bottom to top, each a list of rows. */
    public static GridSnapshot layers(List<List<String>> layers) {
        return layers(layers, GridLegend.DEFAULT);
    }

    /**
     * The same, over a legend of the caller's own. A grid is read once, when it is
     * built, so a character the shipped legend does not know — a composter, a
     * sheep — has to arrive with it rather than through {@link #withLegend}.
     */
    public static GridSnapshot layers(List<List<String>> layers, GridLegend legend) {
        return new GridSnapshot(0, 64, 0, pad(layers), Block.solid("minecraft:oak_planks"),
                legend, DEFAULT_LIGHT, List.of(), List.of());
    }

    /**
     * A text block: layers bottom to top separated by a blank line, {@code //}
     * starting a comment on any row.
     */
    public static GridSnapshot parse(String text) {
        List<List<String>> out = new ArrayList<>();
        List<String> current = new ArrayList<>();
        for (String raw : text.split("\r?\n", -1)) {
            int comment = raw.indexOf("//");
            String row = comment < 0 ? raw : raw.substring(0, comment);
            row = stripTrailing(row);
            if (row.isEmpty()) {
                if (!current.isEmpty()) {
                    out.add(current);
                    current = new ArrayList<>();
                }
                continue;
            }
            current.add(row);
        }
        if (!current.isEmpty()) {
            out.add(current);
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("an empty grid");
        }
        return layers(out);
    }

    /** This grid with its lowest corner moved. */
    public GridSnapshot at(int x, int y, int z) {
        return new GridSnapshot(x, y, z, layers, ground, legend, light, lightRegions, placed);
    }

    public GridSnapshot withLegend(GridLegend newLegend) {
        return new GridSnapshot(originX, originY, originZ, layers, ground, newLegend, light,
                lightRegions, placed);
    }

    public GridSnapshot withLegend(char c, Block block) {
        return withLegend(legend.with(c, block));
    }

    /** The four lines a sign character carries; the default is {@code [House]}. */
    public GridSnapshot withSign(char c, String... lines) {
        return withLegend(legend.withSign(c, lines));
    }

    /** The implicit plane below layer 0. */
    public GridSnapshot withGround(Block block) {
        return new GridSnapshot(originX, originY, originZ, layers, block, legend, light,
                lightRegions, placed);
    }

    /** A character that stands an entity in a cell, such as a sheep or a painting. */
    public GridSnapshot withEntity(char c, String kind) {
        return withLegend(legend.withEntity(c, kind));
    }

    /**
     * One entity at a position, which is how a yard gets its thirty-second sheep
     * and how a test writes a painting that no legend character names
     * (docs/mechanics/03-structures.md, "Grade" and "The work area"; M1b).
     */
    public GridSnapshot withEntity(int x, int y, int z, String kind) {
        List<EntitySpot> next = new ArrayList<>(placed);
        next.add(EntitySpot.of(kind, x, y, z));
        return new GridSnapshot(originX, originY, originZ, layers, ground, legend, light,
                lightRegions, next);
    }

    /** Block light everywhere, 0 to 15. The night value the Inspector reads. */
    public GridSnapshot withLight(int level) {
        return new GridSnapshot(originX, originY, originZ, layers, ground, legend, level,
                lightRegions, placed);
    }

    /** Block light inside one box; later regions win. */
    public GridSnapshot withLight(int level, Box region) {
        List<LightRegion> next = new ArrayList<>(lightRegions);
        next.add(new LightRegion(region, level));
        return new GridSnapshot(originX, originY, originZ, layers, ground, legend, light, next,
                placed);
    }

    /**
     * One cell rewritten, so a case can differ from the pass case by exactly one
     * block — after the roof is on, which is how a hole in a wall is written.
     */
    public GridSnapshot with(int x, int y, int z, char c) {
        if (!bounds.contains(x, y, z) || y < originY) {
            throw new IllegalArgumentException("no grid cell at " + x + ", " + y + ", " + z);
        }
        List<char[][]> next = copyLayers();
        next.get(y - originY)[z - originZ][x - originX] = c;
        return new GridSnapshot(originX, originY, originZ, next, ground, legend, light,
                lightRegions, placed);
    }

    /** Every door, trapdoor, and gate replaced by air: the house loses its door. */
    public GridSnapshot withoutDoor() {
        List<char[][]> next = copyLayers();
        for (char[][] layer : next) {
            for (char[] row : layer) {
                for (int x = 0; x < row.length; x++) {
                    if (legend.has(row[x]) && legend.block(row[x]).doorLike()) {
                        row[x] = legend.air();
                    }
                }
            }
        }
        return new GridSnapshot(originX, originY, originZ, next, ground, legend, light,
                lightRegions, placed);
    }

    /**
     * Roof whatever the top layer encloses: the walls around the enclosed columns
     * are carried up until the interior is two blocks tall, then a solid cap goes
     * over every enclosed column. Only blocks touching the enclosure are carried,
     * so a step or a road out in the street stays one block tall. The cap material is the commonest wall block of the top
     * layer, so a roofed grid does not quietly change what the exterior-variety
     * criterion of 03 counts.
     */
    public GridSnapshot withRoof() {
        return withRoof(commonestWall());
    }

    public GridSnapshot withRoof(char material) {
        boolean[] interior = interiorColumns();
        int top = layers.size() - 1;
        int lowestAir = Integer.MAX_VALUE;
        for (int i = 0; i < layers.size(); i++) {
            for (int c = 0; c < width * depth; c++) {
                if (interior[c] && legend.block(layers.get(i)[c / width][c % width]).passable()) {
                    lowestAir = Math.min(lowestAir, i);
                    break;
                }
            }
            if (lowestAir != Integer.MAX_VALUE) {
                break;
            }
        }
        if (lowestAir == Integer.MAX_VALUE) {
            lowestAir = 0;
        }
        int roofLayer = Math.max(layers.size(), lowestAir + 2);

        List<char[][]> next = copyLayers();
        for (int i = layers.size(); i < roofLayer; i++) {
            char[][] carried = new char[depth][width];
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    char c = layers.get(top)[z][x];
                    Block b = legend.block(c);
                    boolean wall = (b.wallLike() || b.doorLike()) && touchesInterior(interior, x, z);
                    carried[z][x] = wall ? c : legend.air();
                }
            }
            next.add(carried);
        }
        char[][] cap = new char[depth][width];
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                cap[z][x] = interior[z * width + x] ? material : legend.air();
            }
        }
        next.add(cap);
        return new GridSnapshot(originX, originY, originZ, next, ground, legend, light,
                lightRegions, placed);
    }

    // ---- Snapshot ---------------------------------------------------------

    @Override
    public Box bounds() {
        return bounds;
    }

    @Override
    public Block block(int x, int y, int z) {
        if (!bounds.contains(x, y, z)) {
            return Block.OUTSIDE;
        }
        if (y == originY - 1) {
            return ground;
        }
        return at(layers.get(y - originY)[z - originZ][x - originX]);
    }

    @Override
    public int blockLight(int x, int y, int z) {
        if (!bounds.contains(x, y, z)) {
            return 0;
        }
        for (int i = lightRegions.size() - 1; i >= 0; i--) {
            LightRegion r = lightRegions.get(i);
            if (r.box().contains(x, y, z)) {
                return r.level();
            }
        }
        return light;
    }

    @Override
    public int surfaceY(int x, int z) {
        if (!bounds.containsColumn(x, z)) {
            return NO_SURFACE;
        }
        return surface[(z - originZ) * width + (x - originX)];
    }

    @Override
    public List<Sign> signs() {
        return signs;
    }

    @Override
    public List<Banner> banners() {
        return banners;
    }

    @Override
    public List<EntitySpot> entities() {
        return entities;
    }

    @Override
    public long changeHash() {
        return changeHash;
    }

    // ---- derived ----------------------------------------------------------

    private Block at(char c) {
        Block b = c < palette.length ? palette[c] : null;
        return b != null ? b : legend.block(c);
    }

    private static Block[] buildPalette(GridLegend legend) {
        Block[] out = new Block[128];
        for (char c = 0; c < 128; c++) {
            if (legend.has(c)) {
                out[c] = legend.block(c);
            }
        }
        return out;
    }

    private int[] buildSurface() {
        int[] out = new int[width * depth];
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                int found = Snapshot.NO_SURFACE;
                for (int i = layers.size() - 1; i >= 0; i--) {
                    Block b = at(layers.get(i)[z][x]);
                    if (b.leaves()) {
                        continue;
                    }
                    if (motionBlocking(b)) {
                        found = originY + i;
                        break;
                    }
                }
                if (found == Snapshot.NO_SURFACE && motionBlocking(ground)) {
                    found = originY - 1;
                }
                out[z * width + x] = found;
            }
        }
        return out;
    }

    /** The heightmap's test: anything that stops a walker, plus fluids. */
    private static boolean motionBlocking(Block b) {
        return (!b.passable() && !b.isOutside()) || b.fluid().present();
    }

    private List<Sign> buildSigns() {
        List<Sign> out = new ArrayList<>();
        for (int i = 0; i < layers.size(); i++) {
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    char c = layers.get(i)[z][x];
                    if (!at(c).sign()) {
                        continue;
                    }
                    Pos p = new Pos(originX + x, originY + i, originZ + z);
                    out.add(new Sign(p, legend.lines(c), attachment(p), adjacentDoor(p)));
                }
            }
        }
        return List.copyOf(out);
    }

    /** Every banner in the grid, the legend's {@code 'J'} among them (02, "Flags"). */
    private List<Banner> buildBanners() {
        List<Banner> out = new ArrayList<>();
        for (int i = 0; i < layers.size(); i++) {
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    char c = layers.get(i)[z][x];
                    Block b = at(c);
                    if (!Block.BANNER.equals(b.furnishing())) {
                        continue;
                    }
                    out.add(new Banner(new Pos(originX + x, originY + i, originZ + z), b.id()));
                }
            }
        }
        return List.copyOf(out);
    }

    /** Entities the legend stands in cells, then the ones a test placed by hand. */
    private List<EntitySpot> buildEntities() {
        List<EntitySpot> out = new ArrayList<>();
        for (int i = 0; i < layers.size(); i++) {
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    String kind = legend.entityKind(layers.get(i)[z][x]);
                    if (kind != null) {
                        out.add(EntitySpot.of(kind, originX + x, originY + i, originZ + z));
                    }
                }
            }
        }
        out.addAll(placed);
        return List.copyOf(out);
    }

    private Pos attachment(Pos p) {
        for (Pos n : neighbours(p)) {
            if (block(n).solid()) {
                return n;
            }
        }
        return null;
    }

    private Pos adjacentDoor(Pos p) {
        for (int dy = 0; dy >= -1; dy--) {
            for (Pos n : neighbours(p.offset(0, dy, 0))) {
                if (block(n).doorLike()) {
                    return n;
                }
            }
        }
        return null;
    }

    private static List<Pos> neighbours(Pos p) {
        return List.of(p.offset(-1, 0, 0), p.offset(1, 0, 0), p.offset(0, 0, -1),
                p.offset(0, 0, 1), p.down(), p.up());
    }

    private long buildHash() {
        long h = 0xcbf29ce484222325L;
        for (char[][] layer : layers) {
            for (char[] row : layer) {
                for (char c : row) {
                    h = (h ^ c) * 0x100000001b3L;
                }
            }
        }
        h = (h ^ light) * 0x100000001b3L;
        for (LightRegion r : lightRegions) {
            h = (h ^ r.level()) * 0x100000001b3L;
            h = (h ^ r.box().hashCode()) * 0x100000001b3L;
        }
        for (EntitySpot e : placed) {
            h = (h ^ e.hashCode()) * 0x100000001b3L;
        }
        return h;
    }

    // ---- helpers ----------------------------------------------------------

    /**
     * Columns the top layer encloses: the air the grid edge cannot reach, and
     * everything joined to it corner to corner, so a roof covers the walls it
     * rests on and leaves a stray block out in the street alone.
     */
    private boolean[] interiorColumns() {
        char[][] top = layers.get(layers.size() - 1);
        boolean[] open = new boolean[width * depth];
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                open[z * width + x] = legend.block(top[z][x]).passable();
            }
        }
        boolean[] outside = new boolean[width * depth];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                if ((x == 0 || z == 0 || x == width - 1 || z == depth - 1)
                        && open[z * width + x] && !outside[z * width + x]) {
                    outside[z * width + x] = true;
                    queue.add(z * width + x);
                }
            }
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % width;
            int z = i / width;
            for (int d = 0; d < 4; d++) {
                int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0);
                int nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
                if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                    continue;
                }
                int ni = nz * width + nx;
                if (open[ni] && !outside[ni]) {
                    outside[ni] = true;
                    queue.add(ni);
                }
            }
        }
        // The enclosed air, then everything that touches it corner to corner: the
        // walls, the door, and the furniture standing against them. A block out in
        // the street is unreachable too but joins nothing enclosed, so it stays out.
        boolean[] interior = new boolean[width * depth];
        boolean[] seen = new boolean[width * depth];
        for (int start = 0; start < interior.length; start++) {
            if (outside[start] || !open[start] || seen[start]) {
                continue;
            }
            ArrayDeque<Integer> group = new ArrayDeque<>();
            seen[start] = true;
            group.add(start);
            while (!group.isEmpty()) {
                int i = group.poll();
                interior[i] = true;
                int x = i % width;
                int z = i / width;
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        int nz = z + dz;
                        if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                            continue;
                        }
                        int ni = nz * width + nx;
                        if (outside[ni] || seen[ni]) {
                            continue;
                        }
                        seen[ni] = true;
                        group.add(ni);
                    }
                }
            }
        }
        return interior;
    }

    /** True where an enclosed column is within one step, corners included. */
    private boolean touchesInterior(boolean[] interior, int x, int z) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                int nx = x + dx;
                int nz = z + dz;
                if (nx >= 0 && nz >= 0 && nx < width && nz < depth && interior[nz * width + nx]) {
                    return true;
                }
            }
        }
        return false;
    }

    private char commonestWall() {
        int[] counts = new int[128];
        char[][] top = layers.get(layers.size() - 1);
        for (char[] row : top) {
            for (char c : row) {
                if (c < 128 && legend.has(c) && legend.block(c).wallLike()) {
                    counts[c]++;
                }
            }
        }
        char best = '#';
        int most = 0;
        for (char c = 0; c < 128; c++) {
            if (counts[c] > most) {
                most = counts[c];
                best = c;
            }
        }
        return best;
    }

    private List<char[][]> copyLayers() {
        List<char[][]> out = new ArrayList<>(layers.size() + 2);
        for (char[][] layer : layers) {
            char[][] copy = new char[layer.length][];
            for (int z = 0; z < layer.length; z++) {
                copy[z] = layer[z].clone();
            }
            out.add(copy);
        }
        return out;
    }

    private static List<char[][]> pad(List<List<String>> layers) {
        int width = 0;
        int depth = 0;
        for (List<String> layer : layers) {
            depth = Math.max(depth, layer.size());
            for (String row : layer) {
                width = Math.max(width, row.length());
            }
        }
        if (width == 0 || depth == 0) {
            throw new IllegalArgumentException("an empty grid");
        }
        List<char[][]> out = new ArrayList<>(layers.size());
        for (List<String> layer : layers) {
            char[][] rows = new char[depth][];
            for (int z = 0; z < depth; z++) {
                char[] row = new char[width];
                Arrays.fill(row, '.');
                String source = z < layer.size() ? layer.get(z) : "";
                for (int x = 0; x < source.length(); x++) {
                    row[x] = source.charAt(x);
                }
                rows[z] = row;
            }
            out.add(rows);
        }
        return out;
    }

    private static String stripTrailing(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == ' ') {
            end--;
        }
        return s.substring(0, end);
    }
}
