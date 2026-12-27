package lockdown.mixin;

import java.util.Collection;
import java.util.List;
import lockdown.Lockdown;
import net.ltxprogrammer.changed.ability.GrabEntityAbility;
import net.ltxprogrammer.changed.ability.IAbstractChangedEntity;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GrabEntityAbility.class, remap = false)
abstract class GrabDescriptionMixin {
    @Inject(method = "getAbilityDescription", at = @At("HEAD"), cancellable = true)
    private void lockdown$describeGrab(IAbstractChangedEntity entity, CallbackInfoReturnable<Collection<Component>> callback) {
        if (Lockdown.isLockdownGrab(entity)) {
            callback.setReturnValue(List.of(Component.m_237113_(
                    "Выпад на один блок. Захваченный выживший теряет деление ХП каждые 5 секунд. Промах замедляет на секунду. Перезарядка: 15 с.")));
        }
    }

    @Inject(method = "getCoolDown", at = @At("HEAD"), cancellable = true)
    private void lockdown$useRoundCooldown(IAbstractChangedEntity entity, CallbackInfoReturnable<Integer> callback) {
        if (Lockdown.isLockdownGrab(entity)) callback.setReturnValue(0);
    }
}
