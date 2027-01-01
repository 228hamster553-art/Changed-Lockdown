package lockdown.mixin;

import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = GuiGraphics.class, remap = false)
abstract class SettingsScissorMixin {
    @ModifyVariable(method = "m_280588_", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int lockdown$left(int x) {
        var pane = ScreenTheme.pane();
        return pane == null ? x : pane.left(x);
    }

    @ModifyVariable(method = "m_280588_", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int lockdown$top(int y) {
        var pane = ScreenTheme.pane();
        return pane == null ? y : pane.top(y);
    }

    @ModifyVariable(method = "m_280588_", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private int lockdown$right(int x) {
        var pane = ScreenTheme.pane();
        return pane == null ? x : pane.right(x);
    }

    @ModifyVariable(method = "m_280588_", at = @At("HEAD"), argsOnly = true, ordinal = 3)
    private int lockdown$bottom(int y) {
        var pane = ScreenTheme.pane();
        return pane == null ? y : pane.bottom(y);
    }
}
