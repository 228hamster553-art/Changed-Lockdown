package lockdown.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import lockdown.HealthSync;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemInHandRenderer.class, remap = false)
abstract class RageHandsMixin {
    @Unique private boolean lockdown$tinted;

    @Inject(method = "m_109314_", at = @At("HEAD"))
    private void lockdown$redHands(CallbackInfo ci) {
        lockdown$tinted = HealthSync.rage();
        if (lockdown$tinted) RenderSystem.setShaderColor(1, .2f, .2f, 1);
    }

    @Inject(method = "m_109314_", at = @At("RETURN"))
    private void lockdown$reset(CallbackInfo ci) {
        if (lockdown$tinted) RenderSystem.setShaderColor(1, 1, 1, 1);
    }
}
