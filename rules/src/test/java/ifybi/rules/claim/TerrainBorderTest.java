package ifybi.rules.claim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Tier;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridSnapshot;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The Border fill over two real towns from a live server, their 81x81
 * surfaces around the Town Hall baked from the world's own heightmap, walked
 * down to standable ground the way the reader does (docs/m4/border-notes.md).
 *
 * <p>"dawn" ({@code terrain/dawn-hamlet.txt}): a fenced plateau at y 88 with a
 * house built into the fence's north-east corner, its door under a solid
 * lintel and a slab roof, so from above the door column is a wall top and the
 * interior is a pocket. Under the old rule, where a drop never sealed, a walker
 * could jump onto the roof from the ground outside and drop into the yard, and
 * the town read "Open at the Town Hall" for two dawns.
 *
 * <p>"Minas Caladren" ({@code terrain/minas-caladren.txt}): a fenced compound
 * split by a stream, on a plateau over broken, cliffy ground. Under the rule
 * as first shipped — everything the outside cannot reach — its Claim was 1,895
 * columns, most of them a cliff-bound shelf beyond the town no walker could
 * get to from anywhere, and {@code /town scan} painted gold over all of it.
 */
class TerrainBorderTest {

    private static final Column HALL = new Column(-1071, 163);
    private static final Column GATE = new Column(-1043, 163);
    private static final Column MINAS_HALL = new Column(-15, 658);

    private final Config cfg = Config.defaults();

    @Test
    void theFenceSealsThePlateauAndTheRoofIsNotAWayIn() {
        // The plateau's two closed gates (north, at -1059, 152, and east, at
        // -1043, 163) no longer seal on their own (02, "Flags"); this story is
        // the fence and the roof, so they stand as fence here, and
        // aFlagOnTheGatepostClosesTheGate below is the gate's own.
        Terrain t = Terrain.load("terrain/dawn-hamlet.txt")
                .doorsAsWalls(new Column(-1059, 152), GATE);
        BorderCheck b = BorderRules.check(cfg, t.snapshot(), t.grid(HALL), Tier.HAMLET);
        assertTrue(b.sealed(), b.surveyText());
        // The fence rectangle, 33 by 28 with the fence line: exactly what the
        // live town read, and nothing beyond it.
        assertEquals(924, b.area());
        for (int x = -1075; x <= -1043; x++) {
            for (int z = 152; z <= 179; z++) {
                assertTrue(b.contains(t.grid(new Column(x, z))), "fenced column " + x + ", " + z);
            }
        }
        assertTrue(b.contains(t.grid(HALL)));
        assertTrue(b.walkable(t.grid(HALL).x(), t.grid(HALL).z()));
        Column inside = t.grid(new Column(-1047, 156));
        assertTrue(b.walkable(inside.x(), inside.z()),
                "the walker opens the door under its lintel and walks in");
        assertTrue(b.contains(t.grid(new Column(-1047, 152))), "the fence behind the house");
        assertTrue(b.contains(t.grid(new Column(-1075, 152))), "the north-west corner post");
        assertFalse(b.contains(t.grid(new Column(-1041, 156))), "the hillside east of the house");
        assertFalse(b.contains(t.grid(new Column(-1071, 150))), "the field north of the fence");
    }

