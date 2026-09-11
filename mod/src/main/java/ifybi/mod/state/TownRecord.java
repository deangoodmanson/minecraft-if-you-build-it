package ifybi.mod.state;

import java.util.Arrays;
import java.util.BitSet;
import java.util.stream.LongStream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * A Town as world-attached saved data (ADR-0002: "Town state persists as
 * world-attached saved data, one record set per town"). A few fields from
 * docs/02-domain-model.md plus the Claim's column bitset, which is the only
 * large thing a Town carries: a City's Claim is capped at 92,000 columns
 * (docs/mechanics/09), so 92,000 bits, 1,438 longs, about 11.5 kB.
 *
 * <p>The bitset is stored as a {@code long[]}, which {@code NbtOps} writes as a
 * single {@code LongArrayTag}. Storing it as a list of booleans or of packed
 * ints would cost an order of magnitude more, in both the encode and the file.
 */
public final class TownRecord extends SavedData {
	/**
	 * The file is {@code <world>/data/ifybi_town.dat}. One record per world for
	 * this spike; the shipped mod holds a list of towns in one record, or one
	 * record per town id.
	 */
	public static final String ID = "ifybi_town";

	/**
	 * Vanilla insists on a {@link DataFixTypes}. Nothing in it knows about this
	 * mod, so the only safe posture is: always write the current data version, so
	 * the fixer is a no-op inside a Minecraft release, and carry our own
	 * {@link #schema} to migrate across releases ourselves.
	 */
	private static final DataFixTypes DATA_FIX_TYPE = DataFixTypes.SAVED_DATA_MAP_DATA;

	public static final int SCHEMA = 1;

	public String name;
	public int tier;
	public long day;
	public long changeHash;
	public long marks;
	public int boxMinX;
	public int boxMinZ;
	public int boxMaxX;
	public int boxMaxZ;
	public BitSet columns;
	public int schema;
	/** Not persisted: how many times this record has been encoded this run. */
	public transient int writes;

	public TownRecord() {
		this("", 0, 0, 0, 0, 0, 0, 0, 0, new BitSet(), SCHEMA);
	}

	public TownRecord(String name, int tier, long day, long changeHash, long marks,
			int boxMinX, int boxMinZ, int boxMaxX, int boxMaxZ, BitSet columns, int schema) {
		this.name = name;
		this.tier = tier;
		this.day = day;
		this.changeHash = changeHash;
		this.marks = marks;
		this.boxMinX = boxMinX;
		this.boxMinZ = boxMinZ;
		this.boxMaxX = boxMaxX;
		this.boxMaxZ = boxMaxZ;
		this.columns = columns;
		this.schema = schema;
	}

	private static final Codec<BitSet> BIT_SET = Codec.LONG_STREAM.xmap(
			stream -> BitSet.valueOf(stream.toArray()),
			bits -> Arrays.stream(bits.toLongArray()));

	public static final Codec<TownRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("name").forGetter(t -> t.name),
			Codec.INT.fieldOf("tier").forGetter(t -> t.tier),
			Codec.LONG.fieldOf("day").forGetter(t -> t.day),
			Codec.LONG.fieldOf("changeHash").forGetter(t -> t.changeHash),
			Codec.LONG.fieldOf("marks").forGetter(t -> t.marks),
			Codec.INT.fieldOf("boxMinX").forGetter(t -> t.boxMinX),
			Codec.INT.fieldOf("boxMinZ").forGetter(t -> t.boxMinZ),
			Codec.INT.fieldOf("boxMaxX").forGetter(t -> t.boxMaxX),
			Codec.INT.fieldOf("boxMaxZ").forGetter(t -> t.boxMaxZ),
			BIT_SET.fieldOf("columns").forGetter(t -> t.columns),
			Codec.INT.optionalFieldOf("schema", SCHEMA).forGetter(t -> t.schema))
			.apply(instance, TownRecord::new));

	public static final SavedDataType<TownRecord> TYPE =
			new SavedDataType<>(ID, TownRecord::new, CODEC, DATA_FIX_TYPE);

	/** Population count of the Claim, the {@code area} of docs/02-domain-model.md. */
	public int area() {
		return columns.cardinality();
	}

	/**
	 * Fill the Claim with a City-sized bitset, for the write-cost measurement.
	 * The shape is deliberately ragged — a solid run of ones would gzip to
	 * nothing and flatter the file size — but deterministic, so the number is
	 * repeatable.
	 */
	public void fillClaim(int columnsWanted, int side) {
		BitSet bits = new BitSet(side * side);
		long seed = 0x9e3779b97f4a7c15L;
		int set = 0;
		int i = 0;
		int limit = side * side;
		while (set < columnsWanted && i < limit) {
			seed ^= seed << 13;
			seed ^= seed >>> 7;
			seed ^= seed << 17;
			// A real Claim nearly fills its own bounding box, with a ragged edge.
			if ((seed & 0xff) != 0) {
				bits.set(i);
				set++;
			}
			i++;
		}
		this.columns = bits;
		this.boxMinX = -side / 2;
		this.boxMinZ = -side / 2;
		this.boxMaxX = side / 2;
		this.boxMaxZ = side / 2;
	}

	@Override
	public String toString() {
		return "TownRecord[name=" + name + " tier=" + tier + " day=" + day
				+ " changeHash=" + Long.toHexString(changeHash) + " marks=" + marks
				+ " area=" + area() + " schema=" + schema + "]";
	}
}
