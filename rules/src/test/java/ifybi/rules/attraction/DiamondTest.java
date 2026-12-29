package ifybi.rules.attraction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import ifybi.rules.world.Pos;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Finding a ballfield from its bases (docs/specs/ballfield-tourism.md, "The sign"). */
class DiamondTest {

    private static final Pos HOME = Pos.of(10, 64, 40);

    private static Set<Pos> square(int side) {
        return new HashSet<>(List.of(HOME, HOME.offset(side, 0, 0),
                HOME.offset(side, 0, -side), HOME.offset(0, 0, -side)));
    }

    @Test
    void theTemplatesFieldFacesNorthEast() {
        Diamond d = Diamond.find(square(14), HOME.offset(-2, 0, 1));
        assertEquals(new Diamond(HOME, 1, 0, 14), d);
        // First base is east, third is north: the bases in running order.
        assertEquals(List.of(HOME, Pos.of(24, 64, 40), Pos.of(24, 64, 26), Pos.of(10, 64, 26)),
                d.bases());
        assertEquals(Pos.of(16, 64, 34), d.place(6, 6), "the mound");
        assertEquals(Pos.of(9, 64, 41), d.place(-1, -1), "the catcher");
    }

    /** The same square read from each corner is a field facing a different way. */
    @Test
    void theSignSaysWhichCornerIsHomePlate() {
        Set<Pos> bases = square(14);
        Pos centre = Pos.of(17, 64, 33);
        for (Pos corner : bases) {
            int outX = Integer.signum(corner.x() - centre.x());
            int outZ = Integer.signum(corner.z() - centre.z());
            Diamond d = Diamond.find(bases, corner.offset(2 * outX, 0, 2 * outZ));
            assertNotNull(d);
            assertEquals(corner, d.home());
            assertEquals(bases, new HashSet<>(d.bases()));
            // Everyone in fair ground stands on the field, not behind it.
            Pos centreField = d.place(19, 19);
            assertEquals(-outX, Integer.signum(centreField.x() - centre.x()));
            assertEquals(-outZ, Integer.signum(centreField.z() - centre.z()));
            // Third base is on the batter's left: home, first, second turn left.
            Pos first = d.bases().get(1);
            Pos third = d.bases().get(3);
            int cross = (first.x() - corner.x()) * (third.z() - corner.z())
                    - (first.z() - corner.z()) * (third.x() - corner.x());
            assertEquals(-14 * 14, cross);
        }
    }

    @Test
    void theLayoutGrowsAndShrinksWithTheBases() {
        assertEquals(HOME.offset(12, 0, -12), Diamond.find(square(27), HOME).place(6, 6));
        assertEquals(HOME.offset(4, 0, -4), Diamond.find(square(9), HOME).place(6, 6));
        assertNull(Diamond.find(square(8), HOME));
        assertNull(Diamond.find(square(28), HOME));
    }

    @Test
    void whatIsNotADiamond() {
        Pos sign = HOME.offset(-2, 0, 1);
        for (Pos missing : square(14)) {
            Set<Pos> three = square(14);
            three.remove(missing);
            assertNull(Diamond.find(three, sign), "without " + missing);
        }
        Set<Pos> uneven = square(14);
        uneven.remove(HOME.offset(14, 0, 0));
        uneven.add(HOME.offset(14, 1, 0));
        assertNull(Diamond.find(uneven, sign), "first base a block higher");
        assertNull(Diamond.find(square(14), HOME.offset(-9, 0, 0)), "sign too far away");
    }

    /** The pitcher's rubber is a white carpet too, and may be near the sign. */
    @Test
    void otherCarpetsAreIgnored() {
        Set<Pos> bases = square(14);
        bases.add(HOME.offset(6, 0, -6));
        bases.add(HOME.offset(-1, 0, 0));
        assertEquals(new Diamond(HOME, 1, 0, 14), Diamond.find(bases, HOME.offset(-2, 0, 0)));
    }
}