    @Test
    void theClaimIsWhatAWalkerReachesNotEverythingTheOutsideCannot() {
        // Baked after Rob opened a two-column gap in the east wall at (7, 648)
        // and (7, 649): the walker comes down from the east hills and names it.
        // The compound's gates and doors no longer seal on their own (02,
        // "Flags"); they stand as walls here so the gap stays the story.
        Terrain open = Terrain.load("terrain/minas-caladren.txt").doorsAsWalls();
        BorderCheck o = BorderRules.check(cfg, open.snapshot(), open.grid(MINAS_HALL), Tier.HAMLET);
        assertFalse(o.sealed());
        assertFalse(o.noBorder());
        assertTrue(o.leak().equals(open.grid(new Column(7, 648)))
                || o.leak().equals(open.grid(new Column(7, 649))), "the gap: " + o.openText());
        // The route is reported at the walker's own level: under the acacia
        // canopy and the rock arch east of the wall, the ground at 143-145 in
        // the world, not the tops at 151-155.
        for (Column c : o.route()) {
            int y = o.groundY(c.x(), c.z()) - 64 + open.originY;
            assertTrue(y >= 140 && y <= 156, "route level at " + c + " is y " + y);
        }

        // The gap closed with two fence posts at the height of their neighbours.
        int fy = -1;
        for (int y = open.originY; y < open.originY + 50; y++) {
            if (open.at(7, y, 647) == 'F') {
                fy = y;
            }
        }
        Terrain t = open.with(7, fy, 648, 'F').with(7, fy, 649, 'F');
        BorderCheck b = BorderRules.check(cfg, t.snapshot(), t.grid(MINAS_HALL), Tier.HAMLET);
        assertTrue(b.sealed(), b.surveyText());
        // The whole fenced compound: the one-deep stream through it waded, the
        // caves under it walked from their mouths, a strip along the ledge to
        // the south-west before the hillside climbs out of the band. One
        // column fewer than when its gates were gates (1,188): a gate column
        // as fence is absorbed into the Border where a gate was walked.
        assertEquals(1187, b.area());
        assertTrue(b.walkable(t.grid(MINAS_HALL).x(), t.grid(MINAS_HALL).z()));
        Column stream = t.grid(new Column(-20, 654));
        assertTrue(b.walkable(stream.x(), stream.z()), "a one-deep stream is waded");
        Column north = t.grid(new Column(-20, 650));
        assertTrue(b.walkable(north.x(), north.z()),
                "the compound across the stream is reached through it");
        Column cave = t.grid(new Column(-4, 658));
        assertTrue(b.walkable(cave.x(), cave.z()), "the cave mouth ten blocks from the Charter");
        assertFalse(b.contains(t.grid(new Column(-45, 670))),
                "the hillside beyond the two-block ledge is the world's, however far it climbs");
        assertFalse(b.contains(t.grid(new Column(-50, 640))), "the pond outside the fence");
    }

    /**
     * The 161-wide bake with its tunnel to the lake walled off at the box's
     * edge, and its gates and doors as walls: they no longer seal on their own
     * (02, "Flags"), and these stories are about other things.
     */
    private static Terrain minasBig() {
        Terrain t = Terrain.load("terrain/minas-big.txt").doorsAsWalls();
        for (int y = 69; y <= 73; y++) {
            t = t.with(63, y, 600, '#').with(64, y, 600, '#');
        }
        return t;
    }

    @Test
    void theTunnelToTheLakeLeavesTheBoxAndTheBoxGrows() {
        // Rob's tunnel runs sixty blocks north under the mountain to the lake
        // shore at y 65, past the 161 box's north edge: the outside is seeded
        // in the tunnel and names it. The box grows and, 321 wide, the same
        // scene seals with the shore inside.
        Terrain t = Terrain.load("terrain/minas-big.txt").doorsAsWalls();
        BorderCheck open = BorderRules.check(cfg, t.snapshot(), t.grid(MINAS_HALL), Tier.HAMLET);
        assertFalse(open.sealed());
        assertEquals(t.grid(new Column(63, 600)), open.leak(), open.openText());
        int side = t.size - 1;
        assertEquals(side * 2, BorderRules.grownBox(cfg, Tier.HAMLET, side, open));
    }

    @Test
    void theWalkerLeavesByTheTownsOwnDoorAndClimbsTheRoofOntoTheMountain() {
        // The town's walker opens the north wall's iron door, wades the canal
        // on its stepping stone, walks round the outside of the walls, and
        // climbs the pitched roof of the hall against the mountain from its
        // east end, a block above the ground out there; the mountain top is
        // cliff-bound, so the outside never reaches it and it is all Claim.
        // Sixteen thousand columns on the live 320 box, and this 161 box cuts
        // the mountain: the cap is the brake, not the walk (border-notes,
        // sixth pass). Walled off from the hillside past the door, or with
        // the door a wall, the Claim would end at the compound. The 161 box
        // cannot show it: the hillside runs to its west edge and is outside.
        //
        // Every other gate and door stands as a wall here (02, "Flags"): the
        // story is the north door, which the walker passes either way.
        Terrain t = Terrain.load("terrain/minas-241.txt").doorsAsWalls()
                .with(-10, 148, 631, 'G').with(-10, 149, 631, 'G');
        BorderCheck b = BorderRules.check(cfg, t.snapshot(), t.grid(MINAS_HALL), Tier.HAMLET);
        assertTrue(b.sealed(), b.surveyText());
        assertTrue(b.tooLarge(), b.area() + " columns");
        assertTrue(b.walkable(t.grid(new Column(-10, 631)).x(), t.grid(new Column(-10, 631)).z()),
                "the north door");
        assertTrue(b.walkable(t.grid(new Column(10, 667)).x(), t.grid(new Column(10, 667)).z()),
                "the roof");
        assertTrue(b.contains(t.grid(new Column(-40, 700))), "the mountain");
    }

