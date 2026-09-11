package ifybi.rules.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Safety, Provisions, and Shelter (docs/mechanics/07-basic-needs.md). Safety and
 * Shelter are 0 to 100; Provisions is days of reserve.
 *
 * @param granaryHungerPoints hunger points in stock; Provisions is this over daily use
 * @param safetyHistory       one sample per dawn, newest last, for the Reviewer's mean
 */
public record Needs(
        double safety,
        double granaryHungerPoints,
        double shelter,
        List<Double> safetyHistory) {

    public Needs {
        safetyHistory = List.copyOf(safetyHistory);
    }

    public static Needs of(double safety, double granaryHungerPoints, double shelter) {
        return new Needs(safety, granaryHungerPoints, shelter, List.of(safety));
    }

    public Needs withSafety(double s, int historyDays) {
        List<Double> h = new ArrayList<>(safetyHistory);
        h.add(s);
        while (h.size() > historyDays) {
            h.remove(0);
        }
        return new Needs(s, granaryHungerPoints, shelter, h);
    }

    public Needs withGranary(double points) {
        return new Needs(safety, Math.max(0, points), shelter, safetyHistory);
    }

    public Needs withShelter(double s) {
        return new Needs(safety, granaryHungerPoints, s, safetyHistory);
    }

    /** The mean Safety over the samples held; the Score's Safety dimension. */
    public double meanSafety() {
        if (safetyHistory.isEmpty()) {
            return safety;
        }
        double sum = 0;
        for (double v : safetyHistory) {
            sum += v;
        }
        return sum / safetyHistory.size();
    }
}
