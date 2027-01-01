package lockdown.mixin;

import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractSliderButton.class, remap = false)
abstract class VanillaSliderMixin {
    @Shadow protected double f_93577_;

    @Inject(method = "m_87963_", at = @At("HEAD"), cancellable = true)
    private void lockdown$slider(GuiGraphics graphics, int x, int y, float tick, CallbackInfo callback) {
        if (!ScreenTheme.active()) return;
        ScreenTheme.widget(graphics, (AbstractSliderButton)(Object)this, f_93577_);
        callback.cancel();
    }
}
