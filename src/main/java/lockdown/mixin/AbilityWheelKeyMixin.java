package lockdown.mixin;

import lockdown.HealthSync;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.ltxprogrammer.changed.init.ChangedKeyMappings$1", remap = false)
abstract class AbilityWheelKeyMixin {
    @Inject(method = "m_7249_(Z)V", at = @At("HEAD"), cancellable = true)
    private void lockdown$disableHunterWheel(boolean down, CallbackInfo callback) {
        var profile = HealthSync.clientProfile();
        if (down && profile.enabled() && profile.team().equals("Образец")) callback.cancel();
    }
}
