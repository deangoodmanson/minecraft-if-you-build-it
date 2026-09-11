package ifybi.rules.structures;

import ifybi.rules.world.Pos;
import java.util.List;
import java.util.Set;

/**
 * What the Ore Mine checklist found (docs/mechanics/13-mines.md, "Inspection
 * and Grade"): a <b>building</b> around the shaft mouth, graded exactly as any
 * Workplace's building is, and a <b>shaft</b> — the road down from the door —
 * whose reachable, lit, road-palette tunnel network is graded on its own table.
 * "The mine's Grade is then the lower of the building grade and the tunnel
 * grade, as for every Workplace."
 *
 * <p>Economics — the wage, the survey's two numbers, the sweep, payroll — are
 * {@link ifybi.rules.mines.MineRules} and {@link ifybi.rules.domain.OreMine};
 * this is geometry only, the same split {@link WorkplaceCheck} and
 * {@link ifybi.rules.mines.MineRules} keep between them.
 *
 * @param pass          every row holds: the building, the two chests, the shaft
 * @param faults        every fault, the building's first, in the House's wording
 * @param buildingGrade 1 to 5 on a passing building, 0 on a failed one
 * @param tunnelGrade   1 to 5 from the lit tunnel block count against 13's own
 *                      table, 0 when the shaft holds fewer than the Grade 1 count
 * @param grade         the lower of the two; 0 on a fail
 * @param capacity      Residents it employs, by Grade — the same table a
 *                      Workplace uses ({@link WorkplaceRules#capacity})
 * @param anchor        the smithing table inside the building, or null
 * @param enclosure     the entrance building's interior, the fill from its door
 * @param outputChest   the block under the {@code [Output]} sign within 4 blocks
 *                      of the {@code [Mine]} sign, or null when there is none
 * @param suppliesChest as {@code outputChest}, for {@code [Supplies]}
 * @param depthLine     the y of the shaft's lowest reachable road block, only
 *                      meaningful when {@code pass}
 * @param tunnelBlocks  lit, road-palette, walkable positions reached from the
 *                      door along the shaft — what the tunnel Grade table reads
 */
public record MineCheck(
        boolean pass,
        List<String> faults,
        int buildingGrade,
        int tunnelGrade,
        int grade,
        int capacity,
        Pos anchor,
        Set<Pos> enclosure,
        Pos outputChest,
        Pos suppliesChest,
        int depthLine,
        int tunnelBlocks) {

    public MineCheck {
        faults = List.copyOf(faults);
        enclosure = Set.copyOf(enclosure);
    }

    /** A fail with nothing to measure: no signed door, or no building at all. */
    public static MineCheck failed(List<String> faults) {
        return new MineCheck(false, faults, 0, 0, 0, 0, null, Set.of(), null, null, 0, 0);
    }
}
