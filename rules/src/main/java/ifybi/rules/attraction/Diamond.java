package ifybi.rules.attraction;

import ifybi.rules.world.Pos;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * A baseball diamond, found from its bases (docs/specs/ballfield-tourism.md,
 * "The sign"): four of them in a level square that runs with the block grid,
 * any size from {@link #MIN_SIDE} to {@link #MAX_SIDE}, facing any of the four
 * ways. Third base is always on the batter's left, so knowing home plate and
 * the direction of first base is knowing the whole field.
 *
 * @param home   home plate
 * @param dx     the step from home plate toward first base, with {@code dz}
 * @param side   blocks between bases
 */
public record Diamond(Pos home, int dx, int dz, int side) {

    /** The template's own size, half of the real 90 ft; {@link #place} scales from it. */
    public static final int HALF_SCALE = 14;
    public static final int MIN_SIDE = 9;
    public static final int MAX_SIDE = 27;
    /** How far from home plate the sign may stand, along either axis. */
    public static final int SIGN_REACH = 8;

    private static final int[][] WAYS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    /**
     * The diamond whose home plate is nearest the sign, or null. Any corner of
     * a square could be home plate, so the sign is what says which one is.
     */
    public static Diamond find(Set<Pos> bases, Pos sign) {
        List<Pos> plates = bases.stream()
                .filter(p -> nearSign(p, sign))
                .sorted(Comparator.comparingInt((Pos p) -> square(p.x() - sign.x())
                                + square(p.y() - sign.y()) + square(p.z() - sign.z()))
                        .thenComparingInt(Pos::x).thenComparingInt(Pos::z))
                .toList();
        for (Pos plate : plates) {
            for (int side = MIN_SIDE; side <= MAX_SIDE; side++) {
                for (int[] way : WAYS) {
                    Diamond diamond = new Diamond(plate, way[0], way[1], side);
                    if (bases.containsAll(diamond.bases())) {
                        return diamond;
                    }
                }
            }
        }
        return null;
    }

    /** Whether a carpet here could be the home plate this sign means. */
    public static boolean nearSign(Pos plate, Pos sign) {
        return Math.abs(plate.x() - sign.x()) <= SIGN_REACH
                && Math.abs(plate.z() - sign.z()) <= SIGN_REACH
                && Math.abs(plate.y() - sign.y()) <= 2;
    }

    /** Home plate, first, second, third. */
    public List<Pos> bases() {
        return List.of(home, at(side, 0), at(side, side), at(0, side));
    }

    /**
     * A place on the field, given in blocks of the half-scale layout.
     *
     * @param right toward first base from home plate; negative is the other way
     * @param out   toward third base from home plate; negative is behind the plate
     */
    public Pos place(int right, int out) {
        return at(scaled(right), scaled(out));
    }

    private Pos at(int right, int out) {
        // Left of (dx, dz), seen from above with z running south, is (dz, -dx).
        return home.offset(right * dx + out * dz, 0, right * dz - out * dx);
    }

    private int scaled(int blocks) {
        return (int) Math.round((double) blocks * side / HALF_SCALE);
    }

    private static int square(int n) {
        return n * n;
    }
}
