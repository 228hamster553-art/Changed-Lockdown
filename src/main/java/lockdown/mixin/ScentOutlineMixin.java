package lockdown.mixin;

import lockdown.HealthSync;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Minecraft.class, remap = false)
abstract class ScentOutlineMixin {
    @Inject(method = "m_91314_", at = @At("HEAD"), cancellable = true)
    private void lockdown$highlightScentTargets(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (HealthSync.personallyHighlighted(entity.m_20148_())) callback.setReturnValue(true);
    }
}