    @Test
    void aFlagOnTheWallTopClosesTheNorthDoor() {
        // The same scene with the town's flag planted on the wall top beside
        // the north door (the wall is two courses; the flag stands on it, and
        // its line runs at the ground's level below): the door's column is
        // flagged, both walkers stop there, and the Claim is the compound
        // again — the hillside past the door and the mountain stay the
        // world's.
        Terrain t = Terrain.load("terrain/minas-241.txt").doorsAsWalls()
                .with(-10, 148, 631, 'G').with(-10, 149, 631, 'G')
                .with(-11, 150, 631, 'J');
        BorderCheck b = BorderRules.check(cfg, t.snapshot(), t.grid(MINAS_HALL), Tier.HAMLET,
                "minecraft:white_banner");
        assertTrue(b.sealed(), b.surveyText());
        assertTrue(b.flagged(t.grid(new Column(-10, 631)).x(), t.grid(new Column(-10, 631)).z()),
                "the door's column");
        assertFalse(b.tooLarge(), b.area() + " columns");
        assertFalse(b.contains(t.grid(new Column(-40, 700))), "the mountain");
        assertFalse(b.contains(t.grid(new Column(-30, 618))), "the hillside past the door");
        assertTrue(b.contains(t.grid(new Column(-11, 631))), "the flag's own wall");
    }

    @Test
    void aFlagOnTheGatepostClosesTheGate() {
        // dawn's east gate at -1043, 163, its post at -1043, 162: gate and post
        // as they stand, the town is open at the gate; the flag on the post,
        // it seals at the fence's own 924.
        Terrain t = Terrain.load("terrain/dawn-hamlet.txt");
        BorderCheck open = BorderRules.check(cfg, t.snapshot(), t.grid(HALL), Tier.HAMLET,
                "minecraft:white_banner");
        assertFalse(open.sealed());
        int py = -1;
        for (int y = t.originY; y < t.originY + 60; y++) {
            if (t.at(-1043, y, 162) == 'F') {
                py = y;
            }
        }
        assertTrue(py > 0, "the gatepost");
        Terrain flagged = t.with(-1043, py + 1, 162, 'J');
        BorderCheck b = BorderRules.check(cfg, flagged.snapshot(), t.grid(HALL), Tier.HAMLET,
                "minecraft:white_banner");
        assertTrue(b.flagged(t.grid(GATE).x(), t.grid(GATE).z()), "the gate's column");
    }

    @Test
    void aStaircaseThatLeavesTheBoxNeedsABiggerBox() {
        // The yard's staircase runs down east to an iron door at the foot of
        // the mountain, on the box's east edge at x 65; the gate that once
        // closed the yard is gone and the door holds alone. Door gone too, the
        // outside is seeded at the foot of the stairs, climbs them into the
        // square, and names the doorway on the edge; the box grows.
        Terrain t = minasBig();
        Column hall = t.grid(MINAS_HALL);
        Terrain bare = t.with(65, 126, 658, '.').with(65, 127, 658, '.');
        BorderCheck open = BorderRules.check(cfg, bare.snapshot(), hall, Tier.HAMLET);
        assertFalse(open.sealed());
        assertEquals(t.grid(new Column(65, 658)), open.leak(), open.openText());
        assertEquals(t.grid(new Column(65, 658)), open.route().get(0),
                "the walker started on the box's east edge");
        assertTrue(open.route().contains(t.grid(new Column(50, 657))), "and climbed the stairs");
        int side = t.size - 1;
        assertEquals(side * 2, BorderRules.grownBox(cfg, Tier.HAMLET, side, open),
                "and the box grows again");
    }

