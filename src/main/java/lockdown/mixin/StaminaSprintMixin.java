package lockdown.mixin;

import lockdown.Lockdown;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LivingEntity.class, remap = false)
abstract class StaminaSprintMixin {
    @Inject(method = "m_6858_", at = @At("HEAD"), cancellable = true)
    private void lockdown$denySprintWhileRecovering(boolean sprinting, CallbackInfo callback) {
        if (sprinting && (Object) this instanceof ServerPlayer player && Lockdown.sprintLocked(player)) {
            callback.cancel();
        }
    }
}
