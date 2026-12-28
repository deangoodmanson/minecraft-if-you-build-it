package ifybi.rules.inspector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.junit.jupiter.api.Assertions.assertFalse;

import ifybi.rules.Config;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.claim.BorderRules;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import ifybi.rules.mines.SurveyRules.Survey;
import ifybi.rules.structures.HouseCheck;
import ifybi.rules.structures.HouseRules;
import ifybi.rules.structures.MineCheck;
import ifybi.rules.structures.ShaftRules;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The geometry wired into the domain (docs/mechanics/04-inspector.md). */
class InspectionRulesTest {

    private final Config cfg = Config.defaults();

    private static final List<String> GROUND = List.of(
            ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,",
            ",,,,,,,,,", ",,,,,,,,,", "::::::::;", ",,,,,,,,,");

    private static final List<String> HOUSE = List.of(
            ".........",
            ".#######.",
            ".#.....#.",
            ".#..B..#.",
            ".#.....#.",
            ".###D###.",
            "....S....",
            ".........");

    private static Sign sign(Snapshot snap) {
        for (Sign s : snap.signs()) {
            if (s.isHouse()) {
                return s;
            }
        }
        throw new IllegalStateException("no [House] sign");
    }

    private HouseCheck house(GridSnapshot g) {
        return HouseRules.check(cfg, g, sign(g));
    }

    private GridSnapshot town() {
        return GridSnapshot.layers(List.of(GROUND, HOUSE)).withRoof().withLight(12);
    }

    @Test
    void aPassingHouseBecomesACertification() {
        HouseCheck check = house(town());
        Certification c = InspectionRules.certify(cfg, Tier.HAMLET, check, 12);
        assertEquals(1, c.grade());
        assertEquals(1, c.capacity());
        assertEquals(List.of(), c.faults());
        assertEquals(12, c.checkedOn());
        assertEquals(RentRules.baseRange(cfg, Tier.HAMLET, 1), c.rentRange());
    }

    @Test
    void aFailingHouseIsNotCertified() {
        HouseCheck check = house(town().withoutDoor());
        assertNull(InspectionRules.certify(cfg, Tier.HAMLET, check, 12));
    }

    @Test
    void theReportNamesTheGradeCapacityAndRent() {
        String report = InspectionRules.report(cfg, Tier.HAMLET, house(town()), 12);
        assertEquals(List.of(
                "House: pass",
                "Grade 1, sleeps 1",
                "Rent 2 to 4 marks a day"), List.of(report.split("\n")));
    }

    @Test
    void theReportIsOneLinePerFault() {
        GridSnapshot broken = town().with(1, 65, 3, '.');
        String report = InspectionRules.report(cfg, Tier.HAMLET, house(broken), 12);
        List<String> lines = List.of(report.split("\n"));
        assertEquals("House: fail", lines.get(0));
        assertTrue(lines.contains("Not enclosed: opening at 0, 65, 3"), report);
        assertEquals(house(broken).faults().size() + 1, lines.size());
    }

    @Test
    void aTierCapsTheGradeAndTheReportSaysSo() {
        // A Hamlet certifies no higher than Grade 3.
        Certification c = InspectionRules.certify(cfg, Tier.HAMLET, gradeFive(), 3);
        assertEquals(3, c.grade());
        String report = InspectionRules.report(cfg, Tier.HAMLET, gradeFive(), 3);
        assertTrue(report.contains("Hamlet certifies no higher than Grade 3"), report);
    }

    /** A stand-in HouseCheck at Grade 5; the geometry is tested next door. */
    private static HouseCheck gradeFive() {
        return new HouseCheck(true, List.of(), List.of(), 5, 4, 40,
                java.util.Set.of(), true, java.util.Set.of(), List.of(), List.of(), List.of(),
                null);
    }

    // ---- Workplaces (03, "Grade and capacity") -----------------------------

    @Test
    void aPassingWorkplaceBecomesACertificationWithBothGrades() {
        ifybi.rules.world.GridSnapshot g = ifybi.rules.structures.WorkplaceGrids.farm();
        ifybi.rules.structures.WorkplaceCheck check = ifybi.rules.structures.WorkplaceRules
                .check(cfg, g, ifybi.rules.structures.WorkplaceGrids.sign(g),
                        ifybi.rules.domain.JobKind.FARMER);
        assertTrue(check.pass(), check.faults().toString());
        Certification c = InspectionRules.certifyWorkplace(check, 9);
        assertEquals(1, c.grade());
        assertEquals(1, c.buildingGrade());
        assertEquals(1, c.areaGrade());
        assertEquals(1, c.capacity());
        assertTrue(c.graded());
        assertEquals(9, c.checkedOn());
        assertNull(c.rentRange(), "a Workplace has no rent range");
    }

