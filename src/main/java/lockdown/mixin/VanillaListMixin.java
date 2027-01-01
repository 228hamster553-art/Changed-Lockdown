package lockdown.mixin;

import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractSelectionList.class, remap = false)
abstract class VanillaListMixin {
    @Shadow protected int f_93390_, f_93391_, f_93392_, f_93393_;
    @Shadow private boolean f_93401_, f_93402_;

    @org.spongepowered.asm.mixin.Unique private boolean lockdown$background, lockdown$edges;

    @Inject(method = "m_88315_", at = @At("HEAD"))
    private void lockdown$background(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        lockdown$background = f_93401_;
        lockdown$edges = f_93402_;
        if (!ScreenTheme.active()) return;
        if (f_93401_) ScreenTheme.panel(g, f_93393_, f_93390_, f_93392_, f_93391_, false);
        f_93401_ = false;
        f_93402_ = false;
    }

    @Inject(method = "m_88315_", at = @At("RETURN"))
    private void lockdown$restore(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        f_93401_ = lockdown$background;
        f_93402_ = lockdown$edges;
    }

    @Inject(method = "m_240140_", at = @At("HEAD"), cancellable = true)
    private void lockdown$selection(GuiGraphics g, int y, int width, int height, int outer, int inner, CallbackInfo ci) {
        if (!ScreenTheme.active()) return;
        int x = (f_93393_ + f_93392_ - width) / 2;
        ScreenTheme.panel(g, x, y, x + width, y + height, true);
        ci.cancel();
    }
}
