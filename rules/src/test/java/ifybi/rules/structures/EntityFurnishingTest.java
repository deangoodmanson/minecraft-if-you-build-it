package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.world.EntitySpot;
import ifybi.rules.world.GridSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * "Paintings and item frames are entities, not blocks, and count once the reader
 * copies entities into the snapshot (M1b)"
 * (docs/mechanics/03-structures.md, "Grade").
 */
class EntityFurnishingTest {

    private final Config cfg = Config.defaults();

    private HouseCheck check(GridSnapshot g) {
        return HouseRules.check(cfg, g, Grids.sign(g));
    }

    /** The Grade-criteria house of HouseGradeTest, thirty floor blocks. */
    private GridSnapshot house() {
        return Grids.town(HouseGradeTest.GROUND12, HouseGradeTest.THIRTY);
    }

    @Test
    void aPaintingIsTheThirdFurnishing() {
        GridSnapshot two = house().with(4, 65, 3, 'C').with(5, 65, 3, 'U');
        assertFalse(check(two).has(GradeCriterion.FURNISHINGS),
                "a crafting table and a furnace are two kinds");

        GridSnapshot three = two.with(6, 65, 3, 'A');
        assertEquals(1, three.entities().size());
        assertEquals(EntitySpot.PAINTING, three.entities().get(0).kind());
        assertTrue(check(three).has(GradeCriterion.FURNISHINGS),
                "the painting is the third");
    }

    @Test
    void anItemFrameCountsAndIsTheSameKindAsAPainting() {
        GridSnapshot framed = house().with(4, 65, 3, 'C').with(5, 65, 3, 'a');
        assertFalse(check(framed).has(GradeCriterion.FURNISHINGS),
                "a crafting table and an item frame are two kinds");

        // A painting beside the item frame is not a third kind: 03 counts kinds.
        GridSnapshot both = framed.with(6, 65, 3, 'A');
        assertFalse(check(both).has(GradeCriterion.FURNISHINGS),
                "a painting and an item frame are one kind between them");

        GridSnapshot furnished = framed.with(6, 65, 3, 'U');
        assertTrue(check(furnished).has(GradeCriterion.FURNISHINGS));
    }

    @Test
    void anEntityOutsideTheHouseIsNotItsFurnishing() {
        GridSnapshot g = house().with(4, 65, 3, 'C').with(5, 65, 3, 'U')
                .withEntity(6, 65, 8, EntitySpot.PAINTING);
        assertFalse(check(g).has(GradeCriterion.FURNISHINGS),
                "a painting out in the street furnishes nothing");
    }

    @Test
    void theWithEntityHelperPlacesOneWhereNoLegendCharacterDoes() {
        GridSnapshot g = house().with(4, 65, 3, 'C').with(5, 65, 3, 'U')
                .withEntity(6, 65, 3, EntitySpot.GLOW_ITEM_FRAME);
        assertEquals(List.of(EntitySpot.of(EntitySpot.GLOW_ITEM_FRAME, 6, 65, 3)), g.entities());
        assertTrue(check(g).has(GradeCriterion.FURNISHINGS));
    }

    @Test
    void anArmourStandIsAFurnishingAndAnAnimalIsNot() {
        GridSnapshot stand = house().with(4, 65, 3, 'C').with(5, 65, 3, 'U')
                .with(6, 65, 3, 'n');
        assertTrue(check(stand).has(GradeCriterion.FURNISHINGS));

        GridSnapshot cow = house().with(4, 65, 3, 'C').with(5, 65, 3, 'U')
                .with(6, 65, 3, 'c');
        assertFalse(check(cow).has(GradeCriterion.FURNISHINGS),
                "a cow in the kitchen is not a furnishing");
    }

    @Test
    void aSnapshotWithNoEntityDataReportsNone() {
        // The Snapshot default: honest, and the reader must override it.
        assertEquals(List.of(), house().entities());
    }
}
