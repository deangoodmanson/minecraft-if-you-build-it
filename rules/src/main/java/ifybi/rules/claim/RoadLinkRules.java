package ifybi.rules.claim;

import ifybi.rules.Config;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Link;
import ifybi.rules.structures.RoadRules;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.Pos;
import ifybi.rules.world.RouteReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The road link search (docs/mechanics/03-structures.md, "Road link"). A town
 * is connected when a road, walked the same way {@code RoadRules} walks one
 * inside a Claim, reaches within {@code roads.hubRadius} of a hub or a road
 * block inside a connected town's Claim.
 *
 * <p>This search runs off any one Claim's box: it starts on the Claim's own
 * road blocks and steps out through a {@link RouteReader}, which may cost a
 * chunk read per column (docs/m0/chunk-reads.md), so every column is read at
 * most once and cached. A breadth-first search from every starting road block
 * at once finds the <em>nearest</em> qualifying column first, which is exactly
 * "the number of steps from the nearest Claim road block" that {@code length}
 * means.
 */
public final class RoadLinkRules {

    private static final int[] DX = {1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 1, -1};

    private RoadLinkRules() {
    }

    /**
     * @param claim          the searching town's Claim; the walk starts on its
     *                       road columns
     * @param hall           the Town Hall column, for the straight-line distance
     *                       Travel uses when the search does not connect (06)
     * @param hubs           hub columns from {@code roads.hubs}
     * @param connectedTowns other towns whose own link held at its last check,
     *                       Village or higher (03, "Road link") — the caller
     *                       filters to these before calling
     */
    public static Link search(Config cfg, RouteReader reader, Claim claim, Column hall,
                              List<Column> hubs, List<ConnectedTown> connectedTowns, int today) {
        int cap = cfg.i("roads.linkMaxLength");
        int hubRadius = cfg.i("roads.hubRadius");
        int litLight = cfg.i("roads.litLight");

        Map<Long, RouteReader.Surface> surfaces = new HashMap<>();
        Map<Long, Integer> dist = new HashMap<>();
        Map<Long, Long> parent = new HashMap<>();
        ArrayDeque<Column> frontier = new ArrayDeque<>();

        for (Column c : claimRoadStarts(cfg, reader, claim, surfaces)) {
            long k = key(c);
            if (dist.putIfAbsent(k, 0) == null) {
                parent.put(k, null);
                frontier.add(c);
            }
        }

        int straightDistance = (int) Math.round(nearestHub(hall, hubs));

        Column bestSoFar = null;
        double bestSoFarDist = Double.MAX_VALUE;
        int visited = 0;

        while (!frontier.isEmpty()) {
            Column cur = frontier.poll();
            visited++;
            double hubDist = nearestHub(cur, hubs);
            if (hubDist < bestSoFarDist) {
                bestSoFarDist = hubDist;
                bestSoFar = cur;
            }

            String via = null;
            ConnectedTown matched = null;
            if (hubDist <= hubRadius) {
                via = "hub";
            } else {
                for (ConnectedTown ct : connectedTowns) {
                    // "A connected town for this purpose is one of Village or
                    // higher whose link held at its last check, so two isolated
                    // Hamlets cannot connect each other" (03, "Road link"). The
                    // Tier check is the caller's — this class sees no Tier — but
                    // whether the town's own link held is right here on it.
                    if (ct.link().connected() && ct.claim().contains(cur.x(), cur.z())) {
                        via = "town";
                        matched = ct;
                        break;
                    }
                }
            }

            if (via != null) {
                List<Pos> route = reconstruct(cur, parent, surfaces);
                int length = dist.get(key(cur));
                if (matched != null && matched.link().length() != null) {
                    length += matched.link().length();
                }
                double lit = litShare(surfaces, route, litLight);
                return Link.connected(via, length, lit, route, straightDistance, today);
            }

            if (visited >= cap) {
                break;
            }

            RouteReader.Surface curSurface = surfaces.get(key(cur));
            for (int d = 0; d < 4; d++) {
                Column n = cur.offset(DX[d], DZ[d]);
                long nk = key(n);
                if (dist.containsKey(nk)) {
                    continue;
                }
                RouteReader.Surface ns = surfaceAt(reader, surfaces, n);
                if (ns.unknown() || !RoadRules.isRoad(cfg, ns.block())) {
                    continue;
                }
                if (!stepOk(curSurface, ns)) {
                    continue;
                }
                dist.put(nk, dist.get(key(cur)) + 1);
                parent.put(nk, key(cur));
                frontier.add(n);
            }
        }

        List<Pos> route = bestSoFar == null ? List.of() : reconstruct(bestSoFar, parent, surfaces);
        Pos endsAt = bestSoFar == null ? null : posAt(bestSoFar, surfaces);
        return Link.unconnected(null, endsAt, route, straightDistance, today);
    }

