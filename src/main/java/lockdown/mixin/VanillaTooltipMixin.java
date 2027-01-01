package lockdown.mixin;

import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TooltipRenderUtil.class, remap = false)
abstract class VanillaTooltipMixin {
    @Inject(method = "m_280205_", at = @At("HEAD"), cancellable = true)
    private static void lockdown$tooltip(GuiGraphics g, int x, int y, int width, int height, int z, CallbackInfo ci) {
        if (!ScreenTheme.active()) return;
        var pose = g.m_280168_();
        pose.m_85836_();
        pose.m_85837_(0, 0, z);
        ScreenTheme.panel(g, x - 4, y - 4, x + width + 4, y + height + 4, true);
        pose.m_85849_();
        ci.cancel();
    }
}
