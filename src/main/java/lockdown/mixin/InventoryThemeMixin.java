package lockdown.mixin;

import lockdown.MenuFrame;
import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = InventoryScreen.class, remap = false)
abstract class InventoryThemeMixin extends Screen {
    protected InventoryThemeMixin(Component title) { super(title); }

    @Inject(method = "m_280003_", at = @At("HEAD"), cancellable = true)
    private void lockdown$labels(GuiGraphics g, int x, int y, CallbackInfo ci) {
        if (!ScreenTheme.active()) return;
        MenuFrame.text(g, f_96547_, MenuFrame.label("container.crafting"), 97, 7, 73, 0xffe6ebef);
        ci.cancel();
    }
}
