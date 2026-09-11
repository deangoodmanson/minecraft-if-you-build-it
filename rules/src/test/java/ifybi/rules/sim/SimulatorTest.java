package ifybi.rules.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import org.junit.jupiter.api.Test;

/** The simulator itself: it runs, it reproduces, and it reports every scenario. */
class SimulatorTest {

    private final Config cfg = Config.defaults();

    @Test
    void everyScenarioProducesASection() {
        String report = Simulator.report(cfg, 42L, 40, 3);
        for (Scenario s : Simulator.scenarios(40, 3)) {
            assertTrue(report.contains("## " + s.title()),
                    "the report is missing " + s.title());
        }
        assertTrue(report.startsWith("# Economy simulator report"));
    }

    @Test
    void theSameSeedProducesTheSameReport() {
        String a = new CompetitionScenario(3, 60).run(cfg, 7L);
        String b = new CompetitionScenario(3, 60).run(cfg, 7L);
        assertEquals(a, b, "a seeded run must reproduce exactly (ADR-0005)");
    }

    @Test
    void aDifferentSeedProducesADifferentRun() {
        String a = new CompetitionScenario(4, 120).run(cfg, 7L);
        String b = new CompetitionScenario(4, 120).run(cfg, 8L);
        assertTrue(!a.equals(b), "the run should depend on the seed");
    }

    @Test
    void theMineTablesAreSeedIndependent() {
        assertEquals(new MineYieldScenario().run(cfg, 1L),
                new MineYieldScenario().run(cfg, 2L),
                "the field is arithmetic, not a die roll");
    }
}
