package lockdown.mixin;

import java.util.function.Consumer;
import lockdown.Lockdown;
import net.ltxprogrammer.changed.entity.TransfurContext;
import net.ltxprogrammer.changed.entity.variant.TransfurVariant;
import net.ltxprogrammer.changed.entity.variant.TransfurVariantInstance;
import net.ltxprogrammer.changed.process.ProcessTransfur;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ProcessTransfur.class, remap = false)
abstract class InfectionProgressMixin {
    @Inject(method = "setPlayerTransfurProgress", at = @At("HEAD"), cancellable = true)
    private static void lockdown$noProgress(Player player, float progress, CallbackInfo callback) {
        if (progress > 0 && player instanceof ServerPlayer participant && Lockdown.suppressInfection(participant)) {
            callback.cancel();
        }
    }

    @Inject(method = "setPlayerTransfurVariant(Lnet/minecraft/world/entity/player/Player;Lnet/ltxprogrammer/changed/entity/variant/TransfurVariant;Lnet/ltxprogrammer/changed/entity/TransfurContext;FZLjava/util/function/Consumer;)Lnet/ltxprogrammer/changed/entity/variant/TransfurVariantInstance;",
            at = @At("HEAD"), cancellable = true)
    private static void lockdown$keepAssignedForm(Player player, TransfurVariant<?> form, TransfurContext context,
            float progress, boolean temporary, Consumer<TransfurVariantInstance<?>> configure,
            CallbackInfoReturnable<TransfurVariantInstance<?>> callback) {
        if (form != null && player instanceof ServerPlayer participant && !Lockdown.allowFormChange(participant)) {
            callback.setReturnValue(null);
        }
    }
}
