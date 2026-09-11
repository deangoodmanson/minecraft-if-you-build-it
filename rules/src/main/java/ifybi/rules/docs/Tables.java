package ifybi.rules.docs;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import ifybi.rules.inspector.WageRules;
import ifybi.rules.mines.MineRules;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders the derived economy as the Markdown tables the mechanics docs carry,
 * and splices them into those docs between marker comments.
 *
 * <pre>
 *   ./gradlew :rules:genTables     rewrite every generated block
 *   ./gradlew :rules:checkTables   fail if a block has drifted (wired into check)
 * </pre>
 *
 * <p>A doc marks a block as
 * {@code <!-- generated: rent-ranges -->} ... {@code <!-- /generated -->}. What is
 * between the markers belongs to this class; everything else belongs to whoever
 * writes the doc.
 */
public final class Tables {

    private static final Pattern BLOCK = Pattern.compile(
            "(?s)<!-- generated: ([a-z0-9-]+) -->\\n(.*?)<!-- /generated -->");

    private static final String NOTE =
            "*Derived from the anchors in [12 Economy](12-economy.md#anchors) and regenerated"
                    + " by `./gradlew :rules:genTables`; do not edit by hand.*";

    private Tables() {
    }

    public static void main(String[] args) {
        Path docs = Path.of("docs", "mechanics");
        boolean check = false;
        boolean print = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--check" -> check = true;
                case "--print" -> print = true;
                case "--docs" -> docs = Path.of(args[++i]);
                default -> { }
            }
        }

        Map<String, String> blocks = blocks(Config.defaults());

        if (print) {
            blocks.forEach((id, body) -> System.out.println(
                    "<!-- generated: " + id + " -->\n" + body + "<!-- /generated -->\n"));
            return;
        }

        List<String> drifted = new ArrayList<>();
        int written = 0;

        for (Path file : docFiles(docs)) {
            String before = read(file);
            String after = splice(before, blocks, file);
            if (before.equals(after)) {
                continue;
            }
            if (check) {
                drifted.add(docs.relativize(file).toString());
            } else {
                write(file, after);
                written++;
            }
        }

        if (check) {
            if (drifted.isEmpty()) {
                System.out.println("checkTables: every generated block is up to date");
                return;
            }
            System.err.println("checkTables: generated blocks have drifted in " + drifted);
            System.err.println("Run ./gradlew :rules:genTables and commit the result.");
            throw new IllegalStateException("generated doc tables are out of date: " + drifted);
        }
        System.out.println("genTables: rewrote " + written + " doc(s) under " + docs);
    }

    /** Every generated block, by id. */
    public static Map<String, String> blocks(Config c) {
        Map<String, String> out = new LinkedHashMap<>();
        out.put("rent-ranges", rentRanges(c));
        out.put("job-incomes", jobIncomes(c));
        out.put("mine-wages", mineWages(c));
        out.put("mine-yields", mineYields(c));
        out.put("tier-ceilings", tierCeilings(c));
        out.put("charter-fees", charterFees(c));
        return out;
    }

    /** The doc text with every generated block replaced by its current rendering. */
    public static String splice(String text, Map<String, String> blocks, Path file) {
        Matcher m = BLOCK.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String id = m.group(1);
            String body = blocks.get(id);
            if (body == null) {
                throw new IllegalStateException("no generated block '" + id + "' for " + file);
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(
                    "<!-- generated: " + id + " -->\n" + body + "<!-- /generated -->"));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    // ==================================================================
    // The tables
    // ==================================================================

    private static String rentRanges(Config c) {
        StringBuilder sb = new StringBuilder();
        sb.append("| Grade | Hamlet min–max | Village | Town | City |\n|---|---|---|---|---|\n");
        for (int g = 1; g <= 5; g++) {
            sb.append("| ").append(g);
            for (Tier t : Tier.values()) {
                sb.append(" | ").append(g > t.maxHouseGrade(c) ? "—"
                        : marks(Economy.rentRange(c, t, g)));
            }
            sb.append(" |\n");
        }
        sb.append("\nThe same ranges as players see them, in ")
                .append(currencyName(c)).append("s per week at the peg of ")
                .append(whole(c.d("currency.marksPerUnit"))).append(" marks:\n\n");
        sb.append("| Grade | Hamlet | Village | Town | City |\n|---|---|---|---|---|\n");
        double peg = c.d("currency.marksPerUnit");
        for (int g = 1; g <= 5; g++) {
            sb.append("| ").append(g);
            for (Tier t : Tier.values()) {
                sb.append(" | ").append(g > t.maxHouseGrade(c) ? "—"
                        : Economy.rentRange(c, t, g).perWeek(peg).replace("-", "–"));
            }
            sb.append(" |\n");
        }
        return sb.append('\n').append(NOTE).append("\n\n").toString();
    }

    private static String jobIncomes(Config c) {
        StringBuilder sb = new StringBuilder();
        sb.append("| Job | Unlocks at | Multiplier | G1 | G2 | G3 | G4 | G5 |\n")
                .append("|---|---|---|---|---|---|---|---|\n");
        for (JobKind job : JobKind.values()) {
            if (!job.worldPaid()) {
                continue;
            }
            sb.append("| ").append(label(job)).append(" | ")
                    .append(cap(job.unlocksAt(c).key())).append(" | ")
                    .append(trim(c.d("jobs.multiplier." + job.key())));
            for (int g = 1; g <= 5; g++) {
                sb.append(" | ").append(trim(Economy.income(c, job, g)));
            }
            sb.append(" |\n");
        }
        sb.append("| Mine worker | ").append(cap(JobKind.MINE_WORKER.unlocksAt(c).key()))
                .append(" | — | owner-paid | | | | |\n")
                .append("| Teacher | ").append(cap(JobKind.TEACHER.unlocksAt(c).key()))
                .append(" | — | owner-paid | | | | |\n")
                .append("\nMine workers and Teachers are owner-paid: their income is the Wage the\n")
                .append("owner sets inside the range in [15](15-mine-yields.md).\n");
        List<String> gated = new ArrayList<>();
        for (JobKind job : JobKind.values()) {
            if (job.worldPaid() && job.gated(c)) {
                gated.add("**" + label(job) + "**");
            }
        }
        if (!gated.isEmpty()) {
            sb.append("\n").append(String.join(", ", gated))
                    .append(gated.size() == 1 ? " is **gated**" : " are **gated**")
                    .append(": a town needs something else built before anyone can work\n")
                    .append("one, so no rent maximum is derived from it ")
                    .append("([04](04-inspector.md#rent-range)).\n");
        }
        return sb.append('\n').append(NOTE).append("\n\n").toString();
    }

    private static String mineWages(Config c) {
        StringBuilder sb = new StringBuilder();
        Tier tier = Economy.mineUnlockTier(c);
        sb.append("Marks per worker per day at **").append(cap(tier.key()))
                .append("**, where mines unlock. The floor is the same for every product: ")
                .append(whole(Economy.wageFloor(c, tier)))
                .append(" marks, what rents a Grade 1 House at\n")
                .append("`leases.affordabilityShare`. The ceiling is what the product itself can\n")
                .append("pay and still return ").append(trim(c.d("mines.returnTarget")))
                .append("x, and never narrower than `wages.minSpread`.\n")
                .append("At Town the floor is ")
                .append(whole(Economy.wageFloor(c, Tier.TOWN)))
                .append(" marks and at City ").append(whole(Economy.wageFloor(c, Tier.CITY)))
                .append(", and the ceilings scale with the dig\nrate (")
                .append(Tier.TOWN.digRate(c)).append(" and ").append(Tier.CITY.digRate(c))
                .append(" blocks of rock a day against ").append(tier.digRate(c))
                .append(").\n\n");
        sb.append("| Product | G1 | G2 | G3 | G4 | G5 |\n|---|---|---|---|---|---|\n");
        for (Product p : Product.values()) {
            sb.append("| ").append(label(p.key()));
            for (int g = 1; g <= 5; g++) {
                sb.append(" | ").append(marks(WageRules.mineRange(c, tier, p, g)));
            }
            sb.append(" |\n");
        }
        sb.append("\nA **School** has no product, so its Teachers are paid from ")
                .append(whole(Economy.wageFloor(c, tier))).append(" marks up to\n`wages.ceilingFactor` (")
                .append(trim(c.d("wages.ceilingFactor")))
                .append("x) of the best world-paid income the Tier unlocks at\nthe School's Grade:\n\n");
        sb.append("| Grade | Village | Town | City |\n|---|---|---|---|\n");
        for (int g = 1; g <= 5; g++) {
            sb.append("| ").append(g);
            for (Tier t : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
                sb.append(" | ").append(marks(WageRules.schoolRange(c, t, g)));
            }
            sb.append(" |\n");
        }
        return sb.append('\n').append(NOTE).append("\n\n").toString();
    }

    private static String mineYields(Config c) {
        StringBuilder sb = new StringBuilder();
        double reference = c.d("mines.referenceDigRate");
        sb.append("At the reference ").append(whole(reference))
                .append(" blocks of **rock** per worker per day, with the depth\n")
                .append("line at the product's richest level. Air, water and cave space cost nothing\n")
                .append("to pass, so a density is the product's share of the **rock**, measured on\n")
                .append("6,420 real 1.21.8 chunks ([densities](../sim/densities.md)). The boost is\n")
                .append("sized at the weakest mine that can be built, a Grade 1 ")
                .append(cap(Economy.mineUnlockTier(c).key())).append(" mine at ")
                .append(whole(Economy.weakestDigRate(c))).append(" blocks a day.\n\n");
        sb.append("| Product | Best depth line | Share of rock | 1 in | Items per block | ")
                .append("Recovery | Marks per item | Marks/day as found | Boost | Items/day | ")
                .append("Marks/day |\n")
                .append("|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (Product p : Product.values()) {
            double found = Economy.unboostedMarksAt(c, p, reference);
            double boost = Economy.outputBoost(c, p);
            double items = reference * p.density(c) * p.recovery(c) * p.itemsPerBlock(c) * boost;
            sb.append("| ").append(label(p.key()))
                    .append(" | ").append(p.bestDepth(c))
                    .append(" | ").append(pct(p.density(c)))
                    .append(" | ").append(MineRules.oneIn(p.density(c)))
                    .append(" | ").append(trim(p.itemsPerBlock(c)))
                    .append(" | ").append(trim(p.recovery(c)))
                    .append(" | ").append(trim(p.marks(c)))
                    .append(" | ").append(one(found))
                    .append(" | ").append(two(boost)).append("x")
                    .append(" | ").append(one(items))
                    .append(" | ").append(one(found * boost))
                    .append(" |\n");
        }
        return sb.append('\n').append(NOTE).append("\n\n").toString();
    }

    private static String tierCeilings(Config c) {
        StringBuilder sb = new StringBuilder();
        double peg = c.d("currency.marksPerUnit");
        sb.append("| Tier | Resident cap | Top House Grade | Rent max there | Ceiling, marks | ")
                .append(cap(currencyName(c))).append("s per day | Ratio to previous |\n")
                .append("|---|---|---|---|---|---|---|\n");
        double previous = 0;
        for (Tier t : Tier.values()) {
            double ceiling = Economy.tierCeilingMarks(c, t);
            int topGrade = t.maxHouseGrade(c);
            sb.append("| ").append(cap(t.key()))
                    .append(" | ").append(t.residentCap(c))
                    .append(" | ").append(topGrade)
                    .append(" | ").append(whole(Economy.rentMax(c, t, topGrade)))
                    .append(" | ").append(whole(ceiling))
                    .append(" | ").append(two(ceiling / peg))
                    .append(" | ").append(previous == 0 ? "—" : two(ceiling / previous) + "x")
                    .append(" |\n");
            previous = ceiling;
        }
        return sb.append('\n').append(NOTE).append("\n\n").toString();
    }

    private static String charterFees(Config c) {
        StringBuilder sb = new StringBuilder();
        String item = currencyName(c);
        sb.append("| To reach | Current Tier's ceiling | Fee, marks | Fee, ").append(item)
                .append("s | Days of ceiling | Materials |\n|---|---|---|---|---|---|\n");
        for (Tier t : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            Tier from = Tier.values()[t.ordinal() - 1];
            sb.append("| ").append(cap(t.key()))
                    .append(" | ").append(whole(Economy.tierCeilingMarks(c, from)))
                    .append(" | ").append(whole(Economy.charterFeeMarks(c, t)))
                    .append(" | ").append(Economy.charterFeeUnits(c, t))
                    .append(" | ").append(one(Economy.charterFeeDays(c, t)))
                    .append(" | ").append(c.str("promote." + t.key() + ".feeMaterials"))
                    .append(" |\n");
        }
        return sb.append('\n').append(NOTE).append("\n\n").toString();
    }

    // ==================================================================
    // Formatting
    // ==================================================================

    private static String marks(Range r) {
        return whole(r.min()) + "–" + whole(r.max());
    }

    private static String whole(double v) {
        return String.valueOf(Math.round(v));
    }

    private static String one(double v) {
        return trim(Math.round(v * 10) / 10.0);
    }

    private static String two(double v) {
        return String.format("%.2f", v);
    }

    private static String pct(double share) {
        return String.format("%.2f%%", share * 100);
    }

    /** A number with no trailing ".0", so 8 prints as 8 and 19.5 as 19.5. */
    private static String trim(double v) {
        if (v == Math.rint(v)) {
            return String.valueOf((long) v);
        }
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String label(JobKind job) {
        return job == JobKind.MINE_WORKER ? "Mine worker" : cap(job.key());
    }

    private static String label(String key) {
        return cap(key);
    }

    private static String currencyName(Config c) {
        String id = c.str("currency.item");
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(colon + 1);
    }

    // ==================================================================
    // Files
    // ==================================================================

    private static List<Path> docFiles(Path dir) {
        try (var stream = Files.list(dir)) {
            return stream.filter(p -> p.toString().endsWith(".md")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path p) {
        try {
            return Files.readString(p, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void write(Path p, String text) {
        try {
            Files.writeString(p, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
