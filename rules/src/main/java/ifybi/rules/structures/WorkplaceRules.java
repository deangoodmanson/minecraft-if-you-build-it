package ifybi.rules.structures;

import ifybi.rules.Config;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.claim.BorderRules;
import ifybi.rules.domain.JobKind;
import ifybi.rules.world.Block;
import ifybi.rules.world.Column;
import ifybi.rules.world.EntitySpot;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The Workplace checklist (docs/mechanics/03-structures.md, "Workplace"). A
 * Workplace is a <b>building</b> and a <b>work area</b>, and the Inspector grades
 * both; the Grade is the lower of the two, and the capacity follows from it.
 *
 * <ul>
 * <li>The <b>building</b> passes the House checklist with the bed replaced by the
 *     Job's anchor, a vanilla workstation, and is graded on the five House
 *     criteria with the furnishing list specialized per Job. Faults use the House
 *     wording ({@link HouseRules}, {@link Anchor}).
 * <li>The <b>work area</b> is a <b>yard</b> for Farmer, Butcher and Shepherd, a
 *     <b>radius</b> from the entry door for Lumberjack, Fisher and Quarrier, and
 *     the <b>building itself</b> for Smith, Teacher and Scholar. What it counts,
 *     and the count each Grade wants, is {@link WorkplaceSpec}.
 * </ul>
 *
 * <p>A yard is "found with the Border's barrier rule at small scale", so it is
 * literally {@link BorderRules} run from the column outside the yard door: the
 * yard is whatever a walking creature coming from outside cannot reach, which is
 * why the barn is part of the fence
 * (docs/mechanics/02-towns-and-plots.md, "Barrier columns").
 */
public final class WorkplaceRules {

    private static final Comparator<Pos> ORDER =
            Comparator.comparingInt(Pos::y).thenComparingInt(Pos::z).thenComparingInt(Pos::x);

    private WorkplaceRules() {
    }

    /** The whole checklist, from the Plot's {@code [Work]} or {@code [School]} sign. */
    public static WorkplaceCheck check(Config cfg, Snapshot snap, Sign sign, JobKind job) {
        Pos door = sign.door();
        if (door == null || !snap.block(door).doorLike()) {
            return WorkplaceCheck.failed(List.of(Faults.NO_SIGNED_DOOR));
        }
        return checkFromDoor(cfg, snap, Doors.canonical(snap, door), job);
    }

    /** The same checklist, entered at a door the caller already found. */
    public static WorkplaceCheck checkFromDoor(Config cfg, Snapshot snap, Pos door, JobKind job) {
        WorkplaceSpec spec = WorkplaceSpec.required(job);
        HouseCheck building = HouseRules.checkFromDoor(cfg, snap, door, spec.anchor(),
                spec.furnishings());

        List<String> faults = new ArrayList<>(building.faults());
        if (building.enclosure().isEmpty()) {
            // No interior to stand a workstation in; the building's faults say why,
            // and a work area measured against nothing would only add noise.
            return WorkplaceCheck.failed(faults);
        }

        Area area = area(cfg, snap, spec, building, door);
        faults.addAll(area.faults());

        List<Pos> counted = area.counted();
        int minLight = cfg.i("structures.house.minLight");
        // "Every counted block a Resident works on must be lit to 8 or more" (03).
        // The first dark one only: a House names every dark floor block because
        // there are a few dozen, and a dark quarry has a thousand.
        for (Pos p : counted) {
            if (!lit(snap, p, minLight)) {
                faults.add(Faults.dark(p));
                break;
            }
        }

        int areaGrade = area.measurable() ? spec.gradeFor(cfg, counted.size()) : 0;
        if (area.measurable() && areaGrade == 0) {
            faults.add(Faults.workAreaTooSmall(spec.grade1(cfg), spec.countedName()));
        }

        boolean pass = faults.isEmpty();
        int buildingGrade = building.grade();
        int grade = pass ? Math.min(buildingGrade, areaGrade) : 0;
        int capacity = pass ? capacity(cfg, grade) : 0;
        List<String> notes = new ArrayList<>();
        if (pass && buildingGrade != areaGrade) {
            notes.add("Grade " + grade + " is the lower of the building's " + buildingGrade
                    + " and the work area's " + areaGrade);
        }
        Pos anchor = building.beds().isEmpty() ? null : building.beds().get(0);

        return new WorkplaceCheck(pass, faults, buildingGrade, areaGrade, grade, capacity,
                anchor, building.enclosure(), area.cells(), counted, notes);
    }

