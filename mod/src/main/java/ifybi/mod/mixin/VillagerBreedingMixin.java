package ifybi.mod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import ifybi.mod.puppet.Puppets;
import net.minecraft.world.entity.npc.Villager;

/**
 * Breeding is off for Puppets
 * ({@code docs/mechanics/06-residents-and-jobs.md}: "Population comes from
 * arrivals, not beds").
 *
 * <p><b>What vanilla does.</b> {@code Villager#canBreed()} is true whenever the
 * villager's food level plus the food in its inventory reaches 12, which a
 * Farmer Puppet working a field reaches within a day. It is read in exactly two
 * places, both in the IDLE behaviour package: {@code InteractWith.of(VILLAGER,
 * 8, AgeableMob::canBreed, AgeableMob::canBreed, BREED_TARGET, ...)}, which
 * picks the partner, and {@code VillagerMakeLove#isBreedingPossible}, which
 * does the deed. Both predicates run on the pair, so one false answer is enough.
 *
 * <p><b>What this does.</b> Returns false for tagged villagers. A Puppet is
 * neither a breeder nor a breeding target, and two untagged villagers standing
 * next to a Puppet breed exactly as they always did.
 *
 * <p><b>Why not the Fabric API.</b> There is no breeding event for villagers;
 * {@code ServerEntityEvents} covers spawning, not the brain's mating behaviour.
 * Starving the Puppet instead is not an option, because a Farmer Puppet is
 * supposed to harvest and eat.
 *
 * <p><b>What breaks without it.</b> Requirement 4 of the spike: a town's Puppets
 * would breed, the babies would take the Household's spare beds, and population
 * would stop being the mod's decision.
 */
@Mixin(Villager.class)
public abstract class VillagerBreedingMixin {
	@Inject(method = "canBreed", at = @At("HEAD"), cancellable = true)
	private void ifybi$noPuppetBreeding(CallbackInfoReturnable<Boolean> cir) {
		if (Puppets.isPuppet((Villager) (Object) this)) {
			cir.setReturnValue(false);
		}
	}
}
