package lockdown.mixin;

import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Screen.class, remap = false)
abstract class VanillaBackgroundMixin {
    @Inject(method = "m_280273_", at = @At("HEAD"), cancellable = true)
    private void lockdown$background(GuiGraphics graphics, CallbackInfo callback) {
        if (ScreenTheme.background((Screen)(Object)this, graphics)) callback.cancel();
    }
}
