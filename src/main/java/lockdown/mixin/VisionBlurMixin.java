package lockdown.mixin;

import lockdown.ConcussionBlur;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GameRenderer.class, remap = false)
abstract class VisionBlurMixin {
    @Inject(method = "m_109093_", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;m_83947_(Z)V"))
    private void lockdown$blurWorld(float partialTick, long frameTime, boolean renderWorld, CallbackInfo ci) {
        ConcussionBlur.render(partialTick);
    }
}