    @Test
    void theWorkplaceGradeIsTheLowerOfTheTwoOnTheStamp() {
        Certification c = Certification.workplace(2, 5, 1, 3);
        assertEquals(2, c.grade());
        assertEquals(2, c.buildingGrade());
        assertEquals(5, c.areaGrade());
    }

    @Test
    void aFailingWorkplaceIsNotCertified() {
        ifybi.rules.world.GridSnapshot g = ifybi.rules.structures.WorkplaceGrids.farm()
                .withoutDoor();
        ifybi.rules.structures.WorkplaceCheck check = ifybi.rules.structures.WorkplaceRules
                .check(cfg, g, ifybi.rules.structures.WorkplaceGrids.sign(g),
                        ifybi.rules.domain.JobKind.FARMER);
        assertNull(InspectionRules.certifyWorkplace(check, 9));
    }

    @Test
    void theWorkplaceReportNamesTheJobTheGradeAndBothHalves() {
        ifybi.rules.world.GridSnapshot g = ifybi.rules.structures.WorkplaceGrids.farm();
        ifybi.rules.structures.WorkplaceCheck check = ifybi.rules.structures.WorkplaceRules
                .check(cfg, g, ifybi.rules.structures.WorkplaceGrids.sign(g),
                        ifybi.rules.domain.JobKind.FARMER);
        String report = InspectionRules.workplaceReport(ifybi.rules.domain.JobKind.FARMER, check);
        assertEquals(List.of(
                "Farmer: pass",
                "Grade 1, employs 1",
                "Building Grade 1, work area Grade 1 on 32 counted"),
                List.of(report.split("\n")));
    }

    @Test
    void aFailedWorkplaceReportIsOneLinePerFault() {
        ifybi.rules.world.GridSnapshot g = ifybi.rules.structures.WorkplaceGrids.farm()
                .with(2, 65, 7, '.');
        ifybi.rules.structures.WorkplaceCheck check = ifybi.rules.structures.WorkplaceRules
                .check(cfg, g, ifybi.rules.structures.WorkplaceGrids.sign(g),
                        ifybi.rules.domain.JobKind.FARMER);
        String report = InspectionRules.workplaceReport(ifybi.rules.domain.JobKind.FARMER, check);
        List<String> lines = List.of(report.split("\n"));
        assertEquals("Farmer: fail", lines.get(0));
        assertTrue(lines.contains("No composter"), report);
        assertEquals(check.faults().size() + 1, lines.size());
    }

    @Test
    void aMineWorkerHasNoWorkplaceChecklistHere() {
        // Ore Mines have their own checklist, in 13, and M3 writes it.
        assertThrows(IllegalArgumentException.class, () -> ifybi.rules.structures.WorkplaceSpec
                .required(ifybi.rules.domain.JobKind.MINE_WORKER));
    }

    @Test
    void aSealedBorderBecomesAClaim() {
        // Not about a gate, just a sealed 35-column square: a plain wall
        // where a closed gate no longer seals on its own (02, "Flags").
        GridSnapshot g = GridSnapshot.grid(
                ".........",
                ".FFFFFFF.",
                ".F.....F.",
                ".F.....F.",
                ".F.....F.",
                ".FFFFFFF.",
                ".........");
        BorderCheck b = BorderRules.check(cfg, g, new Column(4, 3), Tier.HAMLET);
        Claim claim = InspectionRules.claim(b, 5);
        assertTrue(claim.sealed());
        assertEquals(35, claim.area());
        assertTrue(claim.measured());
        assertTrue(claim.contains(4, 3));
        assertEquals("Sealed: 35 columns", InspectionRules.survey(b));
    }

