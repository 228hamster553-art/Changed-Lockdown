package lockdown.mixin;

import lockdown.Lockdown;
import net.ltxprogrammer.changed.entity.ChangedEntity;
import net.ltxprogrammer.changed.ability.IAbstractChangedEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ChangedEntity.class, remap = false)
abstract class ChangedMeleeMixin {
    @Inject(method = "tryTransfurTarget", at = @At("HEAD"), cancellable = true)
    private void lockdown$melee(Entity target, CallbackInfoReturnable<Boolean> callback) {
        var form = (ChangedEntity) (Object) this;
        if (form.getUnderlyingPlayer() instanceof ServerPlayer hunter && Lockdown.redirectChangedMelee(hunter, target)) {
            callback.setReturnValue(true);
        } else if (form.m_9236_().f_46443_ && target instanceof Player
                && Lockdown.isLockdownGrab(IAbstractChangedEntity.forEntity(form))) {
            callback.setReturnValue(true);
        }
    }
}
