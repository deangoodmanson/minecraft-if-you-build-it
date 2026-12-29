package ifybi.localrating;

import ifybi.localrating.Structure.State;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a block looks like: a few flat-coloured boxes. No Minecraft textures are
 * used or needed; the colours are ours, chosen to be close to each block's
 * average, and a block nobody listed gets a plain grey.
 */
final class Blocks {

	/** A box inside the block's own cell, in sixteenths, with an ARGB colour. */
	record Part(int x0, int y0, int z0, int x1, int y1, int z1, int argb) {
	}

	static final int UNKNOWN = 0xFF9A8FA0;

	private static final Map<String, Integer> WOOD = new LinkedHashMap<>();
	private static final Map<String, Integer> BARK = new LinkedHashMap<>();
	private static final Map<String, Integer> DYE = new LinkedHashMap<>();
	/** Whole ids first, then fragments of ids, in order: the first hit wins. */
	private static final Map<String, Integer> NAMED = new LinkedHashMap<>();

	static {
		put(WOOD, "dark_oak", 0x432B14, "pale_oak", 0xE4DAD8, "oak", 0xA2834F, "spruce", 0x735531,
				"birch", 0xC0AF79, "jungle", 0xA07351, "acacia", 0xA85A32, "mangrove", 0x763631,
				"cherry", 0xE3B3AD, "bamboo", 0xC1AD50, "crimson", 0x653147, "warped", 0x2B6963);
		put(BARK, "dark_oak", 0x3C2F1A, "pale_oak", 0x574D4B, "oak", 0x6D5533, "spruce", 0x3B2711,
				"birch", 0xD7D7D2, "jungle", 0x554419, "acacia", 0x676157, "mangrove", 0x54432A,
				"cherry", 0x36202B, "crimson", 0x5C1A1E, "warped", 0x3A3A4E);
		put(DYE, "light_blue", 0x3AAFD9, "light_gray", 0x8E8E86, "white", 0xE9ECEC,
				"orange", 0xF07613, "magenta", 0xBD44B3, "yellow", 0xF8C627, "lime", 0x70B919,
				"pink", 0xED8DAC, "gray", 0x3E4447, "cyan", 0x158991, "purple", 0x792AAC,
				"blue", 0x35399D, "brown", 0x724728, "green", 0x546D1B, "red", 0xA12722,
				"black", 0x141519);
		put(NAMED, "grass_block", 0x6AA341, "short_grass", 0x6AA341, "tall_grass", 0x6AA341,
				"fern", 0x5F9A3C, "moss", 0x596D2D, "podzol", 0x5B3F18, "mycelium", 0x6F6265,
				"coarse_dirt", 0x77553B, "dirt_path", 0x947A41, "rooted_dirt", 0x90674C,
				"farmland", 0x6B4526, "packed_mud", 0x8E6A4F, "mud_brick", 0x89674F, "mud", 0x3C393C,
				"dirt", 0x866043, "gravel", 0x837F7E, "clay", 0xA0A6B3,
				"red_sandstone", 0xBA631D, "sandstone", 0xD8CB9B, "red_sand", 0xBE6621,
				"soul_sand", 0x513E32, "sand", 0xDBCFA3,
				"polished_andesite", 0x848786, "andesite", 0x888888, "diorite", 0xBCBCBC,
				"granite", 0x956755, "tuff", 0x6C6D66, "calcite", 0xDFE0DC, "basalt", 0x505154,
				"blackstone", 0x2A2329, "deepslate", 0x4B4B50, "obsidian", 0x0F0A18,
				"bedrock", 0x555555, "end_stone", 0xDBDE9E, "quartz", 0xEBE5DE,
				"nether_brick", 0x2C151A, "netherrack", 0x612626, "purpur", 0xA97DA9,
				"dark_prismarine", 0x335B4B, "prismarine", 0x639C97, "sea_lantern", 0xACC7BE,
				"mossy_", 0x6E765E, "cobblestone", 0x7F7F7F, "cobbled", 0x4D4D50,
				"stone_brick", 0x7A797A, "stonecutter", 0x7B766F, "grindstone", 0x8B8B8B,
				"glowstone", 0xF0C070, "redstone", 0xA01808, "lodestone", 0x939599, "smooth_stone", 0x9E9E9E,
				"coal_ore", 0x69696A, "iron_ore", 0x88817A, "_ore", 0x7D8A85, "stone", 0x7D7D7D,
				"brick", 0x966153, "terracotta", 0x985E43,
				"water", 0xB03F63D8, "lava", 0xD45A12, "ice", 0x91B7FD, "snow", 0xF6FBFB,
				"iron_bars", 0x908A8D8C, "chain", 0x3E444C, "anvil", 0x444444, "cauldron", 0x4A494A,
				"hopper", 0x4B4A4B, "copper", 0xBF6B50, "iron", 0xDCDCDC, "gold", 0xF6D03D,
				"diamond", 0x62EDE4, "emerald", 0x2ACB57, "lapis", 0x1E438C, "coal_block", 0x101010,
				"glass", 0x60C5DCE0, "torch", 0xFFD060, "lantern", 0xE8A84A, "campfire", 0xD98030,
				"shroomlight", 0xF09346, "candle", 0xE8CF9A, "end_rod", 0xF0EDE6,
				"hay_block", 0xBFA020, "bookshelf", 0x8C6A3C, "crafting_table", 0x7C5531,
				"cartography", 0x6B5540, "fletching", 0xC5B485, "smithing", 0x393A47,
				"composter", 0x704626, "barrel", 0x87653A, "chest", 0xA2742B, "lectern", 0xAD8952,
				"loom", 0x9A7F5C, "smoker", 0x5C5650, "furnace", 0x6E6E6E, "brewing", 0x7A6651,
				"enchanting", 0x7A2020, "bell", 0xFDEB6E, "bed", 0xA12722, "beehive", 0xB49255,
				"bee_nest", 0xCAA049, "item_frame", 0x9C6F3F, "painting", 0x9C6F3F,
				"flower_pot", 0x7C4535, "potted", 0x6E8040, "ladder", 0x7C6036, "scaffolding", 0xAA8447,
				"sugar_cane", 0x94C065, "wheat", 0xC2A53C, "carrots", 0x5C9A2C, "potatoes", 0x5A9A34,
				"beetroots", 0x5C8A34, "melon", 0x6F9A1E, "pumpkin", 0xC57518, "cactus", 0x557F2B,
				"vine", 0x3F6E22, "lily_pad", 0x208030, "kelp", 0x3F6E22, "seagrass", 0x3F6E22,
				"mushroom", 0xA06A50, "sapling", 0x4F8030, "bush", 0x5A7038, "flower", 0xE0D040,
				"dandelion", 0xFFEC4F, "poppy", 0xED302C, "azure_bluet", 0xE8ECE0,
				"oxeye_daisy", 0xF0F0E8, "cornflower", 0x466AEB, "allium", 0xB878ED,
				"tulip", 0xE07050, "orchid", 0x2AA8E8, "lily", 0xF4F4F0, "rose", 0xC02A20,
				"lilac", 0xB892B8, "peony", 0xE0A0D8, "azalea", 0x5F7A2A, "dead", 0x8A6A3A,
				"leaves", 0x4F8030, "rail", 0x8A7A60, "tnt", 0xC04030, "sponge", 0xC3C04A,
				"slime", 0x70C05B, "honey", 0xF5A52B, "bone_block", 0xE5E1CF);
	}

