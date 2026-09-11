package ifybi.rules.sim;

import java.util.ArrayList;
import java.util.List;

/** A tiny Markdown table builder, so the report stays readable in the source. */
public final class Md {

    private final List<String> headers;
    private final List<List<String>> rows = new ArrayList<>();

    public Md(String... headers) {
        this.headers = List.of(headers);
    }

    public Md row(Object... cells) {
        List<String> r = new ArrayList<>(cells.length);
        for (Object cell : cells) {
            r.add(String.valueOf(cell));
        }
        rows.add(r);
        return this;
    }

    public static String n(double v) {
        return String.format("%.2f", v);
    }

    public static String n1(double v) {
        return String.format("%.1f", v);
    }

    public static String pct(double share) {
        return String.format("%.0f%%", share * 100);
    }

    /** A share to two decimals, for densities like 0.3%. */
    public static String pct2(double share) {
        return String.format("%.2f%%", share * 100);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("| ").append(String.join(" | ", headers)).append(" |\n");
        sb.append("|").append("---|".repeat(headers.size())).append("\n");
        for (List<String> r : rows) {
            sb.append("| ").append(String.join(" | ", r)).append(" |\n");
        }
        return sb.toString();
    }
}
