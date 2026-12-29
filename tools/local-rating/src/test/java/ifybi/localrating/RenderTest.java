package ifybi.localrating;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.localrating.Renderer.Picture;
import ifybi.localrating.Structure.State;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class RenderTest {

	private static BufferedImage image(Picture p) throws IOException {
		return ImageIO.read(new ByteArrayInputStream(p.png()));
	}

	@Test
	void readsTheModsExport() throws IOException {
		Structure s = Structure.fromNbt(Fixtures.nbt(3, 2, 4, new String[] {"air", "stone", "oak_door@west"},
				new int[][] {{2, 1, 3, 1}, {0, 0, 0, 2}}));
		assertEquals(List.of(3, 2, 4), List.of(s.sizeX, s.sizeY, s.sizeZ));
		assertEquals("stone", s.at(2, 1, 3).name());
		assertEquals("west", s.at(0, 0, 0).prop("facing", ""));
		assertTrue(s.at(1, 0, 0).isAir(), "a cell nobody listed is air");
		assertTrue(s.at(-1, 0, 0).isAir(), "outside is air");
	}

	@Test
	void refusesABrokenExport() {
		assertThrows(IOException.class, () -> Structure.fromNbt(new byte[] {1, 2, 3}));
		assertThrows(IllegalArgumentException.class, () -> Structure.fromNbt(
				Fixtures.nbt(100_000, 100_000, 1, new String[] {"air"}, new int[0][])));
		assertThrows(IllegalArgumentException.class, () -> Structure.fromNbt(
				Fixtures.nbt(1, 1, 1, new String[] {"air"}, new int[][] {{5, 0, 0, 0}})));
	}

	@Test
	void knowsEveryBlockInTheTemplates() throws IOException {
		TreeSet<String> unknown = new TreeSet<>();
		try (Stream<Path> files = Files.list(Path.of(System.getProperty("templates")))) {
			for (Path f : files.filter(p -> p.toString().endsWith(".snbt")).toList()) {
				Structure s = Structure.fromTemplate(Files.readString(f));
				for (int i = 0; i < s.sizeX * s.sizeY * s.sizeZ; i++) {
					State b = s.at(i % s.sizeX, i / s.sizeX / s.sizeZ, i / s.sizeX % s.sizeZ);
					if (!b.isAir() && Blocks.colour(b.name()) == Blocks.UNKNOWN) {
						unknown.add(b.name());
					}
				}
			}
		}
		assertTrue(unknown.isEmpty(), "no colour for " + unknown);
	}

	@Test
	void woodAndDyeNamesAreNotConfused() {
		assertEquals(Blocks.colour("dark_oak_planks"), Blocks.colour("dark_oak_stairs"));
		assertFalse(Blocks.colour("oak_planks") == Blocks.colour("dark_oak_planks"));
		assertFalse(Blocks.colour("red_sandstone") == Blocks.colour("red_wool"));
		assertFalse(Blocks.colour("blue_wool") == Blocks.colour("light_blue_wool"));
		assertEquals(Blocks.colour("stone_brick_wall"), Blocks.colour("stone_bricks"));
	}

	@Test
	void onlyWholeSolidBlocksHideTheirNeighbours() {
		assertTrue(Blocks.hides(new State("stone", Map.of())));
		assertTrue(Blocks.hides(new State("oak_slab", Map.of("type", "double"))));
		for (String n : List.of("oak_slab", "glass", "water", "oak_stairs", "oak_fence", "air")) {
			assertFalse(Blocks.hides(new State(n, Map.of())), n);
		}
	}

	@Test
	void countsOnlyWhatIsInView() throws IOException {
		// A diamond block sealed inside a cube of stone, gold on top.
		int[][] blocks = new int[28][];
		for (int i = 0; i < 27; i++) {
			blocks[i] = new int[] {i % 3, i / 9, i / 3 % 3, i == 13 ? 2 : 1};
		}
		blocks[27] = new int[] {1, 3, 1, 3};
		Structure s = Structure.fromNbt(Fixtures.nbt(3, 5, 3,
				new String[] {"air", "stone", "diamond_block", "gold_block"}, blocks));
		Map<String, Integer> seen = Renderer.overhead(s).visible();
		assertEquals(1, seen.get("gold_block"));
		assertEquals(8, seen.get("stone"), "the eight round the gold block");
		assertFalse(seen.containsKey("diamond_block"));
	}

	@Test
	void eachCornerSeesItsOwnSides() throws IOException {
		// Red on the south-east side of a wall, blue on the north-west.
		Structure s = Structure.fromNbt(Fixtures.nbt(9, 9, 9, new String[] {"air", "red_wool", "blue_wool"},
				new int[][] {{5, 0, 5, 1}, {5, 1, 5, 1}, {4, 0, 4, 2}, {4, 1, 4, 2}}));
		int middle = image(Renderer.corner(s, 1, 1)).getRGB(512, 440);
		assertTrue((middle >> 16 & 255) > (middle & 255), "red from the south-east");
		middle = image(Renderer.corner(s, -1, -1)).getRGB(512, 440);
		assertTrue((middle & 255) > (middle >> 16 & 255), "blue from the north-west");
	}

	@Test
	void overheadHasNorthAtTheTopAndEastOnTheRight() throws IOException {
		Structure s = Structure.fromNbt(Fixtures.nbt(4, 1, 4, new String[] {"air", "red_wool", "blue_wool"},
				new int[][] {{3, 0, 0, 1}, {0, 0, 3, 2}}));
		BufferedImage i = image(Renderer.overhead(s));
		int northEast = i.getRGB(900, 130);
		int southWest = i.getRGB(130, 900);
		assertTrue((northEast >> 16 & 255) > 120 && (northEast & 255) < 80);
		assertTrue((southWest & 255) > 120 && (southWest >> 16 & 255) < 80);
	}

	@Test
	void theStreetViewSurvivesBlocksBehindAndBesideTheEye() throws IOException {
		Structure s = Structure.fromNbt(Fixtures.hut());
		Picture p = Renderer.street(s, new double[] {0.5, 1.6, 0.5}, new double[] {7.5, 1.5, 7.5});
		BufferedImage i = image(p);
		assertEquals(Blocks.colour("stone") >> 16 & 255, i.getRGB(512, 600) >> 16 & 255, 30);
		assertTrue(p.visible().containsKey("oak_planks"), "the hut is ahead");
		assertArrayEquals(p.png(), Renderer.street(s, new double[] {0.5, 1.6, 0.5},
				new double[] {7.5, 1.5, 7.5}).png(), "the same picture every time, or the cache is useless");
	}

	@Test
	void aHouseIsSeenFromItsDoor() throws IOException {
		Structure s = Structure.fromNbt(Fixtures.hut());
		// A door near the north edge looks north, whichever way it was hung.
		for (String facing : List.of("north", "south")) {
			assertEquals(-1, Rater.front(new Rater.House(s, new int[] {4, 1, 1}, facing))[1]);
			assertEquals(1, Rater.front(new Rater.House(s, new int[] {4, 1, 6}, facing))[1]);
		}
		assertTrue(Arrays.equals(new int[] {1, 1},
				Rater.front(new Rater.House(s, new int[] {6, 1, 5}, "east"))));
	}
}
