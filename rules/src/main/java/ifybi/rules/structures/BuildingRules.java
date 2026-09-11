package ifybi.rules.structures;

import ifybi.rules.Config;
import ifybi.rules.domain.Tier;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which Plots share a building (docs/mechanics/03-structures.md, "Buildings").
 * Two Plots are in the same building if the outer sides of their entry doors
 * connect by a covered walkable path, one that never crosses a sky-visible
 * column. Every unit off one hallway is one building; two row houses with street
 * doors are two buildings, because the only way between them is the street.
 *
 * <p>Buildings are derived, never marked, and they are what the per-Tier cap in
 * docs/mechanics/09-charter-tiers.md counts.
 */
public final class BuildingRules {

    private BuildingRules() {
    }

    /**
     * A building number per Plot, in the order the Plots were given. Equal numbers
     * mean one building; numbers are small and dense, starting at 0.
     *
     * @param plotDoors the entry doors of each Plot
     */
    public static Buildings group(Config cfg, Snapshot snap, List<List<Pos>> plotDoors) {
        int n = plotDoors.size();
        int limit = cfg.i("structures.house.fillLimit");
        List<Set<Pos>> reach = new ArrayList<>(n);
        for (List<Pos> doors : plotDoors) {
            Set<Pos> seen = new HashSet<>();
            for (Pos door : doors) {
                seen.addAll(covered(snap, door, limit));
            }
            reach.add(seen);
        }

        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                if (touches(reach.get(i), plotDoors.get(j))
                        || touches(reach.get(j), plotDoors.get(i))) {
                    union(parent, i, j);
                }
            }
        }

        int[] building = new int[n];
        java.util.Map<Integer, Integer> dense = new java.util.LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            building[i] = dense.computeIfAbsent(find(parent, i), k -> dense.size());
        }
        return new Buildings(building, dense.size());
    }

    /** Every standing position a walker reaches from this door without leaving cover. */
    static Set<Pos> covered(Snapshot snap, Pos door, int limit) {
        Pos start = Doors.canonical(snap, door);
        if (!Walks.standable(snap, start) || snap.skyVisible(start)) {
            return Set.of();
        }
        return Walks.reach(snap, start, limit, p -> !snap.skyVisible(p)).keySet();
    }

    private static boolean touches(Set<Pos> reach, List<Pos> doors) {
        for (Pos door : doors) {
            if (reach.contains(door)) {
                return true;
            }
        }
        return false;
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) {
            parent[ra] = rb;
        }
    }

    /**
     * @param building one building number per Plot, in the order given
     * @param count    how many distinct buildings the Plots make up
     */
    public record Buildings(int[] building, int count) {

        public boolean same(int plotA, int plotB) {
            return building[plotA] == building[plotB];
        }
    }

    /**
     * The per-Tier Building cap (09, the ladder table; 02, "Plots and signs" —
     * "Plots that connect under cover... form one building for the per-Tier
     * cap"). A new House or Workplace sign that stands alone raises the count by
     * one; a sign that joins an existing building — another door of the same
     * enclosure, or a unit off a hallway that already has a Plot — does not,
     * because the building it joins already counts.
     *
     * @param newSignJoinsAnExistingBuilding true when the sign being placed
     *                                       connects, under cover, to a building
     *                                       already on the count
     */
    public static CapCheck capCheck(Config cfg, Tier tier, Buildings current,
                                    boolean newSignJoinsAnExistingBuilding) {
        int cap = tier.buildingCap(cfg);
        int count = current.count() + (newSignJoinsAnExistingBuilding ? 0 : 1);
        return new CapCheck(count <= cap, count, cap);
    }

    /**
     * @param allowed whether the new sign fits under the cap
     * @param count   buildings after the new sign, the new building included if
     *                it makes one
     * @param cap     the Tier's Building cap
     */
    public record CapCheck(boolean allowed, int count, int cap) {
    }
}