    @Test
    void anOpenBorderSurveysInTheInspectorsWords() {
        GridSnapshot g = GridSnapshot.grid(
                ".........",
                ".FFFFFFF.",
                ".F.....F.",
                ".F.....F.",
                ".F.....F.",
                ".FFF.FFF.",
                ".........");
        BorderCheck b = BorderRules.check(cfg, g, new Column(4, 3), Tier.HAMLET);
        assertEquals("Open at 4, 5", InspectionRules.survey(b));
        Claim claim = InspectionRules.claim(b, 5);
        assertTrue(claim.breached());
        assertEquals(5, claim.breachSince());
    }

    // ---- Ore Mines (13, "Inspection and Grade"; "The survey") -------------

    /** A stand-in MineCheck at a stated Grade; the geometry is tested in ShaftRulesTest. */
    private MineCheck mineCheck(int grade) {
        return new MineCheck(true, List.of(), grade, grade, grade, ShaftRules.capacity(cfg, grade),
                new Pos(0, 65, 0), Set.of(new Pos(0, 65, 0)), new Pos(1, 65, 0), new Pos(2, 65, 0),
                16, 200);
    }

    @Test
    void aMineIsCertifiedWithItsSurveyLine() {
        MineCheck check = mineCheck(3);
        Certification c = InspectionRules.certifyMine(cfg, check, Product.IRON, Tier.VILLAGE, 9);
        assertEquals(3, c.grade());
        assertEquals(ShaftRules.capacity(cfg, 3), c.capacity());
        assertEquals(Economy.mineWageRange(cfg, Tier.VILLAGE, Product.IRON, 3), c.wageRange());
        assertEquals(9, c.checkedOn());

        Survey survey = new Survey(1.0 / 164, 41000, 2000, "about 1 in 164 blocks of rock here");
        String report = InspectionRules.mineReport(cfg, Product.IRON, check, survey);
        assertEquals(List.of(
                "Mine worker: pass",
                "Grade 3, employs " + ShaftRules.capacity(cfg, 3),
                "Iron: about 1 in 164 blocks of rock here; the field holds about 41,000 blocks of"
                        + " rock"),
                List.of(report.split("\n")));
    }

    @Test
    void aFailedMineReportIsOneLinePerFault() {
        MineCheck check = MineCheck.failed(List.of("Shaft not walkable at 4, 65, 6"));
        String report = InspectionRules.mineReport(cfg, Product.IRON, check, Survey.empty());
        assertEquals(List.of("Mine worker: fail", "Shaft not walkable at 4, 65, 6"),
                List.of(report.split("\n")));
    }

    @Test
    void railsOnHalfTheCorridorAddAGrade() {
        // The rail bonus is +1 to the tunnel Grade, capped at 5, before the mine's
        // Grade is taken as the lower of building and tunnel — exactly what
        // certifyMine reads off a MineCheck (the geometry itself, and the +1 rule,
        // are ShaftRulesTest's own). A roomy Grade 5 building so the tunnel, not
        // the building, is what the certified Grade tracks.
        MineCheck withoutRails = new MineCheck(true, List.of(), 5, 3, 3,
                ShaftRules.capacity(cfg, 3), new Pos(0, 65, 0), Set.of(new Pos(0, 65, 0)),
                new Pos(1, 65, 0), new Pos(2, 65, 0), 16, 200);
        MineCheck withRails = new MineCheck(true, List.of(), 5, 4, 4,
                ShaftRules.capacity(cfg, 4), new Pos(0, 65, 0), Set.of(new Pos(0, 65, 0)),
                new Pos(1, 65, 0), new Pos(2, 65, 0), 16, 200);
        Certification without = InspectionRules.certifyMine(cfg, withoutRails, Product.IRON,
                Tier.VILLAGE, 9);
        Certification with = InspectionRules.certifyMine(cfg, withRails, Product.IRON,
                Tier.VILLAGE, 9);
        assertEquals(3, without.grade());
        assertEquals(4, with.grade(), "rails on half the corridor earn the mine a full Grade");
    }

    @Test
    void theCurrencyOreIsRefused() {
        assertTrue(Product.IRON.allowed(cfg), "diamond is the default currency item");
        Config ironCurrency = cfg.with("currency.item", "minecraft:iron");
        assertFalse(Product.IRON.allowed(ironCurrency));
        assertTrue(Product.IRON.refusal(ironCurrency).toLowerCase().contains("never"),
                Product.IRON.refusal(ironCurrency));
        assertEquals(null, Product.GOLD.refusal(cfg), "an allowed product has no refusal text");
    }
}
