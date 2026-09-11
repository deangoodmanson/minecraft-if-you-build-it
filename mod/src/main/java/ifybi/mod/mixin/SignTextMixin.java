package ifybi.mod.mixin;

import ifybi.mod.world.PlotSigns;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.FilteredText;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Plot signs are validated the moment the player finishes writing one
 * ({@code docs/mechanics/02-towns-and-plots.md}: "Sign text is validated on
 * placement").
 *
 * <p><b>What vanilla does.</b> Closing the sign screen sends
 * {@code ServerboundSignUpdatePacket};
 * {@code ServerGamePacketListenerImpl#updateSignText} checks the editor and the
 * distance and then calls {@code SignBlockEntity#updateSignText}, which writes
 * the four lines and marks the block entity changed. Nothing else in the chain
 * is public, and nothing announces it.
 *
 * <p><b>What this does.</b> After the text is written, hands the sign to
 * {@link PlotSigns}, which either marks a Plot, moves the Treasury, the Granary
 * or the Notice Board, or clears the sign and tells the player in one line why
 * it was refused.
 *
 * <p><b>Why not the Fabric API.</b> There is no sign-edit event in the Fabric
 * API at 0.136.1; {@code UseBlockCallback} fires when a sign is <em>clicked</em>,
 * which is after it already reads {@code [House]}, and polling block entities
 * for changed text would be both slower and wrong.
 *
 * <p><b>What breaks without it.</b> Nothing marks a Plot. A player who writes
 * {@code [House]} would get a sign that looks marked, no Plot, no inspection,
 * and no reason given — which is exactly the failure mode
 * {@code docs/mechanics/01} principle 6 forbids.
 */
@Mixin(SignBlockEntity.class)
public abstract class SignTextMixin {

	@Inject(method = "updateSignText", at = @At("TAIL"))
	private void ifybi$validatePlotSign(Player player, boolean front,
			List<FilteredText> lines, CallbackInfo ci) {
		SignBlockEntity sign = (SignBlockEntity) (Object) this;
		if (!front || !(sign.getLevel() instanceof ServerLevel level)) {
			return;
		}
		PlotSigns.onSignEdited(level, sign.getBlockPos(), sign, player);
	}
}
