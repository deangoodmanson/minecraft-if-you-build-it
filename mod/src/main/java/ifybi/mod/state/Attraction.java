package ifybi.mod.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ifybi.rules.attraction.Diamond;
import ifybi.rules.world.Pos;
import net.minecraft.core.BlockPos;

/**
 * A field a town has marked with an {@code [Attraction]} sign
 * (docs/specs/ballfield-tourism.md, Phase 1b).
 *
 * <p>Held on the {@link TownState} beside the Treasury and the Notice Board,
 * and not a {@link PlotWorld}: it has no door, no Certification, no Lease and
 * no Job, and most of what reads a Plot takes one that is not a House for a
 * Workplace.
 */
public record Attraction(BlockPos sign, String sport, Diamond diamond) {

	public static final String BASEBALL = "baseball";

	private static final Codec<Pos> POS = BlockPos.CODEC.xmap(
			at -> Pos.of(at.getX(), at.getY(), at.getZ()),
			at -> new BlockPos(at.x(), at.y(), at.z()));

	private static final Codec<Diamond> DIAMOND = RecordCodecBuilder.create(i -> i.group(
			POS.fieldOf("home").forGetter(Diamond::home),
			Codec.INT.fieldOf("dx").forGetter(Diamond::dx),
			Codec.INT.fieldOf("dz").forGetter(Diamond::dz),
			Codec.INT.fieldOf("side").forGetter(Diamond::side))
			.apply(i, Diamond::new));

	public static final Codec<Attraction> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("sign").forGetter(Attraction::sign),
			Codec.STRING.fieldOf("sport").forGetter(Attraction::sport),
			DIAMOND.fieldOf("diamond").forGetter(Attraction::diamond))
			.apply(i, Attraction::new));
}
