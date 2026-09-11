package ifybi.rules.domain;

/** A closed interval in marks per day: a rent range or a wage range. */
public record Range(double min, double max) {

    public Range {
        if (max < min) {
            throw new IllegalArgumentException("range max " + max + " below min " + min);
        }
    }

    public boolean contains(double v) {
        return v >= min - 1e-9 && v <= max + 1e-9;
    }

    public double clamp(double v) {
        return Math.min(max, Math.max(min, v));
    }

    public double mid() {
        return (min + max) / 2;
    }

    /** This range with its maximum scaled, as the Agent scales it by Appeal (14). */
    public Range scaleMax(double factor) {
        return new Range(min, Math.max(min, max * factor));
    }

    /** In currency items per week, at the peg (12). */
    public String perWeek(double marksPerUnit) {
        return String.format("%.2f-%.2f", min * 7 / marksPerUnit, max * 7 / marksPerUnit);
    }
}
