package ifybi.rules.structures;

import ifybi.rules.world.Pos;
import java.util.List;
import java.util.Set;

/**
 * One bounded flood fill from one side of a door
 * (docs/mechanics/03-structures.md, "Detection").
 *
 * @param cells    the interior space the fill reached
 * @param boundary every block that stopped it: walls, roof, floor, furniture,
 *                 beds, and the doors that are boundary
 * @param bounded  the fill stayed inside the snapshot and under the fill limit
 * @param opening  where it got out: the first sky-visible cell it reached, else
 *                 where it left the snapshot; the start when it was bounded
 * @param beds     bed blocks it touched
 * @param entryDoorsTouched entry doors it reached from the inside, lowest half
 * @param outdoor  the side this fill started from was itself sky-visible — the
 *                 doorstep was already outdoors before the fill walked anywhere.
 *                 An open street between two doors can still come back
 *                 {@code bounded}, walled in by neighbouring buildings' own
 *                 entry doors as boundary, and even reach a sky-visible cell
 *                 only deep inside a hole in some other roof; what makes it
 *                 the <em>outdoors</em> and never a Plot's own interior is
 *                 that it started there (docs/m2/ui-notes.md, "A blocking
 *                 defect found")
 */
public record Fill(
        Set<Pos> cells,
        Set<Pos> boundary,
        boolean bounded,
        Pos opening,
        List<Pos> beds,
        Set<Pos> entryDoorsTouched,
        boolean outdoor) {

    public boolean hasBed() {
        return !beds.isEmpty();
    }

    public int size() {
        return cells.size();
    }

    public boolean isEmpty() {
        return cells.isEmpty();
    }
}