    /**
     * Residents a Workplace of this Grade employs: 1, 1, 2, 3, 4
     * (03, "Grade and capacity", {@code structures.workplace.capacity}).
     */
    public static int capacity(Config cfg, int grade) {
        return grade < 1 ? 0 : cfg.i("structures.workplace.capacity.g" + Math.min(5, grade));
    }

    /**
     * A School's <b>places</b> for children: Teachers on staff times
     * {@code school.classSize}. "A Grade 3 School with two Teachers schools ten
     * children" (03, "Grade and capacity"). Its <em>capacity</em> is Teachers,
     * which is {@link #capacity(Config, int)} like any other Workplace; this is
     * the other number, and it is a rules function, not geometry.
     */
    public static int schoolPlaces(Config cfg, int teachersOnStaff) {
        return Math.max(0, teachersOnStaff) * cfg.i("school.classSize");
    }

    // ---- the work area ----------------------------------------------------

    /**
     * @param cells      the area as columns
     * @param counted    what it counted, in scan order
     * @param faults     why it is not an area at all, when it is not
     * @param measurable the area was found, so its count means something
     */
    private record Area(Set<Column> cells, List<Pos> counted, List<String> faults,
                        boolean measurable) {

        static Area broken(List<String> faults) {
            return new Area(Set.of(), List.of(), faults, false);
        }
    }

    private static Area area(Config cfg, Snapshot snap, WorkplaceSpec spec, HouseCheck building,
                             Pos door) {
        return switch (spec.area()) {
            case YARD -> yard(cfg, snap, spec, building);
            case RADIUS -> radius(cfg, snap, spec, door);
            case BUILDING -> inTheBuilding(snap, spec, building);
        };
    }

    /**
     * The yard: a sealed area outside one of the building's outdoor doors, found
     * with the Border's barrier rule at small scale, that contains no road, is
     * under {@code structures.yard.maxColumns} columns, and shares at least one
     * wall with the building (03).
     *
     * <p>Candidate doors are taken in position order and the first sound yard
     * wins; when none is sound the first candidate's faults are the ones the
     * player is told about, because a building usually has one door onto its yard
     * and being told about the street door helps nobody.
     */
    private static Area yard(Config cfg, Snapshot snap, WorkplaceSpec spec, HouseCheck building) {
        int cap = cfg.i("structures.yard.maxColumns");
        List<String> palette = RoadRules.palette(cfg);
        Set<Column> buildingColumns = buildingColumns(snap, building.enclosure());
        Area first = null;
        for (Pos outer : yardDoorsteps(snap, building.enclosure())) {
            if (RoadRules.isRoad(palette, snap.block(outer.down()))) {
                // "A door that opens onto the street has road on the other side and
                // is not the yard door" (03).
                continue;
            }
            Area candidate = yardFrom(snap, spec, outer.column(), cap, palette,
                    buildingColumns);
            if (candidate.faults().isEmpty()) {
                return candidate;
            }
            if (first == null) {
                first = candidate;
            }
        }
        return first != null ? first : Area.broken(List.of(Faults.NO_YARD));
    }

