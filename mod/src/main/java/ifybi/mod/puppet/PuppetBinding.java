package ifybi.mod.puppet;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/**
 * What the mod remembers about one Puppet: the bed and the workstation it is
 * bound to, the profession it must keep, and whether it is a child.
 *
 * <p>M0 spike ({@code docs/m0/puppet-control.md}). In the shipped mod this is
 * the Resident record's housing and job fields
 * ({@code docs/mechanics/06-residents-and-jobs.md}); here it is attached to the
 * villager itself so the spike can prove that the mod's own record survives a
 * save and a load without a saved-data spike underneath it.
 *
 * <p>All fields are optional because a partner has no workstation and a child
 * has neither a workstation nor a profession.
 */
public record PuppetBinding(
		Optional<BlockPos> bed,
		Optional<BlockPos> workstation,
		Optional<ResourceLocation> profession,
		boolean child) {

	public static final Codec<PuppetBinding> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BlockPos.CODEC.optionalFieldOf("bed").forGetter(PuppetBinding::bed),
			BlockPos.CODEC.optionalFieldOf("workstation").forGetter(PuppetBinding::workstation),
			ResourceLocation.CODEC.optionalFieldOf("profession").forGetter(PuppetBinding::profession),
			Codec.BOOL.fieldOf("child").forGetter(PuppetBinding::child))
			.apply(instance, PuppetBinding::new));
}
