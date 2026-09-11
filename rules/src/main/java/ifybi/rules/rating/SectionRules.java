package ifybi.rules.rating;

import ifybi.rules.Config;
import ifybi.rules.domain.Claim;
import ifybi.rules.world.Block;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.Snapshot;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The Section grid a Visit exports and describes (docs/06-rating-service.md,
 * "Export"; docs/mechanics/08-reviewer-and-scoring.md, "How a Visit sees the
 * town"). Pure: a {@link Snapshot} and the geometry the mod's own structure
 * rules already computed go in, the grid and its export boxes come out.
 */
public final class SectionRules {

    private static final long FNV_OFFSET = 0xcbf29ce484222325L;
    private static final long FNV_PRIME = 0x100000001b3L;

    private SectionRules() {
    }

    /**
     * One Section: 64 by 64 columns ({@code rating.sectionSize}) aligned to the
     * Town Hall. {@code columns} is the Section's own horizontal footprint, at
     * the grid's vertical bounds ({@link Grid#minY()}, {@link Grid#maxY()}).
     * {@code hash} is an FNV-1a hash over every block id inside {@code columns}
     * within those vertical bounds, seeded with {@code (gx, gz)} so two
     * identical Sections still hash differently; it changes only when a block
     * inside this Section changes.
     */
    public record Section(int gx, int gz, Box columns, long hash) {
    }

    /**
     * The whole grid for one Visit: every Section that intersects the Claim and
     * is not empty, in ascending {@code (gz, gx)} order, plus the vertical
     * bounds every Section of this grid shares.
     */
    public record Grid(Column hall, int size, int minY, int maxY, List<Section> sections) {

        public Grid {
            sections = List.copyOf(sections);
        }
    }

    /**
     * Cuts the Claim into Sections aligned to the Town Hall: Section (0, 0) has
     * its min corner at the hall's column, so Section {@code (gx, gz)} covers
     * {@code x} in {@code [hall.x + gx*size, hall.x + gx*size + size-1]}, same
     * for {@code z}. Only Sections whose horizontal extent intersects the
     * Claim's box are considered, and among those a Section is skipped when it
     * holds no {@code structureColumns} and no {@code roadColumns} entry (08,
     * "Empty Sections are skipped").
     *
     * <p>The grid's vertical bounds are shared by every Section: {@code minY}
     * is 8 below the lowest of {@code structureBoxes}' {@code minY} (the
     * snapshot's own {@code minY} when there are no structures), {@code maxY}
     * is 8 above the highest surface ({@link Snapshot#surfaceY}) found over any
     * kept Section's columns (the snapshot's own {@code minY} when no Section is
     * kept), both clamped to {@code snap.bounds()}.
     *
     * <p>Returns an empty grid (no Sections) when the Claim was not measured
     * ({@link Claim#box()} is null): there is then no geometry to test a
     * Section's membership against.
     */
    public static Grid grid(Config cfg, Snapshot snap, Claim claim, Column hall,
                            List<Column> structureColumns, List<Column> roadColumns,
                            List<Box> structureBoxes) {
        int size = cfg.i("rating.sectionSize");

        if (claim.box() == null) {
            int y = snap.bounds().minY();
            return new Grid(hall, size, y, y, List.of());
        }

        Box claimBox = claim.box();
        int gxMin = Math.floorDiv(claimBox.minX() - hall.x(), size);
        int gxMax = Math.floorDiv(claimBox.maxX() - hall.x(), size);
        int gzMin = Math.floorDiv(claimBox.minZ() - hall.z(), size);
        int gzMax = Math.floorDiv(claimBox.maxZ() - hall.z(), size);

        record Kept(int gx, int gz, int minX, int maxX, int minZ, int maxZ) {
        }
        List<Kept> kept = new ArrayList<>();
        for (int gz = gzMin; gz <= gzMax; gz++) {
            for (int gx = gxMin; gx <= gxMax; gx++) {
                int minX = hall.x() + gx * size;
                int maxX = minX + size - 1;
                int minZ = hall.z() + gz * size;
                int maxZ = minZ + size - 1;
                if (hasAny(structureColumns, minX, maxX, minZ, maxZ)
                        || hasAny(roadColumns, minX, maxX, minZ, maxZ)) {
                    kept.add(new Kept(gx, gz, minX, maxX, minZ, maxZ));
                }
            }
        }

        int minY;
        if (structureBoxes.isEmpty()) {
            minY = snap.bounds().minY();
        } else {
            int lowest = Integer.MAX_VALUE;
            for (Box b : structureBoxes) {
                lowest = Math.min(lowest, b.minY());
            }
            minY = lowest - 8;
        }
        minY = clamp(minY, snap.bounds().minY(), snap.bounds().maxY());

        int maxY;
        if (kept.isEmpty()) {
            maxY = snap.bounds().minY();
        } else {
            int highest = Integer.MIN_VALUE;
            for (Kept k : kept) {
                for (int x = k.minX(); x <= k.maxX(); x++) {
                    for (int z = k.minZ(); z <= k.maxZ(); z++) {
                        int surface = snap.surfaceY(x, z);
                        if (surface != Snapshot.NO_SURFACE) {
                            highest = Math.max(highest, surface);
                        }
                    }
                }
            }
            maxY = highest == Integer.MIN_VALUE ? snap.bounds().minY() : highest + 8;
        }
        maxY = clamp(maxY, snap.bounds().minY(), snap.bounds().maxY());

        List<Section> sections = new ArrayList<>(kept.size());
        for (Kept k : kept) {
            Box columns = new Box(k.minX(), minY, k.minZ(), k.maxX(), maxY, k.maxZ());
            long hash = hashSection(snap, k.gx(), k.gz(), columns);
            sections.add(new Section(k.gx(), k.gz(), columns, hash));
        }
        return new Grid(hall, size, minY, maxY, sections);
    }

    /**
     * The Section's export box (06, "Export"): its columns grown by
     * {@code rating.skirt} on every horizontal side, the grid's vertical bounds
     * unchanged.
     */
    public static Box exportBox(Section s, Grid g, int skirt) {
        Box c = s.columns();
        return new Box(c.minX() - skirt, g.minY(), c.minZ() - skirt,
                c.maxX() + skirt, g.maxY(), c.maxZ() + skirt);
    }

    /**
     * A House export box (06, "Export", "A House export"): the Building's
     * bounding box plus 6 on every horizontal side and 4 below, unchanged
     * above.
     */
    public static Box houseBox(Box building) {
        return new Box(building.minX() - 6, building.minY() - 4, building.minZ() - 6,
                building.maxX() + 6, building.maxY(), building.maxZ() + 6);
    }

    /**
     * The Section's direction from the Town Hall, for the Notebook (08, "The
     * Notebook"): {@code "here"} for {@code (0, 0)}, else one or two of
     * {@code "north"}/{@code "south"} and {@code "east"}/{@code "west"} joined
     * with a hyphen when both apply ({@code gz} negative is north, {@code gx}
     * positive is east).
     */
    public static String compass(Section s) {
        String ns = s.gz() < 0 ? "north" : s.gz() > 0 ? "south" : null;
        String ew = s.gx() > 0 ? "east" : s.gx() < 0 ? "west" : null;
        if (ns == null && ew == null) {
            return "here";
        }
        if (ns == null) {
            return ew;
        }
        if (ew == null) {
            return ns;
        }
        return ns + "-" + ew;
    }

    private static boolean hasAny(List<Column> columns, int minX, int maxX, int minZ, int maxZ) {
        for (Column c : columns) {
            if (c.x() >= minX && c.x() <= maxX && c.z() >= minZ && c.z() <= maxZ) {
                return true;
            }
        }
        return false;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.min(hi, Math.max(lo, v));
    }

    /** FNV-1a over every block id in {@code columns}, x then z then y, seeded with {@code (gx, gz)}. */
    private static long hashSection(Snapshot snap, int gx, int gz, Box columns) {
        long h = FNV_OFFSET;
        h = fnv1aInt(h, gx);
        h = fnv1aInt(h, gz);
        for (int x = columns.minX(); x <= columns.maxX(); x++) {
            for (int z = columns.minZ(); z <= columns.maxZ(); z++) {
                for (int y = columns.minY(); y <= columns.maxY(); y++) {
                    Block b = snap.block(x, y, z);
                    h = fnv1aString(h, b.id());
                }
            }
        }
        return h;
    }

    private static long fnv1aInt(long h, int v) {
        for (int shift = 24; shift >= 0; shift -= 8) {
            h = fnv1aByte(h, (byte) (v >>> shift));
        }
        return h;
    }

    private static long fnv1aString(long h, String s) {
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            h = fnv1aByte(h, b);
        }
        return h;
    }

    private static long fnv1aByte(long h, byte b) {
        h ^= (b & 0xffL);
        h *= FNV_PRIME;
        return h;
    }
}
