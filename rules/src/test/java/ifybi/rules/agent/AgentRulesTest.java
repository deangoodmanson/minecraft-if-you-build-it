package ifybi.rules.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Appraisal;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Range;
import ifybi.rules.rating.AppraisalResult;
import ifybi.rules.rating.HouseRubric;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The Agent's week and the Appeal multiplier (docs/mechanics/14-agent.md). */
class AgentRulesTest {

    private final Config cfg = Config.defaults();

    @Test
    void theAgentIsBookedAWeekOut() {
        assertEquals(7, AgentRules.arrivalDays(cfg));
        Appraisal a = AgentRules.bookOnCertification(cfg, 1);
        assertEquals(8, a.bookedFor());
        assertNull(a.appraisedOn());
        assertEquals(50, a.appealOrNeutral(50), "neutral until the first visit");
    }

    @Test
    void aHouseTakesNoHouseholdBeforeTheAgentHasBeen() {
        Plot house = Plot.house(UUID.randomUUID(),
                Certification.house(3, 4, new Range(4, 8), 1),
                AgentRules.bookOnCertification(cfg, 1));
        assertFalse(AgentRules.canTakeHousehold(house), "awaiting the Agent");

        Plot visited = house.withAppraisal(
                AgentRules.appraise(cfg, house.appraisal(), 70, 8, "advice"));
        assertTrue(AgentRules.canTakeHousehold(visited));
    }

    @Test
    void visitDueOnlyOnOrAfterTheBookedDawn() {
        Appraisal a = AgentRules.bookOnCertification(cfg, 1);
        for (int day = 1; day < 8; day++) {
            assertFalse(AgentRules.visitDue(a, day), "day " + day);
        }
        assertTrue(AgentRules.visitDue(a, 8));
    }

    @Test
    void theFirstAppraisalIsTakenWholeAndLaterOnesHalfAndHalf() {
        Appraisal booked = AgentRules.bookOnCertification(cfg, 1);
        Appraisal first = AgentRules.appraise(cfg, booked, 80, 8, "");
        assertEquals(80, first.appeal(), "first visit taken whole");
        assertEquals(8, first.appraisedOn());
        assertNull(first.bookedFor(), "no visit pending after one lands");

        Appraisal second = AgentRules.appraise(cfg, first, 20, 40, "");
        assertEquals(50, second.appeal(), "averaged half-and-half: (80 + 20) / 2");
    }

    @Test
    void theMultiplierIsBoundedAtThreeQuartersAndFiveQuarters() {
        assertEquals(0.75, AgentRules.multiplier(cfg, 0), 1e-9);
        assertEquals(1.00, AgentRules.multiplier(cfg, 50), 1e-9);
        assertEquals(1.25, AgentRules.multiplier(cfg, 100), 1e-9);
        assertEquals(0.75, AgentRules.multiplier(cfg, -40), 1e-9, "clamped");
        assertEquals(1.25, AgentRules.multiplier(cfg, 400), 1e-9, "clamped");
    }

    @Test
    void reappraisalIsNeverSoonerThanThirtyDays() {
        assertEquals(30, AgentRules.reappraisalDays(cfg));
        Config tooEager = cfg.with("agent.reappraisalDays", 3);
        assertEquals(30, AgentRules.reappraisalDays(tooEager),
                "the domain model's floor holds against a bad config");
    }

    @Test
    void aLaterVisitIsBookedOnlyOnceTheIntervalHasPassed() {
        Appraisal current = AgentRules.appraise(cfg, AgentRules.bookOnCertification(cfg, 1),
                60, 8, "");
        assertNull(AgentRules.bookIfDue(cfg, current, 20, true, true).bookedFor(),
                "12 days is inside the interval");
        assertNotNull(AgentRules.bookIfDue(cfg, current, 38, false, true).bookedFor(),
                "requested after 30 days");
        assertNotNull(AgentRules.bookIfDue(cfg, current, 38, true, false).bookedFor(),
                "relisted with changed blocks after 30 days");
        assertNull(AgentRules.bookIfDue(cfg, current, 38, false, false).bookedFor(),
                "a relisted House whose Appeal is current lists immediately");
    }

    @Test
    void aGradeChangeDoesNotBookTheAgent() {
        Appraisal current = AgentRules.appraise(cfg, AgentRules.bookOnCertification(cfg, 1),
                60, 8, "");
        assertEquals(current, AgentRules.onGradeChange(current));
    }

    @Test
    void appraiseFromAResultDelegatesToTheExistingRules() {
        Appraisal booked = AgentRules.bookOnCertification(cfg, 1);
        AppraisalResult result = new AppraisalResult(123L,
                new HouseRubric(14, 12, 15, 10, 13), "The bay window sells it.");

        Appraisal fromResult = AgentRules.appraise(cfg, booked, result, 8);
        Appraisal fromInts = AgentRules.appraise(cfg, booked, result.rubric().total(), 8,
                result.advice());
        assertEquals(fromInts, fromResult, "delegates exactly");
        assertEquals(result.rubric().total(), fromResult.appeal(), "first visit taken whole");

        AppraisalResult second = new AppraisalResult(456L,
                new HouseRubric(4, 4, 4, 4, 4), "The cobblestone side wall drags it down.");
        Appraisal later = AgentRules.appraise(cfg, fromResult, second, 40);
        Appraisal laterInts = AgentRules.appraise(cfg, fromResult, second.rubric().total(), 40,
                second.advice());
        assertEquals(laterInts, later, "delegates exactly");
        assertEquals((int) Math.round(fromResult.appeal() * 0.5 + second.rubric().total() * 0.5),
                later.appeal(), "later Appraisals average half-and-half");
    }
}
