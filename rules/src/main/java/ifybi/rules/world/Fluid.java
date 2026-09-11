package ifybi.rules.world;

/**
 * The fluid a block carries. Water and lava are Border barriers
 * (docs/mechanics/02-towns-and-plots.md, "Barrier columns").
 */
public enum Fluid {
    NONE,
    WATER,
    LAVA;

    public boolean present() {
        return this != NONE;
    }
}
