package lockdown.mixin;

import lockdown.Lockdown;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Player.class, remap = false)
abstract class PlayerJumpMixin {
    @Inject(method = "m_6135_", at = @At("HEAD"), cancellable = true)
    private void lockdown$spendJumpStamina(CallbackInfo callback) {
        if ((Object) this instanceof ServerPlayer player && !Lockdown.spendJump(player)) callback.cancel();
    }
}
