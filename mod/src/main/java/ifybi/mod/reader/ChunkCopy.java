package ifybi.mod.reader;

/**
 * One chunk's worth of a snapshot: the sections that fall inside the copied y
 * band, and the surface heightmap. Plain data; safe on any thread.
 */
public final class ChunkCopy {
	public final int chunkX;
	public final int chunkZ;
	/** Section y of {@code sections[0]}. */
	public final int minSectionY;
	/** Null entries are sections outside the copied band. */
	public final SectionCopy[] sections;
	/** 256 absolute world y values, indexed {@code z << 4 | x}. */
	public final int[] surface;

	public ChunkCopy(int chunkX, int chunkZ, int minSectionY, SectionCopy[] sections, int[] surface) {
		this.chunkX = chunkX;
		this.chunkZ = chunkZ;
		this.minSectionY = minSectionY;
		this.sections = sections;
		this.surface = surface;
	}

	public int stateId(int x, int y, int z) {
		int index = (y >> 4) - minSectionY;
		if (index < 0 || index >= sections.length) {
			return BlockView.UNKNOWN;
		}
		SectionCopy section = sections[index];
		return section == null ? BlockView.UNKNOWN : section.stateId(x & 15, y & 15, z & 15);
	}

	public int blockLight(int x, int y, int z) {
		int index = (y >> 4) - minSectionY;
		if (index < 0 || index >= sections.length) {
			return 0;
		}
		SectionCopy section = sections[index];
		return section == null ? 0 : section.blockLight(x & 15, y & 15, z & 15);
	}

	public int surfaceY(int x, int z) {
		return surface == null ? BlockView.UNKNOWN : surface[(z & 15) << 4 | (x & 15)];
	}

	public int bytes() {
		int total = surface == null ? 0 : surface.length * 4;
		for (SectionCopy section : sections) {
			if (section != null) {
				total += section.bytes();
			}
		}
		return total;
	}
}