    @Test
    void aHouseBuiltThroughTheFenceLineIsInTheClaim() {
        // The family GameTest's scene: the hamlet plate with a school and two
        // houses, one of them standing on and past the east fence line, its far
        // wall beside outside ground. The walker touches its near wall; the
        // Claim follows the wall top over it, and takes the fence behind. The
        // test framework's barrier ceiling two above the roofs is a level of
        // its own, which the outside walks and the town ignores.
        Terrain t = Terrain.load("terrain/gametest-family.txt");
        Column hall = t.grid(new Column(-931744, 2410871));
        BorderCheck b = BorderRules.check(cfg, t.snapshot(), hall, Tier.HAMLET);
        assertTrue(b.sealed(), b.surveyText());
        assertEquals(296, b.area());
        assertTrue(b.contains(t.grid(new Column(-931744 + 8, 2410871))),
                "the house that stands through the fence line");
        Column schoolRoom = t.grid(new Column(-931744 - 3, 2410871 - 4));
        assertTrue(b.walkable(schoolRoom.x(), schoolRoom.z()),
                "the walker opens the school door and walks in");
        assertTrue(b.contains(t.grid(new Column(-931744 - 8, 2410871 - 5))),
                "the fence behind the school");
    }

    @Test
    void anOpenGateIsNamedAsTheGap() {
        Terrain t = Terrain.load("terrain/dawn-hamlet.txt");
        int gateY = -1;
        for (int y = t.originY; y < t.originY + 60; y++) {
            if (t.at(GATE.x(), y, GATE.z()) == 'G') {
                gateY = y;
            }
        }
        assertTrue(gateY >= 0, "the gate is closed in the baked scene");
        // Open or shut, the gate is a passage now (02, "Flags"); the plateau's
        // other gate, to the north, stands as fence so this one is the way in.
        t = t.doorsAsWalls(new Column(-1059, 152)).with(GATE.x(), gateY, GATE.z(), 'g');
        BorderCheck b = BorderRules.check(cfg, t.snapshot(), t.grid(HALL), Tier.HAMLET);
        assertFalse(b.sealed());
        assertFalse(b.noBorder());
        assertEquals(t.grid(GATE), b.leak());
        assertEquals("Open at " + t.grid(GATE).text() + ": the gateway needs a flag", b.openText());
        assertEquals(t.grid(HALL), b.route().get(b.route().size() - 1), "the route ends at the Hall");
        assertTrue(b.route().contains(t.grid(GATE)), "the route passes the gate");
    }

    @Test
    void noFenceAtAllIsOpenFromTheBoxEdge() {
        // Every fence gone: the walker comes in over the plateau. On real ground
        // its way in still narrows somewhere — here between two rises at the
        // box edge — so the survey names that column rather than a side; the
        // flat-ground case, where nothing narrows and the side is named, is
        // BorderRulesTest.aStreamOneDeepIsWadedNotABorder.
        Terrain t = Terrain.load("terrain/dawn-hamlet.txt").unfenced();
        BorderCheck b = BorderRules.check(cfg, t.snapshot(), t.grid(HALL), Tier.HAMLET);
        assertFalse(b.sealed());
        assertFalse(b.openText().isEmpty());
        assertEquals(t.grid(HALL), b.route().get(b.route().size() - 1), "the route ends at the Hall");
        Column edge = b.route().get(0);
        assertTrue(edge.x() == 0 || edge.z() == 0 || edge.x() == 80 || edge.z() == 80,
                "the route starts on the search box edge: " + edge);
    }

    /**
     * A baked scene as a layered grid: one run-length-encoded column per line,
     * every block from the fixture's lowest y up (tools/border/terrain.py bake).
     */
    static final class Terrain {
        final int originX;
        final int originZ;
        final int originY;
        final int size;
        /** {@code column[z][x]} is the column's blocks from originY up, one char each. */
        final String[][] column;

        private Terrain(int originX, int originZ, int originY, int size, String[][] column) {
            this.originX = originX;
            this.originZ = originZ;
            this.originY = originY;
            this.size = size;
            this.column = column;
        }

