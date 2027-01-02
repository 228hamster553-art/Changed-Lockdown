package lockdown.mixin;

import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.TabButton;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TabNavigationBar.class, remap = false)
abstract class TabThemeMixin {
    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$draw(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        if (!ScreenTheme.active()) return;
        for (var child : ((TabNavigationBar)(Object)this).m_6702_()) {
            if (child instanceof TabButton button) {
                ScreenTheme.widget(g, button, -1);
            }
        }
        ci.cancel();
    }
}
