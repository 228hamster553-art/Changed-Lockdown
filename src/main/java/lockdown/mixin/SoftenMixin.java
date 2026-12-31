package lockdown.mixin;

import lockdown.HealthSync;
import lockdown.Lockdown;
import net.ltxprogrammer.changed.ability.AbstractAbilityInstance;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.foxyas.changedaddon.ability.SoftenAbilityInstance", remap = false)
abstract class SoftenMixin {
    @Inject(method = "isActivate", at = @At("HEAD"), cancellable = true)
    private void lockdown$useRoundToggle(CallbackInfoReturnable<Boolean> callback) {
        var owner = ((AbstractAbilityInstance) (Object) this).entity.getEntity();
        if (owner instanceof ServerPlayer player && Lockdown.softened(player)
                || owner instanceof LocalPlayer && HealthSync.clientHunter().softened()) {
            callback.setReturnValue(true);
        }
    }
}
