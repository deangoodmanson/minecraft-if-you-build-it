package ifybi.rules.world;

/**
 * One surface column, {@code x} and {@code z}. The Claim is a set of these
 * (docs/mechanics/02-towns-and-plots.md, "Claim").
 */
public record Column(int x, int z) {

    public static Column of(int x, int z) {
        return new Column(x, z);
    }

    public Column offset(int dx, int dz) {
        return new Column(x + dx, z + dz);
    }

    public Pos at(int y) {
        return new Pos(x, y, z);
    }

    /**
     * A single long identifying this column: {@code x} in the high 32 bits,
     * {@code z} in the low 32. What {@code OreMine.swept} and a field sweep's
     * "already swept" sets key columns by (docs/mechanics/13-mines.md,
     * "The field").
     */
    public long key() {
        return (((long) x) << 32) | (z & 0xffffffffL);
    }

    /** How a column reads in the survey: {@code "120, -35"} (02, "Founding"). */
    public String text() {
        return x + ", " + z;
    }

    @Override
    public String toString() {
        return text();
    }
}
