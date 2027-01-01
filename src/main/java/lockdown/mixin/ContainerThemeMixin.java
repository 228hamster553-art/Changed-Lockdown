package lockdown.mixin;

import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = AbstractContainerScreen.class, remap = false)
abstract class ContainerThemeMixin {
    @Shadow protected abstract void m_7286_(GuiGraphics graphics, float partialTick, int mouseX, int mouseY);

    @Redirect(method = "m_88315_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;m_7286_(Lnet/minecraft/client/gui/GuiGraphics;FII)V"))
    private void lockdown$panel(AbstractContainerScreen<?> screen, GuiGraphics g, float tick, int x, int y) {
        boolean themed = ScreenTheme.active();
        if (themed) g.m_280246_(.69f, .74f, .78f, .95f);
        try {
            m_7286_(g, tick, x, y);
        } finally {
            if (themed) g.m_280246_(1, 1, 1, 1);
        }
    }
}
