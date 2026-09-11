package ifybi.rules.structures;

import ifybi.rules.domain.RoadQuality;
import ifybi.rules.world.Pos;
import java.util.List;

/**
 * What the road graph measures (docs/mechanics/03-structures.md, "Road quality").
 * Every measure is taken over <b>counted</b> blocks only: a road block counts
 * only if its segment reaches the Town Hall's road graph or a certified
 * Structure's door path, so a gravel beach is not a road until someone walks a
 * road to it.
 *
 * @param roadBlocks     road-palette surface columns in the box, counted or not
 * @param countedBlocks  the ones whose segment reaches the Hall or a door path
 * @param segments       segments over all road blocks
 * @param countedSegments segments among the counted blocks
 * @param litBlocks      counted blocks lit to {@code roads.minLight} or more
 * @param wideBlocks     counted blocks with a counted road block on at least one side
 * @param connected      one flag per Structure passed in, in that order
 * @param quality        the four measures as the Reviewer reads them, 0 to 1
 * @param unlitAt        the first counted road block below {@code roads.minLight},
 *                       in scan order, or null when every counted block is lit.
 *                       Safety's unlit-road penalty names it, so a player is told
 *                       where to put the lantern (docs/mechanics/07, "Monitoring")
 */
public record RoadReport(
        int roadBlocks,
        int countedBlocks,
        int segments,
        int countedSegments,
        int litBlocks,
        int wideBlocks,
        List<Boolean> connected,
        RoadQuality quality,
        Pos unlitAt) {

    public RoadReport {
        connected = List.copyOf(connected);
    }
}
