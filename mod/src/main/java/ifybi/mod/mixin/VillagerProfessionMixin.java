package ifybi.mod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import ifybi.mod.puppet.Puppets;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;

/**
 * A Puppet never loses its profession and is never a nitwit
 * ({@code docs/mechanics/06-residents-and-jobs.md}, the Puppets section).
 *
 * <p><b>What vanilla does.</b> {@code ResetProfession}, priority 10 in the
 * villager's CORE behaviour package, runs whenever {@code JOB_SITE} is absent
 * and the villager has 0 trading experience and is level 1 — which every Puppet
 * is, because Puppets never trade. It calls
 * {@code Villager#setVillagerData(..withProfession(NONE))} and rebuilds the
 * brain, so the Puppet drops its outfit, loses the WORK activity, and is left a
 * professionless villager the mod would have to notice and repair. Any moment
 * the job site memory is missing is enough: the workstation block broken by a
 * player, a chunk edge where {@code ValidateNearbyPoi} cannot see the point of
 * interest, or a competitor scan lost on experience.
 *
 * <p><b>What this does.</b> Refuses, for tagged villagers only, any change of
 * profession <em>to</em> none or nitwit once the mod has given the Puppet a real
 * one. The mod's own calls set a real profession and go through untouched, and
 * untagged villagers are not affected at all.
 *
 * <p><b>Why not the Fabric API.</b> There is no event for a villager's
 * profession changing, and the behaviour that changes it is a lambda built
 * inside {@code ResetProfession.create()} with no injectable shape. One
 * injection on the setter covers {@code ResetProfession},
 * {@code AssignProfessionFromJobSite}, and anything else that would take a
 * Puppet's job away.
 *
 * <p><b>What breaks without it.</b> Requirement 5 of the spike: Puppets would
 * lose their profession the first time their workstation went out of sight.
 */
@Mixin(Villager.class)
public abstract class VillagerProfessionMixin {
	@Inject(method = "setVillagerData", at = @At("HEAD"), cancellable = true)
	private void ifybi$keepPuppetProfession(VillagerData data, CallbackInfo ci) {
		Villager self = (Villager) (Object) this;

		if (!Puppets.isPuppet(self)) {
			return;
		}

		Holder<VillagerProfession> incoming = data.profession();

		if (!incoming.is(VillagerProfession.NONE) && !incoming.is(VillagerProfession.NITWIT)) {
			return;
		}

		Holder<VillagerProfession> current = self.getVillagerData().profession();

		if (current.is(VillagerProfession.NONE) || current.is(VillagerProfession.NITWIT)) {
			// A partner or a child: nothing to keep.
			return;
		}

		ci.cancel();
	}
}
