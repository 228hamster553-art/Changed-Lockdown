package lockdown.mixin;

import lockdown.DuctCrawl;
import lockdown.Lockdown;
import lockdown.HealthSync;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Player.class, remap = false)
abstract class StumblePoseMixin {
    @Inject(method = "m_6972_", at = @At("RETURN"), cancellable = true)
    private void lockdown$ductDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> callback) {
        var player = (Player) (Object) this;
        if (pose == Pose.SWIMMING && DuctCrawl.canShrink(player)) {
            callback.setReturnValue(EntityDimensions.m_20395_(DuctCrawl.SIZE, DuctCrawl.SIZE));
        }
    }

    @Inject(method = "m_8119_", at = @At("TAIL"))
    private void lockdown$refreshDuctDimensions(CallbackInfo callback) {
        var player = (Player) (Object) this;
        boolean scaled = player.m_20206_() == DuctCrawl.SIZE;
        boolean inDuct = player.m_20089_() == Pose.SWIMMING && DuctCrawl.canShrink(player);
        if (scaled != inDuct) player.m_6210_();
    }

    @Inject(method = "m_7594_", at = @At("HEAD"), cancellable = true)
    private void lockdown$fallWhenExhausted(CallbackInfo callback) {
        Player player = (Player) (Object) this;
        if (player instanceof ServerPlayer server) {
            if (Lockdown.stumbling(server) || Lockdown.crawling(server) || Lockdown.knockedOut(server)) {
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