    private static Area yardFrom(Snapshot snap, WorkplaceSpec spec, Column start, int cap,
                                 List<String> palette, Set<Column> buildingColumns) {
        BorderCheck sealed = BorderRules.yard(snap, start, Integer.MAX_VALUE);
        if (!sealed.sealed()) {
            return Area.broken(List.of(Faults.yardNotSealed(sealed.leak())));
        }
        // The bitset runs row by row, so insertion order is already z then x: the
        // order every fault and every counted list downstream is reported in.
        Set<Column> cells = new LinkedHashSet<>();
        for (int i = sealed.columns().nextSetBit(0); i >= 0;
                i = sealed.columns().nextSetBit(i + 1)) {
            cells.add(sealed.box().columnAt(i));
        }

        List<String> faults = new ArrayList<>();
        // "Under 2,048 columns", read strictly, as the House fill's "under 4,096"
        // is read strictly (docs/m1/geometry-notes.md, note 15).
        if (cells.size() >= cap) {
            faults.add(Faults.yardTooLarge(cells.size(), cap));
        }
        // "Contains no road" means a road a walker could follow through the yard,
        // so the test runs over the yard's own ground: not the building inside it,
        // not the fence around it, and not a roof two blocks up. The road palette
        // holds stone brick and cobblestone, which is what barns and walls are
        // built of (docs/m1b/geometry-notes.md, note 3).
        // The ground and not the heightmap: an eave over the doorstep is a surface
        // too, and the yard is under it.
        int level = snap.groundY(start.x(), start.z());
        // A yard is thousands of columns and a handful of block ids; the palette
        // is globs, so it is matched once per id, as the road graph does it.
        java.util.Map<String, Boolean> memo = new java.util.HashMap<>();
        for (Column c : cells) {
            int y = snap.surfaceY(c.x(), c.z());
            if (y == Snapshot.NO_SURFACE || buildingColumns.contains(c)
                    || Math.abs(y - level) > 1) {
                continue;
            }
            Block surface = snap.block(c.x(), y, c.z());
            if (!surface.barrier()
                    && memo.computeIfAbsent(surface.id(), id -> RoadRules.isRoad(palette,
                            surface))) {
                faults.add(Faults.roadInYard(c));
                break;
            }
        }
        if (!sharesAWall(cells, buildingColumns, start)) {
            faults.add(Faults.YARD_NOT_TOUCHING);
        }
        if (!faults.isEmpty()) {
            return new Area(cells, List.of(), faults, false);
        }
        return new Area(cells, countInYard(snap, spec, cells), List.of(), true);
    }

    /**
     * "Shares at least one wall with the building": a column of the building's
     * own, in the yard, that is not the doorway the yard was entered by. Every
     * yard touches its door — the door is how it was found — so the doorstep and
     * the columns around it are what a shared wall has to be more than. A barn
     * whose back wall is the fence shares eight; a field at the end of a fenced
     * corridor shares none (docs/m1b/geometry-notes.md, note 2).
     */
    private static boolean sharesAWall(Set<Column> yard, Set<Column> building, Column doorstep) {
        for (Column c : yard) {
            if (!building.contains(c)) {
                continue;
            }
            if (Math.abs(c.x() - doorstep.x()) <= 1 && Math.abs(c.z() - doorstep.z()) <= 1) {
                continue;
            }
            return true;
        }
        return false;
    }

    /**
     * The standing positions outside every outdoor door on the building's
     * boundary, in position order: where a yard can begin (03).
     */
    private static List<Pos> yardDoorsteps(Snapshot snap, Set<Pos> enclosure) {
        List<Pos> out = new ArrayList<>();
        for (Pos door : boundaryDoors(snap, enclosure)) {
            if (!Doors.outdoor(snap, door)) {
                continue;
            }
            for (Pos outer : HouseRules.outerSides(snap, enclosure, door)) {
                if (!enclosure.contains(outer)) {
                    out.add(outer);
                }
            }
        }
        out.sort(ORDER);
        return out;
    }

    /** Every door on the enclosure's boundary, lowest half, in position order. */
    private static List<Pos> boundaryDoors(Snapshot snap, Set<Pos> enclosure) {
        Set<Pos> out = new LinkedHashSet<>();
        for (Pos cell : enclosure) {
            for (Pos n : Fills.neighbours(cell)) {
                if (!enclosure.contains(n) && snap.block(n).doorLike()) {
                    out.add(Doors.canonical(snap, n));
                }
            }
        }
        List<Pos> sorted = new ArrayList<>(out);
        sorted.sort(ORDER);
        return sorted;
    }