	private Blocks() {
	}

	private static void put(Map<String, Integer> map, Object... pairs) {
		for (int i = 0; i < pairs.length; i += 2) {
			int c = (Integer) pairs[i + 1];
			map.put((String) pairs[i], (c >>> 24) == 0 ? 0xFF000000 | c : c);
		}
	}

	private static Integer prefixed(Map<String, Integer> map, String name) {
		for (Map.Entry<String, Integer> e : map.entrySet()) {
			if (name.startsWith(e.getKey() + "_")) {
				return e.getValue();
			}
		}
		return null;
	}

	static int colour(String name) {
		if (name.endsWith("_leaves")) {
			return name.startsWith("spruce") ? 0xFF3F6240 : name.startsWith("birch") ? 0xFF6B9048
					: name.startsWith("cherry") ? 0xFFE8AFC8 : NAMED.get("leaves");
		}
		String n = name.startsWith("waxed_") ? name.substring(6) : name;
		boolean stripped = n.startsWith("stripped_");
		if (stripped) {
			n = n.substring(9);
		}
		boolean bark = n.endsWith("_log") || n.endsWith("_wood") || n.endsWith("_stem")
				|| n.endsWith("_hyphae");
		Integer wood = prefixed(bark && !stripped ? BARK : WOOD, n);
		if (wood != null && !n.endsWith("sapling")) {
			return wood;
		}
		Integer dye = prefixed(DYE, n);
		if (dye != null && (n.endsWith("wool") || n.endsWith("carpet") || n.contains("concrete")
				|| n.endsWith("terracotta") || n.endsWith("bed") || n.endsWith("banner")
				|| n.endsWith("candle") || n.contains("shulker"))) {
			return dye;
		}
		if (dye != null && n.contains("stained_glass")) {
			return 0x80000000 | dye & 0xFFFFFF;
		}
		Integer exact = NAMED.get(n);
		if (exact != null) {
			return exact;
		}
		for (Map.Entry<String, Integer> e : NAMED.entrySet()) {
			if (n.contains(e.getKey())) {
				return e.getValue();
			}
		}
		return n.equals("sign") || n.contains("_sign") ? WOOD.get("oak") : UNKNOWN;
	}

