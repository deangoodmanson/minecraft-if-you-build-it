package ifybi.rules.structures;

import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;

/**
 * The Workplace grids, reachable from tests outside this package
 * (docs/07-testing.md). {@link Work} is package-private, because a grid is a
 * detail of the structure tests; the Inspector's tests want one anyway.
 */
public final class WorkplaceGrids {

    private WorkplaceGrids() {
    }

    /** The barn and its thirty-two farmed columns: a Grade 1 farm. */
    public static GridSnapshot farm() {
        return Work.farm();
    }

    public static Sign sign(Snapshot snap) {
        return Work.sign(snap);
    }
}
