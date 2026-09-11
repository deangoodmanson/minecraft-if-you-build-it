package ifybi.rules.domain;

import ifybi.rules.world.Pos;
import java.util.List;

/**
 * The road link's state (docs/02-domain-model.md, docs/mechanics/03-structures.md,
 * "Road link"). The geometry search belongs to the reader
 * ({@code ifybi.rules.claim.RoadLinkRules}); a plain scenario states the
 * result directly, exactly as the rules see it off a real search.
 *
 * @param connected        whether a walkable road reaches a hub or a connected town
 * @param via              {@code "hub"}, or the connected town's Claim id as a
 *                         string; null when not connected
 * @param length           route blocks to the nearest hub, including a
 *                         connected town's own length; null when not connected
 * @param litShare         share of route blocks lit to 8 or more; null when not connected
 * @param endsAt           where the road stops, when not connected; null when
 *                         the search found no route at all to name
 * @param route            the last verified route, as the columns it crosses at
 *                         their surface y, so a re-check can walk it column by
 *                         column before searching afresh; empty when not connected
 * @param straightDistance straight-line blocks to the nearest hub. Not part of
 *                         the documented Link, but what Travel's "an unconnected
 *                         town counts twice its straight-line distance"
 *                         (06, "Arrivals") needs when there is no route to
 *                         measure; see docs/m2/rules-notes.md
 * @param checkedOn        the day of the last check
 */
public record Link(
        boolean connected,
        String via,
        Integer length,
        Double litShare,
        Pos endsAt,
        List<Pos> route,
        int straightDistance,
        int checkedOn) {

    public Link {
        route = route == null ? List.of() : List.copyOf(route);
    }

    /**
     * The pre-M2 shape, five fields, for the mod's saved-data codec
     * ({@code ifybi.mod.state.TownCodecs}), which this module may not touch.
     */
    public Link(boolean connected, Integer length, Double litShare, int straightDistance,
               int checkedOn) {
        this(connected, null, length, litShare, null, List.of(), straightDistance, checkedOn);
    }

    public static Link connected(String via, int length, double litShare, List<Pos> route,
                                 int straightDistance, int day) {
        return new Link(true, via, length, litShare, null, route, straightDistance, day);
    }

    /** The pre-M2 shape: a connected link with no route geometry recorded. */
    public static Link connected(int length, double litShare, int day) {
        return new Link(true, null, length, litShare, null, List.of(), length, day);
    }

    public static Link unconnected(String via, Pos endsAt, List<Pos> route,
                                   int straightDistance, int day) {
        return new Link(false, via, null, null, endsAt, route, straightDistance, day);
    }

    /** The pre-M2 shape: no route geometry, only the straight-line distance. */
    public static Link unconnected(int straightDistance, int day) {
        return new Link(false, null, null, null, null, List.of(), straightDistance, day);
    }
}
