package ifybi.mod.ui;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The prebuilt towns {@code /ifybi debug stamp <template> [tier]} places
 * ([docs/07-testing.md], "Debug commands"): "places a whole prebuilt town from a
 * template at the player's position, with its Charter, Plots, signs, and
 * containers".
 *
 * <p>Templates are {@code .snbt} files inside the mod's own jar, under
 * {@code data/ifybi/structure/}, and are parsed straight into a
 * {@link StructureTemplate} rather than being registered with the server's
 * template manager. That keeps them out of the datapack namespace — nothing a
 * player can {@code /place} by accident — and means the debug command works on
 * any world without a datapack being installed first.
 *
 * <p>This class only puts blocks in the world. Turning those blocks into a Town
 * — the Charter, the Plots, the certifications at the template's recorded
 * grades — is {@link TownAccess#stamp}'s job, because it is world state.
 */
public final class Templates {

	private static final Logger LOGGER = LoggerFactory.getLogger("ifybi/templates");

	/** Where a template lives inside the jar. */
	private static final String PATH = "/data/ifybi/structure/%s.snbt";

	/**
	 * What {@code stamp} will accept; also the command's completions.
	 *
	 * <p>{@code rated-01} to {@code rated-10} are M4's ten towns of varied
	 * quality (tools/templates/make-rated.py): the same Hamlet ten times over,
	 * differing only in the qualities the beauty rubric names, for the exit's
	 * blind ranking (docs/05-roadmap.md, "M4").
	 *
	 * <p>{@code ballfield} is scenery rather than a town: it has no lectern, so
	 * stamping it founds nothing (docs/specs/ballfield-tourism.md, written by
	 * tools/templates/make-ballfield.py).
	 */
	public static final List<String> NAMES = Stream.concat(
			Stream.of("hamlet", "hamlet-farm", "village", "mine", "ballfield"),
			IntStream.rangeClosed(1, 10).mapToObj(n -> String.format("rated-%02d", n)))
			.toList();

	private Templates() {
	}

	/** Reads and parses a template from the mod's resources. */
	public static Optional<StructureTemplate> load(ServerLevel level, String name) {
		if (!NAMES.contains(name)) {
			return Optional.empty();
		}

		String resource = String.format(PATH, name);

		try (InputStream in = Templates.class.getResourceAsStream(resource)) {
			if (in == null) {
				LOGGER.error("no template at {}", resource);
				return Optional.empty();
			}

			String snbt = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			CompoundTag tag = NbtUtils.snbtToStructure(snbt);

			HolderGetter<Block> blocks = level.registryAccess().lookupOrThrow(Registries.BLOCK);
			StructureTemplate template = new StructureTemplate();
			template.load(blocks, tag);

			return Optional.of(template);
		} catch (IOException | RuntimeException e) {
			LOGGER.error("cannot read {}: {}", resource, e.toString());
			return Optional.empty();
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			LOGGER.error("{} is not valid SNBT: {}", resource, e.getMessage());
			return Optional.empty();
		}
	}

	/**
	 * Places a loaded template with its north-west corner at {@code origin}.
	 *
	 * @return the template's size, so a caller can report what it covered
	 */
	public static boolean place(ServerLevel level, BlockPos origin, StructureTemplate template) {
		StructurePlaceSettings settings = new StructurePlaceSettings()
				.setRotation(Rotation.NONE)
				.setIgnoreEntities(false);

		return template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_ALL);
	}

	/** Load and place in one call, which is what the debug command wants. */
	public static Optional<StructureTemplate> stamp(ServerLevel level, BlockPos origin, String name) {
		Optional<StructureTemplate> template = load(level, name);
		template.ifPresent(t -> place(level, origin, t));
		return template;
	}
}
