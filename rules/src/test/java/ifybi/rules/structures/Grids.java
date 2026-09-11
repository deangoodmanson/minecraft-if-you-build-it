package ifybi.rules.structures;

import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.List;

/**
 * Grids for the Layer 1 structure tests (docs/07-testing.md). Every house here
 * is two layers: the ground at y 64, where the road is, and the plan at y 65,
 * where the walls, the door, the bed and the sign are. {@code withRoof()} adds
 * the rest.
 */
final class Grids {

    static final List<String> GROUND = List.of(
            ",,,,,,,,,",
            ",,,,,,,,,",
            ",,,,,,,,,",
            ",,,,,,,,,",
            ",,,,,,,,,",
            ",,,,,,,,,",
            ",,,,,,,,,",
            "::::::::;",
            ",,,,,,,,,");

    /** The plain passing house: a 5 by 3 room, one bed, a door and a sign on the road. */
    static final List<String> HOUSE = List.of(
            ".........",
            ".#######.",
            ".#.....#.",
            ".#..B..#.",
            ".#.....#.",
            ".###D###.",
            "....S....",
            ".........");

    /** Bare ground: no road anywhere, for the cases that must not reach one. */
    static final List<String> BARE = List.of(
            ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,",
            ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,");

    private Grids() {
    }

    static GridSnapshot town(List<String> plan) {
        return town(GROUND, plan);
    }

    static GridSnapshot town(List<String> ground, List<String> plan) {
        return GridSnapshot.layers(List.of(ground, plan)).withRoof().withLight(12);
    }

    /** The same, with the roof in a named material. */
    static GridSnapshot town(List<String> ground, List<String> plan, char roof) {
        return GridSnapshot.layers(List.of(ground, plan)).withRoof(roof).withLight(12);
    }

    /** Ground, then one plan per storey bottom to top, then a roof. */
    static GridSnapshot storeys(List<String> ground, List<List<String>> plans) {
        List<List<String>> layers = new ArrayList<>();
        layers.add(ground);
        layers.addAll(plans);
        return GridSnapshot.layers(layers).withRoof().withLight(12);
    }

    /** The first {@code [House]} sign, which is where a check starts. */
    static Sign sign(Snapshot snap) {
        return signs(snap).get(0);
    }

    static List<Sign> signs(Snapshot snap) {
        List<Sign> out = new ArrayList<>();
        for (Sign s : snap.signs()) {
            if (s.isHouse()) {
                out.add(s);
            }
        }
        return out;
    }

    /** Rows with one character replaced, so a case differs from the pass case by one block. */
    static List<String> replace(List<String> rows, int z, int x, char c) {
        List<String> out = new ArrayList<>(rows);
        StringBuilder row = new StringBuilder(out.get(z));
        row.setCharAt(x, c);
        out.set(z, row.toString());
        return out;
    }
}
