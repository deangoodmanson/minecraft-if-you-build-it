package ifybi.mod.rating;

import ifybi.mod.state.TownState;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The rating service's renders as filled maps (docs/mechanics/11-interface.md,
 * "Images": "the mod writes them into filled maps... item frames within 3
 * blocks of it are populated with the latest overhead render... and the
 * eye-level render... Owners also receive the overhead as a map item").
 *
 * <p>A render arrives as a PNG; a vanilla map is a fixed 128x128 palette of
 * {@link MapColor} ids and brightness. {@link #render} downsamples with AWT's
 * own {@code Graphics2D} (loaded server-side, exactly the way the render
 * spike's own tooling reads texture PNGs — nothing here touches a live
 * world) and matches each pixel to the nearest of vanilla's own colours by
 * building every {@code (MapColor, Brightness)} combination's real displayed
 * ARGB with {@link MapColor#calculateARGBColor} and taking the closest one.
 */
public final class Maps {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/rating");

	/** Every map is this many pixels square (vanilla's own {@code MapItem.IMAGE_WIDTH}). */
	private static final int SIZE = 128;

	static {
		// AWT must not try to open a display on a dedicated server.
		System.setProperty("java.awt.headless", "true");
	}

	private Maps() {
	}

	/**
	 * The overhead render first, the eye-level ("street") render second, into
	 * the item frames found within 3 blocks of the town's {@code [Notice]}
	 * sign, nearest first. Fewer frames than renders simply places fewer maps;
	 * a null render is skipped.
	 */
	public static void placeInFrames(ServerLevel level, TownState state, byte[] overheadPng,
			byte[] streetPng) {
		if (state.noticeBoard == null) {
			return;
		}
		List<ItemFrame> frames = framesNear(level, state.noticeBoard);
		if (frames.isEmpty()) {
			return;
		}
		if (overheadPng != null) {
			frames.get(0).setItem(mapItem(level, state.noticeBoard, overheadPng));
		}
		if (streetPng != null && frames.size() > 1) {
			frames.get(1).setItem(mapItem(level, state.noticeBoard, streetPng));
		}
	}

	/** The overhead render as a map item, handed to the owner with the Review book. */
	public static void giveOverheadMap(ServerPlayer player, byte[] overheadPng) {
		if (overheadPng == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		ItemStack stack = mapItem(level, player.blockPosition(), overheadPng);
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false);
		}
	}

	private static List<ItemFrame> framesNear(ServerLevel level, BlockPos board) {
		List<ItemFrame> found = level.getEntitiesOfClass(ItemFrame.class, new AABB(board).inflate(3));
		return found.stream()
				.sorted(Comparator
						.comparingInt((ItemFrame f) -> manhattan(f.blockPosition(), board))
						.thenComparingInt(f -> f.blockPosition().getY())
						.thenComparingInt(f -> f.blockPosition().getX())
						.thenComparingInt(f -> f.blockPosition().getZ()))
				.toList();
	}

	private static int manhattan(BlockPos a, BlockPos b) {
		return Math.abs(a.getX() - b.getX()) + Math.abs(a.getY() - b.getY())
				+ Math.abs(a.getZ() - b.getZ());
	}

	/** A fresh filled map at {@code at}, its 128x128 colours overwritten with {@code png}. */
	private static ItemStack mapItem(ServerLevel level, BlockPos at, byte[] png) {
		ItemStack stack = MapItem.create(level, at.getX(), at.getZ(), (byte) 0, false, false);
		MapId id = stack.get(DataComponents.MAP_ID);
		if (id == null) {
			return stack;
		}
		MapItemSavedData data = level.getMapData(id);
		if (data == null) {
			return stack;
		}
		byte[] colors = render(png);
		if (colors != null) {
			System.arraycopy(colors, 0, data.colors, 0, Math.min(colors.length, data.colors.length));
			data.setDirty();
		}
		return stack;
	}

	/** The PNG downsampled to 128x128 and matched to the nearest {@link MapColor}, or null. */
	private static byte[] render(byte[] png) {
		try {
			BufferedImage source = ImageIO.read(new ByteArrayInputStream(png));
			if (source == null) {
				return null;
			}
			BufferedImage scaled = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = scaled.createGraphics();
			g.drawImage(source, 0, 0, SIZE, SIZE, null);
			g.dispose();
			byte[] out = new byte[SIZE * SIZE];
			for (int y = 0; y < SIZE; y++) {
				for (int x = 0; x < SIZE; x++) {
					out[y * SIZE + x] = nearestMapColor(scaled.getRGB(x, y));
				}
			}
			return out;
		} catch (IOException | RuntimeException e) {
			LOG.warn("ifybi/rating: could not turn a render into a map: {}", e.toString());
			return null;
		}
	}

	/** vanilla's own palette ids run 0..63; 0 is {@link MapColor#NONE}, transparent. */
	private static final int MAX_MAP_COLOR_ID = 63;

	private static byte nearestMapColor(int argb) {
		int r = (argb >> 16) & 0xff;
		int g = (argb >> 8) & 0xff;
		int b = argb & 0xff;
		byte best = 0;
		long bestDistance = Long.MAX_VALUE;
		for (int id = 1; id <= MAX_MAP_COLOR_ID; id++) {
			MapColor color = MapColor.byId(id);
			if (color == null || color == MapColor.NONE) {
				continue;
			}
			for (MapColor.Brightness brightness : MapColor.Brightness.values()) {
				int candidate = color.calculateARGBColor(brightness);
				long distance = square(((candidate >> 16) & 0xff) - r)
						+ square(((candidate >> 8) & 0xff) - g)
						+ square((candidate & 0xff) - b);
				if (distance < bestDistance) {
					bestDistance = distance;
					best = color.getPackedId(brightness);
				}
			}
		}
		return best;
	}

	private static long square(int v) {
		return (long) v * v;
	}
}
