package ifybi.rules.domain;

import java.util.List;

/**
 * A Workplace for one Product where the owner pays a Wage
 * (docs/mechanics/13-mines.md).
 *
 * <p>The field is abstract here: a number of columns, a band of levels around the
 * depth line, the <em>rock</em> that band holds, and a product share of that rock
 * the scenario supplies. No chunks, no real blocks.
 *
 * <p><b>Only rock counts.</b> A worker passes air, water, lava and cave space for
 * nothing, so the dig rate is blocks of rock swept and the field's life is the
 * rock in it, not the columns. A band that runs through sky or sea is a short
 * mine, not a poor one (docs/mechanics/15-mine-yields.md, "Terrain").
 *
 * @param wage          marks per worker per day, inside the Certification's wage range
 * @param depthLine     y of the shaft's lowest road block
 * @param surveyDensity the Inspector's sampled product share of the field's rock
 * @param fieldColumns  columns of the Claim this mine's field covers
 * @param rockBlocks    blocks of solid rock the field holds, from the last survey
 * @param sweptBlocks   blocks of rock already swept, out of {@code rockBlocks}
 * @param halted        why the mine has stopped, or null
 * @param bandDepth     the depth line the {@code swept} set belongs to; a fresh
 *                      certification at a different depth line opens a new band
 *                      and clears it ({@code ifybi.rules.mines.FieldRules})
 * @param swept         columns of this mine's own field already swept at
 *                      {@code bandDepth}, keyed by {@link ifybi.rules.world.Column#key()}
 * @param carry         the fractional item a real sweep rounded away, carried to
 *                      the next dawn so nothing is lost to rounding over time
 */
public record OreMine(
        double wage,
        int depthLine,
        double surveyDensity,
        long fieldColumns,
        long rockBlocks,
        long sweptBlocks,
        HaltReason halted,
        int bandDepth,
        List<Long> swept,
        double carry) {

    public OreMine {
        swept = List.copyOf(swept);
    }

    /** The statistical-sweep form ({@code MineRules}): a fresh mine on its first band. */
    public static OreMine of(double wage, int depthLine, double density, long fieldColumns,
                             long rockBlocks) {
        return new OreMine(wage, depthLine, density, fieldColumns, rockBlocks, 0, null, depthLine,
                List.of(), 0);
    }

    /** The band's whole volume, rock and air alike: columns times the band's levels. */
    public long fieldBlocks(int bandLevels) {
        return fieldColumns * bandLevels;
    }

    /** Blocks of rock still to sweep. This, not the volume, is the mine's life. */
    public long remaining() {
        return Math.max(0, rockBlocks - sweptBlocks);
    }

    /** The share of the field's rock still to sweep, for the Mine screen. */
    public double remainingShare() {
        return rockBlocks <= 0 ? 0 : (double) remaining() / rockBlocks;
    }

    /** The share of the band that is rock at all: what makes a mine short or long. */
    public double rockShare(int bandLevels) {
        long volume = fieldBlocks(bandLevels);
        return volume <= 0 ? 0 : (double) rockBlocks / volume;
    }

    /** True when a column, keyed by {@link ifybi.rules.world.Column#key()}, is already swept at {@code bandDepth}. */
    public boolean isSwept(long columnKey) {
        return swept.contains(columnKey);
    }

    public OreMine withWage(double newWage) {
        return new OreMine(newWage, depthLine, surveyDensity, fieldColumns, rockBlocks,
                sweptBlocks, halted, bandDepth, swept, carry);
    }

    public OreMine withSwept(long newSwept) {
        return new OreMine(wage, depthLine, surveyDensity, fieldColumns, rockBlocks, newSwept,
                halted, bandDepth, swept, carry);
    }

    public OreMine withHalted(HaltReason reason) {
        return new OreMine(wage, depthLine, surveyDensity, fieldColumns, rockBlocks, sweptBlocks,
                reason, bandDepth, swept, carry);
    }

    /**
     * The real-block sweep's own advance ({@code ifybi.rules.mines.FieldRules}):
     * blocks of rock swept, the columns finished this dawn added to the swept
     * set, and the item fraction rounding carried away, kept for next time.
     */
    public OreMine withFieldSweep(long newSweptBlocks, List<Long> newlySweptColumns,
                                  double newCarry) {
        List<Long> merged = new java.util.ArrayList<>(swept);
        for (Long key : newlySweptColumns) {
            if (!merged.contains(key)) {
                merged.add(key);
            }
        }
        return new OreMine(wage, depthLine, surveyDensity, fieldColumns, rockBlocks,
                newSweptBlocks, halted, bandDepth, merged, newCarry);
    }

    /** Extending the shaft lowers the depth line and opens a fresh band of rock. */
    public OreMine deepened(int newDepthLine, double newDensity, long newFieldColumns,
                            long newRockBlocks) {
        return new OreMine(wage, newDepthLine, newDensity, newFieldColumns, newRockBlocks, 0,
                null, newDepthLine, List.of(), carry);
    }

    /** Closed set from docs/02-domain-model.md; the first two apply in phase 1. */
    public enum HaltReason {
        EXHAUSTED,
        OUTPUT_FULL,
        NO_TORCHES,
        NO_PLANKS,
        FLOODED,
        BEDROCK,
        PLAYER_BLOCK,
        CLAIM_EDGE,
        NEAR_HOUSE
    }
}
