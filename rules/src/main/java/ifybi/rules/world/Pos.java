package ifybi.rules.world;

/**
 * A block position. Value type; the rules never see a Minecraft {@code BlockPos}
 * (ADR-0005).
 */
public record Pos(int x, int y, int z) {

    public static Pos of(int x, int y, int z) {
        return new Pos(x, y, z);
    }

    public Pos offset(int dx, int dy, int dz) {
        return new Pos(x + dx, y + dy, z + dz);
    }

    public Pos up() {
        return new Pos(x, y + 1, z);
    }

    public Pos up(int n) {
        return new Pos(x, y + n, z);
    }

    public Pos down() {
        return new Pos(x, y - 1, z);
    }

    public Pos down(int n) {
        return new Pos(x, y - n, z);
    }

    public Column column() {
        return new Column(x, z);
    }

    /** Manhattan distance; the walking rules count steps, never diagonals. */
    public int manhattan(Pos other) {
        return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z);
    }

    /**
     * How a position reads in a fault or a notice: {@code "12, 64, -8"}
     * (docs/02-domain-model.md, Notice).
     */
    public String text() {
        return x + ", " + y + ", " + z;
    }

    @Override
    public String toString() {
        return text();
    }
}
