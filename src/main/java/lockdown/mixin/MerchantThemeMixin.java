package lockdown.mixin;

import lockdown.MenuFrame;
import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MerchantScreen.class, remap = false)
abstract class MerchantThemeMixin extends Screen {
    protected MerchantThemeMixin(Component title) { super(title); }

    @Inject(method = "m_280003_", at = @At("HEAD"), cancellable = true)
    private void lockdown$labels(GuiGraphics g, int x, int y, CallbackInfo ci) {
        if (!ScreenTheme.active()) return;
        MenuFrame.text(g, f_96547_, MenuFrame.label("merchant.trades"), 6, 6, 92, 0xffe6ebef);
        MenuFrame.text(g, f_96547_, m_96636_(), 106, 6, 162, 0xffe6ebef);
        MenuFrame.text(g, f_96547_, MenuFrame.label("container.inventory"), 108, 72, 152, 0xffc7d0d5);
        ci.cancel();
    }
}
