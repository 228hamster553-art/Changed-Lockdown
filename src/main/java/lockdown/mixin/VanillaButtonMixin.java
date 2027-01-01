package lockdown.mixin;

import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractButton.class, remap = false)
abstract class VanillaButtonMixin {
    @Inject(method = "m_87963_", at = @At("HEAD"), cancellable = true)
    private void lockdown$button(GuiGraphics graphics, int x, int y, float tick, CallbackInfo callback) {
        if (!ScreenTheme.active()) return;
        ScreenTheme.widget(graphics, (AbstractButton)(Object)this, -1);
        callback.cancel();
    }
}
