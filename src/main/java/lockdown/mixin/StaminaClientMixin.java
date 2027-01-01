package lockdown.mixin;

import lockdown.HealthSync;
import lockdown.RunClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.Inject;

@Mixin(value = LocalPlayer.class, remap = false)
abstract class StaminaClientMixin {
    @Inject(method = "m_264082_", at = @At("HEAD"), cancellable = true)
    private void lockdown$denySprintWhileRecovering(CallbackInfoReturnable<Boolean> callback) {
        var status = HealthSync.clientCombat();
        if (HealthSync.clientStamina().maximum() > 0 && !RunClient.held() || HealthSync.clientStamina().locked() || status.crawling() || status.crouched() || status.knockedOut()) {
            callback.setReturnValue(false);
        }
    }
}

