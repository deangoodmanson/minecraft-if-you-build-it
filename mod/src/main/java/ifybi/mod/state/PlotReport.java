package ifybi.mod.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ifybi.rules.domain.Range;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/**
 * The Inspector's last report on a Plot, kept so the Report screen can be
 * reopened and the written book re-issued days later
 * (docs/mechanics/04-inspector.md, step 3; docs/mechanics/11-interface.md,
 * Screens, Report).
 *
 * <p>The rules' {@link ifybi.rules.domain.Certification} keeps the Grade and
 * the range but not the verdict of a *failed* check, and a fail is exactly the
 * report a player most wants to read again. So the dawn writes one of these for
 * every Plot it inspected, pass or fail, and it is persisted with the Town.
 *
 * @param faults each already naming its block position (PRD N3)
 * @param areaCount Workplaces: what the work area counted — 101 hydrated
 *                  farmland blocks, 9 sheep — or null for a House and for a
 *                  Workplace whose check never reached an area at all. The
 *                  Grade is on the Certification; this is the number behind it,
 *                  and the Plot screen turns it into a sentence with the Job's
 *                  own noun (docs/mechanics/03, the work-area table)
 */
public record PlotReport(
		UUID plotId,
		boolean passed,
		int grade,
		int capacity,
		Range rentRange,
		Range wageRange,
		List<String> faults,
		int day,
		Integer areaCount) {

	public PlotReport {
		faults = List.copyOf(faults);
	}

	/** A House's report: no work area to count. */
	public PlotReport(UUID plotId, boolean passed, int grade, int capacity, Range rentRange,
			Range wageRange, List<String> faults, int day) {
		this(plotId, passed, grade, capacity, rentRange, wageRange, faults, day, null);
	}

	public static final Codec<PlotReport> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("plot").forGetter(PlotReport::plotId),
			Codec.BOOL.fieldOf("passed").forGetter(PlotReport::passed),
			Codec.INT.fieldOf("grade").forGetter(PlotReport::grade),
			Codec.INT.fieldOf("capacity").forGetter(PlotReport::capacity),
			TownCodecs.RANGE.optionalFieldOf("rentRange")
					.forGetter(r -> Optional.ofNullable(r.rentRange())),
			TownCodecs.RANGE.optionalFieldOf("wageRange")
					.forGetter(r -> Optional.ofNullable(r.wageRange())),
			Codec.STRING.listOf().fieldOf("faults").forGetter(PlotReport::faults),
			Codec.INT.fieldOf("day").forGetter(PlotReport::day),
			// Written since M1b; a report from M1a is a House's and has none.
			Codec.INT.optionalFieldOf("areaCount")
					.forGetter(r -> Optional.ofNullable(r.areaCount())))
			.apply(i, (plot, passed, grade, capacity, rent, wage, faults, day, areaCount) ->
					new PlotReport(plot, passed, grade, capacity, rent.orElse(null),
							wage.orElse(null), faults, day, areaCount.orElse(null))));
}
