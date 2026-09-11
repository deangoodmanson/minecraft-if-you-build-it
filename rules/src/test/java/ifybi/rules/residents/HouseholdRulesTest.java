package ifybi.rules.residents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.HouseholdRole;
import ifybi.rules.domain.HouseholdShape;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Household shapes and School places (docs/mechanics/06). */
class HouseholdRulesTest {

    private final Config cfg = Config.defaults();

    @Test
    void theMixMatchesTheDoc() {
        Map<HouseholdShape, Double> mix = HouseholdRules.mix(cfg);
        assertEquals(0.50, mix.get(HouseholdShape.SINGLE), 1e-9);
        assertEquals(0.20, mix.get(HouseholdShape.COUPLE), 1e-9);
        assertEquals(0.15, mix.get(HouseholdShape.FAMILY_ONE_CHILD), 1e-9);
        assertEquals(0.15, mix.get(HouseholdShape.FAMILY_TWO_CHILDREN), 1e-9);
    }

    @Test
    void shapesHaveTheRightMembersAndRoles() {
        assertEquals(List.of(HouseholdRole.WORKER), HouseholdShape.SINGLE.roles());
        assertEquals(2, HouseholdShape.COUPLE.members());
        assertEquals(0, HouseholdShape.COUPLE.children());
        assertEquals(4, HouseholdShape.FAMILY_TWO_CHILDREN.members());
        assertEquals(2, HouseholdShape.FAMILY_TWO_CHILDREN.children());
        assertEquals(2, HouseholdShape.FAMILY_TWO_CHILDREN.adults());
        for (HouseholdShape s : HouseholdShape.values()) {
            assertEquals(1, s.roles().stream()
                    .filter(r -> r == HouseholdRole.WORKER).count(),
                    "exactly one worker in " + s);
        }
    }

    @Test
    void drawFollowsTheMixOverManyRolls() {
        Dice dice = new Dice(7);
        Map<HouseholdShape, Integer> counts = new EnumMap<>(HouseholdShape.class);
        List<HouseholdShape> all = List.of(HouseholdShape.values());
        for (int i = 0; i < 20000; i++) {
            counts.merge(HouseholdRules.draw(cfg, dice, all), 1, Integer::sum);
        }
        assertEquals(0.50, counts.get(HouseholdShape.SINGLE) / 20000.0, 0.02);
        assertEquals(0.20, counts.get(HouseholdShape.COUPLE) / 20000.0, 0.02);
        assertEquals(0.15, counts.get(HouseholdShape.FAMILY_ONE_CHILD) / 20000.0, 0.02);
        assertEquals(0.15, counts.get(HouseholdShape.FAMILY_TWO_CHILDREN) / 20000.0, 0.02);
    }

    @Test
    void aTownWithNoSchoolPlaceDrawsOnlySinglesAndCouples() {
        List<HouseholdShape> allowed = HouseholdRules.shapesHousable(4, 0);
        assertEquals(List.of(HouseholdShape.SINGLE, HouseholdShape.COUPLE), allowed);
        Dice dice = new Dice(3);
        for (int i = 0; i < 500; i++) {
            HouseholdShape s = HouseholdRules.draw(cfg, dice, allowed);
            assertEquals(0, s.children(), "a Hamlet never rolls a family it cannot house");
        }
    }

    @Test
    void bedsBoundTheShapesAsWell() {
        assertEquals(List.of(HouseholdShape.SINGLE), HouseholdRules.shapesHousable(1, 10));
        assertEquals(4, HouseholdRules.shapesHousable(4, 10).size());
        assertTrue(HouseholdRules.shapesHousable(0, 10).isEmpty());
        assertNull(HouseholdRules.draw(cfg, new Dice(1), List.of()));
    }

    @Test
    void aTeacherProvidesClassSizePlaces() {
        assertEquals(5, cfg.i("school.classSize"));
    }

    @Test
    void aHouseholdLeavesAtSevenUnschooledDays() {
        assertEquals(7, HouseholdRules.unschooledLeaveDays(cfg));
    }

    @Test
    void makeBuildsAHouseholdAndItsResidents() {
        UUID hid = UUID.randomUUID();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ids.add(UUID.randomUUID());
        }
        UUID plot = UUID.randomUUID();
        HouseholdRules.Made made = HouseholdRules.make(HouseholdShape.FAMILY_TWO_CHILDREN, hid,
                ids, plot, 5, "Ashford");
        assertEquals(4, made.household().size());
        assertEquals(2, made.household().children());
        assertEquals(ids.get(0), made.household().worker());
        assertEquals(plot, made.household().lease());
        assertTrue(made.residents().get(0).isWorker());
        assertTrue(made.residents().get(3).isChild());
        assertFalse(made.residents().get(1).isChild());
    }
}