	/** True when this block hides everything behind it. */
	static boolean hides(State s) {
		if (s.isAir() || (colour(s.name()) >>> 24) != 0xFF) {
			return false;
		}
		List<Part> p = parts(s);
		return p.size() == 1 && p.get(0).equals(new Part(0, 0, 0, 16, 16, 16, p.get(0).argb()));
	}

	static List<Part> parts(State s) {
		String n = s.name();
		int c = colour(n);
		List<Part> out = new ArrayList<>(4);
		if (s.isAir() || n.equals("light") || n.equals("barrier") || n.equals("structure_void")) {
			return out;
		}
		if (n.endsWith("_slab")) {
			String type = s.prop("type", "bottom");
			out.add(new Part(0, type.equals("top") ? 8 : 0, 0, 16, type.equals("bottom") ? 8 : 16, 16, c));
		} else if (n.endsWith("_stairs")) {
			boolean top = s.prop("half", "bottom").equals("top");
			out.add(new Part(0, top ? 8 : 0, 0, 16, top ? 16 : 8, 16, c));
			int lo = top ? 0 : 8;
			out.add(half(s.prop("facing", "north"), lo, lo + 8, 8, c));
		} else if (n.endsWith("_fence") || n.endsWith("_wall") || n.endsWith("_pane")
				|| n.equals("iron_bars")) {
			boolean wall = n.endsWith("_wall");
			boolean thin = n.endsWith("_pane") || n.equals("iron_bars");
			int r = wall ? 4 : thin ? 1 : 2;
			int arm = wall ? 3 : 1;
			int h = wall ? 14 : 16;
			out.add(new Part(8 - r, 0, 8 - r, 8 + r, 16, 8 + r, c));
			int lo = n.endsWith("_fence") ? 6 : 0;
			if (joined(s, "north")) {
				out.add(new Part(8 - arm, lo, 0, 8 + arm, h, 8 - r, c));
			}
			if (joined(s, "south")) {
				out.add(new Part(8 - arm, lo, 8 + r, 8 + arm, h, 16, c));
			}
			if (joined(s, "west")) {
				out.add(new Part(0, lo, 8 - arm, 8 - r, h, 8 + arm, c));
			}
			if (joined(s, "east")) {
				out.add(new Part(8 + r, lo, 8 - arm, 16, h, 8 + arm, c));
			}
		} else if (n.endsWith("_fence_gate")) {
			boolean alongX = s.prop("facing", "north").matches("north|south");
			out.add(alongX ? new Part(0, 5, 7, 16, 16, 9, c) : new Part(7, 5, 0, 9, 16, 16, c));
		} else if (n.endsWith("_door")) {
			String facing = s.prop("facing", "north");
			if (s.prop("open", "false").equals("true")) {
				facing = turned(facing, s.prop("hinge", "left").equals("right"));
			}
			// A door stands on the side of its cell it faces away from.
			out.add(half(opposite(facing), 0, 16, 3, c));
		} else if (n.endsWith("_trapdoor")) {
			if (s.prop("open", "false").equals("true")) {
				out.add(half(opposite(s.prop("facing", "north")), 0, 16, 3, c));
			} else {
				boolean top = s.prop("half", "bottom").equals("top");
				out.add(new Part(0, top ? 13 : 0, 0, 16, top ? 16 : 3, 16, c));
			}
		} else if (n.contains("wall_") && (n.endsWith("sign") || n.endsWith("banner"))
				|| n.equals("ladder") || n.equals("item_frame")) {
			out.add(half(opposite(s.prop("facing", "north")), 2, 14, 2, c));
		} else if (n.endsWith("sign")) {
			out.add(new Part(7, 0, 7, 9, 9, 9, c));
			out.add(new Part(1, 9, 7, 15, 16, 9, c));
		} else if (n.endsWith("banner")) {
			out.add(new Part(2, 0, 7, 14, 16, 9, c));
		} else if (n.endsWith("carpet") || n.endsWith("pressure_plate") || n.equals("lily_pad")
				|| n.endsWith("rail") || n.equals("snow")) {
			out.add(new Part(0, 0, 0, 16, n.equals("snow")
					? 2 * Integer.parseInt(s.prop("layers", "1")) : 1, 16, c));
		} else if (n.endsWith("_bed")) {
			out.add(new Part(0, 0, 0, 16, 9, 16,
					s.prop("part", "foot").equals("head") ? 0xFFEDEDED : c));
		} else if (n.endsWith("torch") || n.equals("end_rod") || n.endsWith("candle")) {
			out.add(new Part(7, 0, 7, 9, 10, 9, c));
		} else if (n.endsWith("lantern") && !n.startsWith("sea") && !n.startsWith("jack")) {
			int y = s.prop("hanging", "false").equals("true") ? 1 : 0;
			out.add(new Part(5, y, 5, 11, y + 8, 11, c));
		} else if (n.endsWith("campfire")) {
			out.add(new Part(0, 0, 0, 16, 7, 16, c));
		} else if (n.equals("dirt_path") || n.equals("farmland")) {
			out.add(new Part(0, 0, 0, 16, 15, 16, c));
		} else if (n.equals("water") || n.equals("lava")) {
			out.add(new Part(0, 0, 0, 16, 14, 16, c));
		} else if (n.equals("chain")) {
			out.add(new Part(7, 0, 7, 9, 16, 9, c));
		} else if (n.equals("chest") || n.equals("trapped_chest") || n.equals("cactus")) {
			out.add(new Part(1, 0, 1, 15, n.equals("cactus") ? 16 : 14, 15, c));
		} else if (n.equals("sugar_cane") || n.equals("bamboo")) {
			for (int[] at : new int[][] {{3, 3}, {11, 4}, {7, 8}, {3, 12}, {12, 12}}) {
				out.add(new Part(at[0], 0, at[1], at[0] + 2, 16, at[1] + 2, c));
			}
		} else if (n.equals("wheat") || n.equals("carrots") || n.equals("potatoes")
				|| n.equals("beetroots")) {
			int h = 3 + Math.min(11, 2 * Integer.parseInt(s.prop("age", "7")));
			for (int x = 2; x < 16; x += 4) {
				for (int z = 2; z < 16; z += 4) {
					out.add(new Part(x, 0, z, x + 1, h, z + 1, c));
				}
			}
		} else if (plant(n)) {
			out.add(new Part(7, 0, 7, 9, 7, 9, 0xFF4F8030));
			out.add(new Part(5, 7, 5, 11, 11, 11, c));
		} else {
			out.add(new Part(0, 0, 0, 16, 16, 16, c));
		}
		return out;
	}

