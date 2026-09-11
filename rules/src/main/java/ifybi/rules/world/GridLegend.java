package ifybi.rules.world;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The characters a {@link GridSnapshot} understands (docs/07-testing.md,
 * "Layer 1: rules"). A legend is a value: {@link #with(char, Block)} returns a
 * new one, so a test can add a block type in one line without disturbing the
 * shipped characters.
 */
public final class GridLegend {

    /** The shipped legend. Every Layer 1 test starts here. */
    public static final GridLegend DEFAULT = shipped();

    private final Map<Character, Block> blocks;
    private final Map<Character, List<String>> signLines;
    private final Map<Character, String> entityKinds;

    private GridLegend(Map<Character, Block> blocks, Map<Character, List<String>> signLines,
                       Map<Character, String> entityKinds) {
        this.blocks = Map.copyOf(blocks);
        this.signLines = Map.copyOf(signLines);
        this.entityKinds = Map.copyOf(entityKinds);
    }

    public GridLegend with(char c, Block block) {
        Map<Character, Block> m = new LinkedHashMap<>(blocks);
        m.put(c, block);
        return new GridLegend(m, signLines, entityKinds);
    }

    /**
     * A character that stands an {@link EntitySpot} in a cell: a painting, an item
     * frame, or one of the animals a yard counts. The cell itself is air unless
     * the character also names a block, so {@code "..s.."} is a sheep standing in
     * a field (docs/mechanics/03-structures.md, "The work area"; M1b).
     */
    public GridLegend withEntity(char c, String kind) {
        Map<Character, Block> m = new LinkedHashMap<>(blocks);
        m.putIfAbsent(c, Block.air());
        Map<Character, String> e = new LinkedHashMap<>(entityKinds);
        e.put(c, kind);
        return new GridLegend(m, signLines, e);
    }

    /** The entity kind this character stands, or null. */
    public String entityKind(char c) {
        return entityKinds.get(c);
    }

    public boolean hasEntity(char c) {
        return entityKinds.containsKey(c);
    }

    /** The four lines a sign character carries; the default is a {@code [House]} sign. */
    public GridLegend withSign(char c, String... lines) {
        Map<Character, Block> m = new LinkedHashMap<>(blocks);
        m.putIfAbsent(c, Block.sign("minecraft:oak_sign"));
        Map<Character, List<String>> s = new LinkedHashMap<>(signLines);
        s.put(c, List.of(lines));
        return new GridLegend(m, s, entityKinds);
    }

    public Block block(char c) {
        Block b = blocks.get(c);
        if (b == null) {
            throw new IllegalArgumentException("no block in the grid legend for '" + c + "'");
        }
        return b;
    }

    public boolean has(char c) {
        return blocks.containsKey(c);
    }

    public List<String> lines(char c) {
        return signLines.getOrDefault(c, List.of(Sign.HOUSE, "", "", ""));
    }

    /** The character air is written as; {@link GridSnapshot#withoutDoor()} writes it. */
    public char air() {
        return '.';
    }

    private static GridLegend shipped() {
        Map<Character, Block> m = new HashMap<>();
        m.put(' ', Block.air());
        m.put('.', Block.air());
        m.put('*', Block.plant("minecraft:short_grass"));

        m.put('#', Block.solid("minecraft:stone_bricks"));
        m.put('X', Block.solid("minecraft:cobblestone"));
        m.put('Y', Block.solid("minecraft:oak_planks"));
        m.put('Q', Block.solid("minecraft:bricks"));
        m.put('N', Block.solid("minecraft:sandstone"));
        m.put('M', Block.solid("minecraft:mud_bricks"));
        m.put('Z', Block.solid("minecraft:grass_block"));
        m.put(',', Block.solid("minecraft:dirt"));

        m.put('O', Block.glass("minecraft:glass"));
        m.put('P', Block.builder("minecraft:glass_pane").barrier(true).transparent(true).build());
        m.put('I', Block.builder("minecraft:iron_bars").barrier(true).transparent(true).build());
        m.put('F', Block.barrier("minecraft:oak_fence"));
        m.put('W', Block.barrier("minecraft:cobblestone_wall"));
        m.put('G', Block.gate("minecraft:oak_fence_gate", false));
        m.put('g', Block.gate("minecraft:oak_fence_gate", true));
        m.put('D', Block.door("minecraft:oak_door", false));
        m.put('d', Block.door("minecraft:oak_door", true));
        m.put('T', Block.trapdoor("minecraft:oak_trapdoor", false));
        m.put('t', Block.trapdoor("minecraft:oak_trapdoor", true));

        m.put('B', Block.bed("minecraft:red_bed", false));
        m.put('b', Block.bed("minecraft:red_bed", true));
        m.put('S', Block.sign("minecraft:oak_sign"));
        m.put('H', Block.ladder("minecraft:ladder"));
        m.put('~', Block.water("minecraft:water"));
        m.put('!', Block.lava("minecraft:lava"));
        m.put('^', Block.leaves("minecraft:oak_leaves"));

        m.put('=', Block.halfStep("minecraft:stone_brick_slab"));
        m.put('/', Block.halfStep("minecraft:stone_brick_stairs"));
        m.put('+', Block.halfStep("minecraft:oak_slab"));
        m.put(':', Block.solid("minecraft:gravel"));
        m.put(';', Block.solid("minecraft:dirt_path"));

        m.put('C', Block.furnishing("minecraft:crafting_table", Block.CRAFTING));
        m.put('U', Block.furnishing("minecraft:furnace", Block.FURNACE));
        m.put('E', Block.furnishing("minecraft:chest", Block.CHEST));
        m.put('K', Block.furnishing("minecraft:bookshelf", Block.BOOKSHELF));
        m.put('V', Block.softFurnishing("minecraft:flower_pot", Block.FLOWER_POT));
        m.put('L', Block.builder("minecraft:lantern").passable(true).lightSource(true)
                .furnishing(Block.LANTERN).build());
        m.put('_', Block.softFurnishing("minecraft:white_carpet", Block.CARPET));
        m.put('J', Block.softFurnishing("minecraft:white_banner", Block.BANNER));

        // The work areas of 03: a forest, a field, and a pit.
        m.put('x', Block.log("minecraft:oak_log"));
        m.put('f', Block.farmland("minecraft:farmland", true));
        m.put('q', Block.crop("minecraft:wheat"));
        m.put('R', Block.stone("minecraft:stone"));
        m.put('w', Block.furnishing("minecraft:white_wool", Block.WOOL));

        // Entities (M1b). A painting is not a block, so 'A' stands one in the air
        // beside the wall it hangs on rather than in the wall itself.
        Map<Character, String> e = new LinkedHashMap<>();
        e.put('A', EntitySpot.PAINTING);
        e.put('a', EntitySpot.ITEM_FRAME);
        e.put('n', EntitySpot.ARMOR_STAND);
        e.put('c', EntitySpot.COW);
        e.put('p', EntitySpot.PIG);
        e.put('k', EntitySpot.CHICKEN);
        e.put('r', EntitySpot.RABBIT);
        e.put('s', EntitySpot.SHEEP);
        for (Character c : e.keySet()) {
            m.putIfAbsent(c, Block.air());
        }

        return new GridLegend(m, Map.of(), e);
    }
}
