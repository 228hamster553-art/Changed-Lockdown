package lockdown.mixin;

import lockdown.Lockdown;
import lockdown.HealthSync;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Player.class, remap = false)
abstract class StumblePoseMixin {
    @Inject(method = "m_7594_", at = @At("HEAD"), cancellable = true)
    private void lockdown$fallWhenExhausted(CallbackInfo callback) {
        Player player = (Player) (Object) this;
        if (player instanceof ServerPlayer server) {
            if (Lockdown.stumbling(server) || Lockdown.crawling(server) || Lockdown.movementLocked(server)) {
                player.m_20124_(Pose.SWIMMING);
                callback.cancel();
            } else if (Lockdown.forcedCrouch(server)) {
                player.m_20124_(Pose.CROUCHING);
                callback.cancel();
            }
        } else if (player.m_9236_().f_46443_ && player instanceof LocalPlayer) {
            var status = HealthSync.clientCombat();
            if (status.crawling() || status.knockedOut() || HealthSync.clientStamina().stumbling()) {
                player.m_20124_(Pose.SWIMMING);
                callback.cancel();
            } else if (status.crouched()) {
                player.m_20124_(Pose.CROUCHING);
                callback.cancel();
            }
        }
    }
}
