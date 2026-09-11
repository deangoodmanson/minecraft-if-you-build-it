package ifybi.rules.world;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A {@link RouteReader} built from text, the same grid DSL {@link GridSnapshot}
 * reads (docs/07-testing.md), for a link search that runs far outside any one
 * Claim's box and cannot be handed a single bounded {@link Snapshot}.
 *
 * <p>A grid is a list of rows, one character per column: row {@code r} is
 * world {@code z = originZ + r}, character {@code c} of a row is world
 * {@code x = originX + c}. Characters come from {@link GridLegend}, exactly as
 * {@link GridSnapshot} reads them, so a road-palette character such as
 * {@code #} (stone bricks) or {@code =} (a slab) reads as that block — road,
 * once {@code RoadRules.isRoad} looks at it — and {@code ','} (dirt) reads as
 * ordinary, known, non-road ground.
 *
 * <p>Two characters are special: a blank past the edge of a row, and
 * {@code '.'} (air in every other grid), both read as {@link Surface#UNKNOWN}
 * here, <b>not</b> as known air. A route search only ever asks whether a
 * column is known and, if so, whether its surface is road; there is no case
 * where "known air" would mean something different from "a hole nobody built
 * through, treat it like an ungenerated chunk" (the walk must not cross
 * either), so the grid does not carry a separate concept for it.
 *
 * <p>Every column sits at one base y, since a flat road is what most cases
 * want to state without saying so, and every column defaults to block light
 * 15. {@link #withY(int, int, int)} raises or drops one column for a slab or a
 * full-block step; {@link #withDark(int, int)} drops one column to light 0;
 * {@link #withUnknown(int, int)} removes a column from the grid entirely, as
 * if its chunk had never generated. All three return this reader, mutated in
 * place — a GridRouteReader is a test fixture, built once and read, not a
 * value passed around like a {@link Snapshot}.
 */
public final class GridRouteReader implements RouteReader {

    private static final char UNKNOWN_CHAR = '.';

    private final int originX;
    private final int originZ;
    private final int baseY;
    private final GridLegend legend;
    private final List<String> rows;
    private final Map<Long, Integer> yOverride = new HashMap<>();
    private final Set<Long> dark = new HashSet<>();
    private final Set<Long> unknown = new HashSet<>();

    private GridRouteReader(int originX, int originZ, int baseY, GridLegend legend,
                            List<String> rows) {
        this.originX = originX;
        this.originZ = originZ;
        this.baseY = baseY;
        this.legend = legend;
        this.rows = List.copyOf(rows);
    }

    /** Rows at the default origin (0, 0), base y 64, the shipped {@link GridLegend}. */
    public static GridRouteReader grid(String... rows) {
        return grid(0, 0, 64, GridLegend.DEFAULT, rows);
    }

    /** The same, at a chosen origin and base y, over a legend of the caller's own. */
    public static GridRouteReader grid(int originX, int originZ, int baseY, GridLegend legend,
                                       String... rows) {
        return new GridRouteReader(originX, originZ, baseY, legend, List.of(rows));
    }

    /**
     * Raise or drop one column from the base y: how a case writes a slab step
     * (one block up, on a halfStep character, still walkable) or a full-block
     * step (one block up on an ordinary road character, which breaks the
     * route).
     */
    public GridRouteReader withY(int x, int z, int y) {
        yOverride.put(key(x, z), y);
        return this;
    }

    /** This column reads block light 0 instead of the default 15. */
    public GridRouteReader withDark(int x, int z) {
        dark.add(key(x, z));
        return this;
    }

    /** This column reads {@link Surface#UNKNOWN}, as if its chunk never generated. */
    public GridRouteReader withUnknown(int x, int z) {
        unknown.add(key(x, z));
        return this;
    }

    @Override
    public Surface surface(int x, int z) {
        long k = key(x, z);
        if (unknown.contains(k)) {
            return Surface.UNKNOWN;
        }
        int r = z - originZ;
        if (r < 0 || r >= rows.size()) {
            return Surface.UNKNOWN;
        }
        String row = rows.get(r);
        int c = x - originX;
        if (c < 0 || c >= row.length()) {
            return Surface.UNKNOWN;
        }
        char ch = row.charAt(c);
        if (ch == UNKNOWN_CHAR || ch == ' ') {
            return Surface.UNKNOWN;
        }
        Block block = legend.block(ch);
        int y = yOverride.getOrDefault(k, baseY);
        int light = dark.contains(k) ? 0 : 15;
        return new Surface(block, y, light);
    }

    private static long key(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xffffffffL);
    }
}