    /** The building's own columns: its interior and the walls around it. */
    private static Set<Column> buildingColumns(Snapshot snap, Set<Pos> enclosure) {
        Set<Column> out = new java.util.HashSet<>();
        for (Pos p : enclosure) {
            out.add(p.column());
            for (Pos n : Fills.neighbours(p)) {
                if (!enclosure.contains(n) && snap.contains(n)) {
                    out.add(n.column());
                }
            }
        }
        return out;
    }

    /**
     * "Everything within a radius of the building's entry door, because a forest,
     * a lake, and a pit cannot be fenced sensibly" (03). Horizontal distance is
     * Euclidean; the vertical reach is the same radius, which 03 does not state
     * and something had to bound (docs/m1b/geometry-notes.md, note 6).
     */
    private static Area radius(Config cfg, Snapshot snap, WorkplaceSpec spec, Pos door) {
        int r = spec.radius(cfg);
        Set<Column> cells = new LinkedHashSet<>();
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                if (dx * dx + dz * dz > r * r) {
                    continue;
                }
                int x = door.x() + dx;
                int z = door.z() + dz;
                if (snap.bounds().containsColumn(x, z)) {
                    cells.add(new Column(x, z));
                }
            }
        }
        int minY = Math.max(snap.bounds().minY(), door.y() - r);
        int maxY = Math.min(snap.bounds().maxY(), door.y() + r);
        List<Pos> counted = new ArrayList<>();
        for (Column c : cells) {
            switch (spec.counted()) {
                case LOGS_UNDER_LEAVES -> {
                    int highestLeaves = Integer.MIN_VALUE;
                    for (int y = maxY; y >= minY; y--) {
                        if (snap.block(c.x(), y, c.z()).leaves()) {
                            highestLeaves = y;
                            break;
                        }
                    }
                    for (int y = minY; y < highestLeaves; y++) {
                        if (snap.block(c.x(), y, c.z()).log()) {
                            counted.add(c.at(y));
                        }
                    }
                }
                case WATER_SURFACE -> {
                    for (int y = minY; y <= maxY; y++) {
                        if (snap.waterSurface(c.x(), y, c.z())) {
                            counted.add(c.at(y));
                        }
                    }
                }
                case EXPOSED_STONE -> {
                    for (int y = minY; y <= maxY; y++) {
                        if (snap.exposedStoneFace(c.x(), y, c.z())) {
                            counted.add(c.at(y));
                        }
                    }
                }
                default -> throw new IllegalStateException(
                        "a radius area counts blocks, not " + spec.counted());
            }
        }
        counted.sort(ORDER);
        return new Area(cells, counted, List.of(), true);
    }

    /**
     * The building itself is the work area for Smith, Teacher and Scholar: the
     * Job's counted blocks inside its enclosure or standing against it (03).
     */
    private static Area inTheBuilding(Snapshot snap, WorkplaceSpec spec, HouseCheck building) {
        Set<String> categories = spec.countedCategories();
        List<Pos> counted = new ArrayList<>();
        Set<Pos> seen = new java.util.HashSet<>();
        for (Pos p : building.enclosure()) {
            addCounted(snap, p, categories, counted, seen);
            for (Pos n : Fills.neighbours(p)) {
                if (!building.enclosure().contains(n)) {
                    addCounted(snap, n, categories, counted, seen);
                }
            }
        }
        counted.sort(ORDER);
        Set<Column> cells = new LinkedHashSet<>();
        for (Pos p : building.enclosure()) {
            cells.add(p.column());
        }
        return new Area(cells, counted, List.of(), true);
    }

    private static void addCounted(Snapshot snap, Pos p, Set<String> categories, List<Pos> out,
                                   Set<Pos> seen) {
        String f = snap.block(p).furnishing();
        if (f != null && categories.contains(f) && seen.add(p)) {
            out.add(p);
        }
    }

    /** What a yard counts: farmland with a crop on it, or the animals standing in it. */
    private static List<Pos> countInYard(Snapshot snap, WorkplaceSpec spec, Set<Column> cells) {
        List<Pos> counted = new ArrayList<>();
        if (spec.counted() == WorkplaceSpec.Counted.HYDRATED_FARMLAND) {
            for (Column c : cells) {
                int surface = snap.groundY(c.x(), c.z());
                if (surface == Snapshot.NO_SURFACE) {
                    continue;
                }
                // A crop does not block motion, so the farmland under it is the
                // ground; the window either side of it carries a reader whose
                // heightmap says otherwise. The ground, not the heightmap: a
                // roof over a field is a surface too, and the farmland is
                // under it, not around it.
                for (int y = surface - 2; y <= surface + 2; y++) {
                    Block b = snap.block(c.x(), y, c.z());
                    if (b.hydratedFarmland() && snap.block(c.x(), y + 1, c.z()).crop()) {
                        counted.add(c.at(y));
                    }
                }
            }
            counted.sort(ORDER);
            return counted;
        }
        for (EntitySpot e : snap.entities()) {
            boolean wanted = spec.counted() == WorkplaceSpec.Counted.SHEEP
                    ? e.is(EntitySpot.SHEEP)
                    : e.meatAnimal();
            if (wanted && cells.contains(e.column())) {
                counted.add(e.pos());
            }
        }
        counted.sort(ORDER);
        return counted;
    }

    /**
     * Lit to 8 where the work happens: by a lamp, or by the sky.
     *
     * <p>Two things stand between the sentence in 03 — "every counted block a
     * Resident works on must be lit to 8 or more; pens and tunnels that are dark
     * fail" — and code that means it.
     *
     * <p>The first is that a solid block carries no block light in Minecraft, so
     * a log or a stone face is judged by the open block beside it: the light a
     * Resident stands in to work it (docs/m1b/geometry-notes.md, note 5).
     *
     * <p>The second is that {@link Snapshot#blockLight} is <b>night</b> light and
     * the sun is not in it, so read as it stands the rule fails every open field,
     * every lake and every forest: a Lumberjack would have to torch a hundred and
     * forty-four trunks and a Fisher two hundred and forty water blocks. That is
     * not what 03 asks for — it names <em>pens and tunnels</em>, and both of those
     * are under cover. So a counted block open to the sky is lit by the sun and
     * the rule does not touch it; a covered one must have a lamp. This is the
     * world half's reading (docs/m1b/world-notes.md, note 6), and one of the two
     * places these rules were wrong against a scene the docs say should pass
     * (docs/m1b/integration-notes.md).
     *
     * <p>A tree is neither a pen nor a tunnel. The logs inside its canopy touch
     * only logs and leaves, so no lamp could reach them and every ordinary oak
     * failed; a log is judged by the open air around its whole tree instead.
     */
    static boolean lit(Snapshot snap, Pos p, int minLight) {
        if (snap.block(p).log()) {
            return treeLit(snap, p, minLight);
        }
        if (litAt(snap, p, minLight)) {
            return true;
        }
        for (Pos n : Fills.neighbours(p)) {
            Block b = snap.block(n);
            if (!b.isOutside() && b.passable() && litAt(snap, n, minLight)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A log is lit when any open block beside its tree is: out through the logs
     * and leaves it touches, no further than {@link #TREE_REACH} blocks.
     */
    private static boolean treeLit(Snapshot snap, Pos log, int minLight) {
        Set<Pos> seen = new java.util.HashSet<>(Set.of(log));
        java.util.ArrayDeque<Pos> queue = new java.util.ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            Pos p = queue.poll();
            if (litAt(snap, p, minLight)) {
                return true;
            }
            for (Pos n : Fills.neighbours(p)) {
                Block b = snap.block(n);
                if (b.isOutside() || !seen.add(n)) {
                    continue;
                }
                if (b.passable()) {
                    if (litAt(snap, n, minLight)) {
                        return true;
                    }
                } else if ((b.log() || b.leaves()) && within(log, n)) {
                    queue.add(n);
                }
            }
        }
        return false;
    }

    /** The widest canopy a sapling grows reaches about this far from its logs. */
    private static final int TREE_REACH = 6;

    private static boolean within(Pos a, Pos b) {
        return Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()) + Math.abs(a.z() - b.z())
                <= TREE_REACH;
    }

    /** Under the open sky, or under a lamp. */
    private static boolean litAt(Snapshot snap, Pos p, int minLight) {
        return snap.skyVisible(p) || snap.blockLight(p) >= minLight;
    }
}
