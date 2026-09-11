package ifybi.rules.world;

import ifybi.rules.domain.Product;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A {@link FieldReader} written as text, for the field sweep tests
 * (docs/mechanics/13-mines.md, "The field"; docs/07-testing.md, "Layer 1:
 * rules"). A grid is a list of <b>layers</b>, bottom to top, each a list of
 * rows exactly as {@link GridSnapshot} reads them: row {@code r} of layer
 * {@code i} is world {@code z = originZ + r}, character {@code c} of that row
 * is world {@code x = originX + c}, and layer {@code i} is world
 * {@code y = originY + i}.
 *
 * <p>{@link #FIELD_LEGEND} is this reader's own default legend, not
 * {@link GridLegend#DEFAULT}: a field is underground, not a building, so its
 * characters name rock and ore rather than walls and furniture. {@code '.'} is
 * air, {@code ','} is stone-like rock (the "stone" product itself, since
 * underground that is exactly what plain rock is), {@code 'd'} is deepslate,
 * and {@code 'i'}/{@code 'c'}/{@code 'p'}/{@code 'g'}/{@code 'r'}/{@code 'l'}
 * are iron, coal, copper, gold, redstone and lapis ore. {@code '~'} and
 * {@code '!'} keep {@link GridLegend#DEFAULT}'s water and lava, since a field
 * sweep asks the same question of them: passable, no dig cost.
 *
 * <p>{@link #withUnknown(int, int)} removes a column from the grid entirely,
 * as if its chunk had never generated: {@link #known(int, int)} reads false
 * and {@link #block(int, int, int)} reads {@link Block#OUTSIDE} there, at
 * every level. A GridFieldReader is a test fixture, mutated in place by
 * {@code with...} calls exactly as {@link GridRouteReader} is, not a value
 * passed around like a {@link Snapshot}.
 */
public final class GridFieldReader implements FieldReader {

    /** This reader's own legend: rock and ore, not walls and furniture. */
    public static final GridLegend FIELD_LEGEND = GridLegend.DEFAULT
            .with(',', Block.stoneProduct("minecraft:stone", Product.STONE))
            .with('d', Block.stoneProduct("minecraft:deepslate", Product.DEEPSLATE))
            .with('i', Block.ore("minecraft:iron_ore", Product.IRON))
            .with('c', Block.ore("minecraft:coal_ore", Product.COAL))
            .with('p', Block.ore("minecraft:copper_ore", Product.COPPER))
            .with('g', Block.ore("minecraft:gold_ore", Product.GOLD))
            .with('r', Block.ore("minecraft:redstone_ore", Product.REDSTONE))
            .with('l', Block.ore("minecraft:lapis_ore", Product.LAPIS));

    private final int originX;
    private final int originY;
    private final int originZ;
    private final int width;
    private final int depth;
    private final List<char[][]> layers;
    private final GridLegend legend;
    private final Set<Long> unknown = new HashSet<>();

    private GridFieldReader(int originX, int originY, int originZ, List<char[][]> layers,
                            GridLegend legend) {
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.layers = layers;
        this.depth = layers.get(0).length;
        this.width = layers.get(0)[0].length;
        this.legend = legend;
    }

    /** One layer of rows, at the default origin (0, 0), base y 64, {@link #FIELD_LEGEND}. */
    public static GridFieldReader grid(String... rows) {
        return layers(List.of(List.of(rows)));
    }

    /** Layers bottom to top, at the default origin, base y 64, {@link #FIELD_LEGEND}. */
    public static GridFieldReader layers(List<List<String>> layers) {
        return layers(0, 64, 0, FIELD_LEGEND, layers);
    }

    /** The same, at a chosen origin and base y, over a legend of the caller's own. */
    public static GridFieldReader layers(int originX, int baseY, int originZ, GridLegend legend,
                                         List<List<String>> layers) {
        return new GridFieldReader(originX, baseY, originZ, pad(layers), legend);
    }

    /** This column reads {@link Block#OUTSIDE} at every level, as if its chunk never generated. */
    public GridFieldReader withUnknown(int x, int z) {
        unknown.add(key(x, z));
        return this;
    }

    @Override
    public Block block(int x, int y, int z) {
        if (!known(x, z)) {
            return Block.OUTSIDE;
        }
        int layerIndex = y - originY;
        if (layerIndex < 0 || layerIndex >= layers.size()) {
            return Block.OUTSIDE;
        }
        return legend.block(layers.get(layerIndex)[z - originZ][x - originX]);
    }

    @Override
    public boolean known(int x, int z) {
        if (unknown.contains(key(x, z))) {
            return false;
        }
        int zi = z - originZ;
        int xi = x - originX;
        return zi >= 0 && zi < depth && xi >= 0 && xi < width;
    }

    private static long key(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xffffffffL);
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
}
