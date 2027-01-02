package lockdown.mixin;

import lockdown.MenuFrame;
import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractContainerScreen.class, remap = false)
abstract class ContainerThemeMixin extends Screen {
    @Shadow protected int f_97726_, f_97727_, f_97735_, f_97736_;
    @Shadow @Final protected AbstractContainerMenu f_97732_;
    @Shadow protected abstract void m_7286_(GuiGraphics graphics, float partialTick, int mouseX, int mouseY);

    protected ContainerThemeMixin(Component title) { super(title); }

    @Redirect(method = "m_88315_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;m_7286_(Lnet/minecraft/client/gui/GuiGraphics;FII)V"))
    private void lockdown$panel(AbstractContainerScreen<?> screen, GuiGraphics g, float tick, int mx, int my) {
        if (!ScreenTheme.active()) {
            m_7286_(g, tick, mx, my);
            return;
        }
        int x = f_97735_, y = f_97736_;
        boolean chest = screen instanceof ContainerScreen;
        boolean crafting = screen instanceof CraftingScreen;
        boolean merchant = screen instanceof MerchantScreen;
        boolean inventory = screen instanceof InventoryScreen;
        if (chest || crafting || merchant || inventory) {
            ScreenTheme.panel(g, x, y, x + f_97726_, y + f_97727_, false);
            if (inventory) {
                g.m_280509_(x + 25, y + 6, x + 77, y + 77, 0xff101518);
                InventoryScreen.m_274545_(g, x + 51, y + 75, 30, x + 51 - mx, y + 35 - my, f_96541_.f_91074_);
            } else if (crafting) {
                MenuFrame.text(g, f_96547_, Component.m_237113_("→"), x + 91, y + 37, 18, 0xffd0dade);
            } else if (merchant) {
                ScreenTheme.panel(g, x + 4, y + 16, x + 100, y + f_97727_ - 5, false);
                MenuFrame.text(g, f_96547_, Component.m_237113_("→"), x + 181, y + 40, 18, 0xffd0dade);
            }
        } else {
            g.m_280246_(.46f, .52f, .56f, 1);
            try { m_7286_(g, tick, mx, my); }
            finally { g.m_280246_(1, 1, 1, 1); }
        }
        for (var slot : f_97732_.f_38839_) {
            if (!slot.m_6657_()) continue;
            int sx = x + slot.f_40220_, sy = y + slot.f_40221_;
            ScreenTheme.slot(g, sx, sy, mx >= sx && mx < sx + 16 && my >= sy && my < sy + 16);
        }
    }

    @Inject(method = "m_280003_", at = @At("HEAD"), cancellable = true)
    private void lockdown$labels(GuiGraphics g, int mx, int my, CallbackInfo ci) {
        if (!ScreenTheme.active()) return;
        MenuFrame.text(g, f_96547_, m_96636_(), 8, 6, f_97726_ - 16, 0xffe6ebef);
        MenuFrame.text(g, f_96547_, MenuFrame.label("container.inventory"), 8, f_97727_ - 94, f_97726_ - 16, 0xffc7d0d5);
        ci.cancel();
    }
}
