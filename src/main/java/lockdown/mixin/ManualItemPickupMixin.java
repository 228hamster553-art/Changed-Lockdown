package lockdown.mixin;

import lockdown.RoundHud;
import lockdown.Lockdown;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ItemEntity.class, remap = false)
abstract class ManualItemPickupMixin {
    @Inject(method = "m_6123_", at = @At("HEAD"), cancellable = true)
    private void lockdown$skipTouchPickup(Player player, CallbackInfo info) {
        if (player instanceof ServerPlayer serverPlayer && Lockdown.manualPickup(serverPlayer, (ItemEntity) (Object) this)) info.cancel();
    }

    @Mixin(value = Entity.class, remap = false)
    static abstract class TargetableItem {
        @Inject(method = "m_6087_", at = @At("HEAD"), cancellable = true)
        private void lockdown$targetItems(CallbackInfoReturnable<Boolean> info) {
            if ((Object) this instanceof ItemEntity item && item.m_6084_()
                    && item.m_9236_().f_46443_ && RoundHud.canTargetLoot()) {
                info.setReturnValue(true);
            }
        }
    }
}
