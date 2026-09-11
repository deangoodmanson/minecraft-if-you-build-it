package ifybi.rules.world;

/**
 * An inclusive block box. Both corners are inside it, which is what a search box
 * and a snapshot's bounds mean everywhere in the mechanics docs.
 */
public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    public Box {
        if (maxX < minX || maxY < minY || maxZ < minZ) {
            throw new IllegalArgumentException("empty box " + minX + "," + minY + "," + minZ
                    + " to " + maxX + "," + maxY + "," + maxZ);
        }
    }

    public static Box of(Pos a, Pos b) {
        return new Box(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()),
                Math.max(a.x(), b.x()), Math.max(a.y(), b.y()), Math.max(a.z(), b.z()));
    }

    /** The Tier's search box: a square of {@code side} columns centred on a column (09). */
    public static Box square(Column centre, int side, int minY, int maxY) {
        int half = side / 2;
        int min = -half;
        int max = side - 1 - half;
        return new Box(centre.x() + min, minY, centre.z() + min,
                centre.x() + max, maxY, centre.z() + max);
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    public boolean contains(Pos p) {
        return contains(p.x(), p.y(), p.z());
    }

    public boolean containsColumn(int x, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    public boolean containsColumn(Column c) {
        return containsColumn(c.x(), c.z());
    }

    /** True when the column sits on the edge of the box; where the Border fill starts (02). */
    public boolean onColumnEdge(int x, int z) {
        return containsColumn(x, z) && (x == minX || x == maxX || z == minZ || z == maxZ);
    }

    public int sizeX() {
        return maxX - minX + 1;
    }

    public int sizeY() {
        return maxY - minY + 1;
    }

    public int sizeZ() {
        return maxZ - minZ + 1;
    }

    public int columns() {
        return sizeX() * sizeZ();
    }

    /** Index of a column in row-major order over the box; -1 outside. */
    public int columnIndex(int x, int z) {
        return containsColumn(x, z) ? (z - minZ) * sizeX() + (x - minX) : -1;
    }

    public Column columnAt(int index) {
        return new Column(minX + index % sizeX(), minZ + index / sizeX());
    }
}