    /**
     * Re-reads only the route's own columns, cheaply, before a fresh search: true
     * when every one is still road and every consecutive pair still steps legally
     * (03, "The search... first re-verifies the last known route").
     */
    public static boolean verify(Config cfg, RouteReader reader, Link link) {
        List<Pos> route = link.route();
        if (route.isEmpty()) {
            return false;
        }
        RouteReader.Surface prev = null;
        for (Pos p : route) {
            RouteReader.Surface s = reader.surface(p.x(), p.z());
            if (s.unknown() || !RoadRules.isRoad(cfg, s.block())) {
                return false;
            }
            if (prev != null && !stepOk(prev, s)) {
                return false;
            }
            prev = s;
        }
        return true;
    }

    // ---- the walk -----------------------------------------------------

    private static List<Column> claimRoadStarts(Config cfg, RouteReader reader, Claim claim,
                                                 Map<Long, RouteReader.Surface> surfaces) {
        List<Column> out = new ArrayList<>();
        if (!claim.measured()) {
            return out;
        }
        Box box = claim.box();
        BitSet cols = claim.columns();
        for (int i = cols.nextSetBit(0); i >= 0; i = cols.nextSetBit(i + 1)) {
            Column c = box.columnAt(i);
            RouteReader.Surface s = surfaceAt(reader, surfaces, c);
            if (!s.unknown() && RoadRules.isRoad(cfg, s.block())) {
                out.add(c);
            }
        }
        return out;
    }

    /** A step is allowed at the same y, or one block where either side is a slab or stair. */
    private static boolean stepOk(RouteReader.Surface a, RouteReader.Surface b) {
        int dy = Math.abs(a.y() - b.y());
        if (dy == 0) {
            return true;
        }
        if (dy == 1) {
            return a.block().halfStep() || b.block().halfStep();
        }
        return false;
    }

    private static List<Pos> reconstruct(Column stop, Map<Long, Long> parent,
                                         Map<Long, RouteReader.Surface> surfaces) {
        List<Pos> out = new ArrayList<>();
        Long k = key(stop);
        while (k != null) {
            Column c = unkey(k);
            out.add(posAt(c, surfaces));
            k = parent.get(k);
        }
        Collections.reverse(out);
        return out;
    }

    private static double litShare(Map<Long, RouteReader.Surface> surfaces, List<Pos> route,
                                   int litLight) {
        if (route.isEmpty()) {
            return 0;
        }
        int lit = 0;
        for (Pos p : route) {
            RouteReader.Surface s = surfaces.get(key(p.x(), p.z()));
            if (s != null && s.blockLight() >= litLight) {
                lit++;
            }
        }
        return (double) lit / route.size();
    }

    private static Pos posAt(Column c, Map<Long, RouteReader.Surface> surfaces) {
        RouteReader.Surface s = surfaces.get(key(c));
        return new Pos(c.x(), s.y(), c.z());
    }

    private static double nearestHub(Column c, List<Column> hubs) {
        double best = Double.MAX_VALUE;
        for (Column h : hubs) {
            double dx = c.x() - h.x();
            double dz = c.z() - h.z();
            best = Math.min(best, Math.sqrt(dx * dx + dz * dz));
        }
        return best;
    }

    private static RouteReader.Surface surfaceAt(RouteReader reader,
                                                  Map<Long, RouteReader.Surface> cache, Column c) {
        return cache.computeIfAbsent(key(c), k -> reader.surface(c.x(), c.z()));
    }

    private static long key(Column c) {
        return key(c.x(), c.z());
    }

    private static long key(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xffffffffL);
    }

    private static Column unkey(long k) {
        return new Column((int) (k >> 32), (int) k);
    }

    /** Another town whose own link held at its last check (03, "Road link"). */
    public record ConnectedTown(Claim claim, Link link) {
    }
}
