package ifybi.rules.inspector;

import ifybi.rules.Config;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.JobKind;
import ifybi.rules.economy.Economy;
import ifybi.rules.mines.SurveyRules.Survey;
import ifybi.rules.structures.HouseCheck;
import ifybi.rules.structures.MineCheck;
import ifybi.rules.structures.ShaftRules;
import ifybi.rules.structures.WorkplaceCheck;
import java.util.ArrayList;
import java.util.List;

/**
 * The geometry's results turned into the domain the rest of the rules already
 * speak: a {@link Certification} from a {@link HouseCheck}, a {@link Claim} from
 * a {@link BorderCheck}, and the Inspector's report
 * (docs/mechanics/04-inspector.md, "Requested inspections").
 */
public final class InspectionRules {

    private InspectionRules() {
    }

    /**
     * The stamp, or null when the House failed. The Grade is capped at the highest
     * the Tier certifies; the report says so (04, "Rent range").
     */
    public static Certification certify(Config cfg, Tier tier, HouseCheck check, int day) {
        if (!check.pass()) {
            return null;
        }
        int grade = RentRules.certifiableGrade(cfg, tier, check.grade());
        return Certification.house(grade, check.capacity(), RentRules.baseRange(cfg, tier, grade),
                day);
    }

    /**
     * The Workplace stamp, or null when it failed: the Grade is the lower of the
     * building's and the work area's, and both are kept
     * (docs/mechanics/03-structures.md, "Grade and capacity";
     * docs/02-domain-model.md, Certification). No Tier caps a Workplace Grade —
     * only Houses have that ceiling (04, "Rent range") — but a Job unlocks at a
     * Tier, which is the Town's test and not the Inspector's.
     */
    public static Certification certifyWorkplace(WorkplaceCheck check, int day) {
        if (!check.pass()) {
            return null;
        }
        return Certification.workplace(check.buildingGrade(), check.areaGrade(),
                check.capacity(), day);
    }

    /**
     * The report the Inspector posts for a Workplace: the verdict, then the Grade
     * with the two it is the lower of, the staff it employs, and one line per
     * fault, in the words of docs/mechanics/03-structures.md.
     */
    public static String workplaceReport(JobKind job, WorkplaceCheck check) {
        String name = jobName(job);
        List<String> lines = new ArrayList<>();
        if (!check.pass()) {
            lines.add(name + ": fail");
            lines.addAll(check.faults());
            return String.join("\n", lines);
        }
        lines.add(name + ": pass");
        lines.add("Grade " + check.grade() + ", employs " + check.capacity());
        lines.add("Building Grade " + check.buildingGrade() + ", work area Grade "
                + check.areaGrade() + " on " + check.count() + " counted");
        lines.addAll(check.notes());
        return String.join("\n", lines);
    }

    /**
     * The Ore Mine stamp, or null when the shaft checklist failed: the Grade is
     * the lower of the building's and the tunnel's, capacity follows from it,
     * and the wage range is the product's own
     * (docs/mechanics/13-mines.md, "Inspection and Grade"; 15, "Wage range").
     */
    public static Certification certifyMine(Config cfg, MineCheck check, Product product,
                                            Tier tier, int day) {
        if (!check.pass()) {
            return null;
        }
        int grade = check.grade();
        int capacity = ShaftRules.capacity(cfg, grade);
        Range wageRange = Economy.mineWageRange(cfg, tier, product, grade);
        return new Certification(grade, capacity, check.buildingGrade(), check.tunnelGrade(),
                null, wageRange, List.of(), day);
    }

    /**
     * The report the Inspector posts for an Ore Mine: the verdict, then the
     * Grade and staff, then the survey's own sentence naming the product's
     * share of the rock here and how much rock the field holds
     * (docs/mechanics/13-mines.md, "The survey").
     */
    public static String mineReport(Config cfg, Product product, MineCheck check, Survey survey) {
        String name = jobName(JobKind.MINE_WORKER);
        List<String> lines = new ArrayList<>();
        if (!check.pass()) {
            lines.add(name + ": fail");
            lines.addAll(check.faults());
            return String.join("\n", lines);
        }
        lines.add(name + ": pass");
        lines.add("Grade " + check.grade() + ", employs " + ShaftRules.capacity(cfg, check.grade()));
        lines.add(capitalize(product.key()) + ": " + survey.oneInText() + "; the field holds about "
                + String.format("%,d", survey.rockBlocks()) + " blocks of rock");
        return String.join("\n", lines);
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** The Claim the Border fill measured. */
    public static Claim claim(BorderCheck border, int day) {
        return Claim.of(border.area(), border.sealed(), border.box(), border.columns(),
                border.leak(), day);
    }

    /**
     * The report the Inspector posts: the verdict, then the Grade, capacity and
     * rent range on a pass, then one line per fault, in the words of
     * docs/mechanics/03-structures.md.
     */
    public static String report(Config cfg, Tier tier, HouseCheck check, int day) {
        List<String> lines = new ArrayList<>();
        if (!check.pass()) {
            lines.add("House: fail");
            lines.addAll(check.faults());
            return String.join("\n", lines);
        }
        int grade = RentRules.certifiableGrade(cfg, tier, check.grade());
        Range rent = RentRules.baseRange(cfg, tier, grade);
        lines.add("House: pass");
        lines.add("Grade " + grade + ", sleeps " + check.capacity());
        lines.add("Rent " + marks(rent.min()) + " to " + marks(rent.max()) + " marks a day");
        if (check.grade() > grade) {
            lines.add(name(tier) + " certifies no higher than Grade " + grade);
        }
        lines.addAll(check.notes());
        return String.join("\n", lines);
    }

    /** The survey's line, in the same words the Inspector uses (02, "Founding"). */
    public static String survey(BorderCheck border) {
        String refusal = border.surveyText();
        return refusal.isEmpty() ? "Sealed: " + border.area() + " columns" : refusal;
    }

    private static String marks(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.1f", v);
    }

    /** "farmer" reads as "Farmer" and "mineWorker" as "Mine worker". */
    static String jobName(JobKind job) {
        StringBuilder out = new StringBuilder();
        for (char c : job.key().toCharArray()) {
            if (Character.isUpperCase(c)) {
                out.append(' ').append(Character.toLowerCase(c));
            } else {
                out.append(c);
            }
        }
        out.setCharAt(0, Character.toUpperCase(out.charAt(0)));
        return out.toString();
    }

    private static String name(Tier tier) {
        String key = tier.key();
        return Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }
}