	private static boolean plant(String n) {
		return n.endsWith("sapling") || n.endsWith("_tulip") || n.contains("grass") && !n.endsWith("block")
				|| n.equals("fern") || n.equals("large_fern") || n.endsWith("_bush") || n.endsWith("flower")
				|| n.startsWith("potted_") || n.equals("flower_pot") || n.endsWith("orchid")
				|| List.of("dandelion", "poppy", "azure_bluet", "oxeye_daisy", "allium", "lilac", "peony",
						"lily_of_the_valley", "wither_rose", "red_mushroom", "brown_mushroom", "vine",
						"kelp").contains(n);
	}

	private static boolean joined(State s, String side) {
		String v = s.prop(side, "false");
		return !v.equals("false") && !v.equals("none");
	}

	/** The slice of the cell, {@code deep} sixteenths thick, against one side. */
	private static Part half(String side, int y0, int y1, int deep, int c) {
		return switch (side) {
			case "south" -> new Part(0, y0, 16 - deep, 16, y1, 16, c);
			case "west" -> new Part(0, y0, 0, deep, y1, 16, c);
			case "east" -> new Part(16 - deep, y0, 0, 16, y1, 16, c);
			default -> new Part(0, y0, 0, 16, y1, deep, c);
		};
	}

	static String opposite(String side) {
		return switch (side) {
			case "north" -> "south";
			case "south" -> "north";
			case "west" -> "east";
			default -> "west";
		};
	}

	private static String turned(String side, boolean left) {
		String right = switch (side) {
			case "north" -> "east";
			case "east" -> "south";
			case "south" -> "west";
			default -> "north";
		};
		return left ? opposite(right) : right;
	}
}