        static Terrain load(String resource) {
            List<String> lines = new ArrayList<>();
            try (InputStream in = TerrainBorderTest.class.getClassLoader()
                    .getResourceAsStream(resource)) {
                if (in == null) {
                    throw new IllegalStateException("no resource " + resource);
                }
                // Comments precede the origin line; after it every line is a
                // column, and a column may well begin with a solid block.
                boolean header = true;
                for (String l : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                    if (l.isBlank() || (header && l.startsWith("#"))) {
                        continue;
                    }
                    header = false;
                    lines.add(l.trim());
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            String[] origin = lines.get(0).split(" ");
            int ox = Integer.parseInt(origin[1]);
            int oz = Integer.parseInt(origin[2]);
            int oy = Integer.parseInt(origin[3]);
            int size = Integer.parseInt(origin[4]);
            String[][] column = new String[size][size];
            int at = 1;
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    column[z][x] = expand(lines.get(at++));
                }
            }
            return new Terrain(ox, oz, oy, size, column);
        }

        private static String expand(String rle) {
            StringBuilder out = new StringBuilder();
            int i = 0;
            while (i < rle.length()) {
                char c = rle.charAt(i++);
                int run = 0;
                while (i < rle.length() && Character.isDigit(rle.charAt(i))) {
                    run = run * 10 + (rle.charAt(i++) - '0');
                }
                out.append(String.valueOf(c).repeat(Math.max(1, run)));
            }
            return out.toString();
        }

        /** World column to grid column. */
        Column grid(Column world) {
            return new Column(world.x() - originX, world.z() - originZ);
        }

        /** The block char at a world position, '.' above the band. */
        char at(int wx, int wy, int wz) {
            String c = column[wz - originZ][wx - originX];
            int k = wy - originY;
            return k < 0 ? '#' : k >= c.length() ? '.' : c.charAt(k);
        }

        /**
         * The same scene with one block replaced. A {@code y} at or past the
         * top of the column's own band (planting a flag over a short fence
         * post, say) pads the column with '.' up to it first.
         */
        Terrain with(int wx, int wy, int wz, char block) {
            String[][] c = new String[size][];
            for (int z = 0; z < size; z++) {
                c[z] = column[z].clone();
            }
            String col = c[wz - originZ][wx - originX];
            int k = wy - originY;
            if (k >= col.length()) {
                col = col + ".".repeat(k - col.length() + 1);
            }
            c[wz - originZ][wx - originX] = col.substring(0, k) + block + col.substring(k + 1);
            return new Terrain(originX, originZ, originY, size, c);
        }

        /**
         * Every gate and door, open or shut, replaced by fence — a wall to
         * everyone — or only those in the given world columns.
         */
        Terrain doorsAsWalls(Column... only) {
            Set<Column> keep = only.length == 0 ? null : Set.of(only);
            String[][] c = new String[size][];
            for (int z = 0; z < size; z++) {
                c[z] = new String[size];
                for (int x = 0; x < size; x++) {
                    boolean swap = keep == null
                            || keep.contains(new Column(originX + x, originZ + z));
                    c[z][x] = swap ? column[z][x].replace('G', 'F').replace('g', 'F')
                            : column[z][x];
                }
            }
            return new Terrain(originX, originZ, originY, size, c);
        }

        /** Every fence, gate, wall and banner replaced by air. */
        Terrain unfenced() {
            String[][] c = new String[size][];
            for (int z = 0; z < size; z++) {
                c[z] = new String[size];
                for (int x = 0; x < size; x++) {
                    c[z][x] = column[z][x].replace('F', '.').replace('G', '.').replace('g', '.')
                            .replace('J', '.');
                }
            }
            return new Terrain(originX, originZ, originY, size, c);
        }

        GridSnapshot snapshot() {
            int height = 0;
            for (String[] row : column) {
                for (String c : row) {
                    height = Math.max(height, c.length());
                }
            }
            List<List<String>> layers = new ArrayList<>();
            for (int k = 0; k < height; k++) {
                List<String> rows = new ArrayList<>();
                for (int z = 0; z < size; z++) {
                    StringBuilder sb = new StringBuilder(size);
                    for (int x = 0; x < size; x++) {
                        String c = column[z][x];
                        char ch = k < c.length() ? c.charAt(k) : '.';
                        sb.append(ch == '#' ? 'Y' : ch);
                    }
                    rows.add(sb.toString());
                }
                layers.add(rows);
            }
            return GridSnapshot.layers(layers);
        }
    }
}
