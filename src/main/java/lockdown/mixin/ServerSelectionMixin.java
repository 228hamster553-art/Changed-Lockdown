package lockdown.mixin;

import lockdown.MenuFrame;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = JoinMultiplayerScreen.class, remap = false)
abstract class ServerSelectionMixin extends Screen {
    @Shadow protected ServerSelectionList f_99673_;

    protected ServerSelectionMixin(Component title) { super(title); }

    @Inject(method = "m_7856_", at = @At("TAIL"))
    private void lockdown$init(CallbackInfo ci) {
        var dock = MenuFrame.dock(this);
        f_99673_.m_93437_(dock.width() - 10, dock.height(), dock.top() + 22, dock.bottom() - 5);
        f_99673_.m_93507_(dock.x() + 5);
        var buttons = m_6702_().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        for (int i = 0; i < buttons.size(); i++) MenuFrame.nav(dock, buttons.get(i), i, buttons.size());
    }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$draw(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        MenuFrame.frame(this, g, f_96547_, m_96636_());
        f_99673_.m_88315_(g, x, y, ticks);
        super.m_88315_(g, x, y, ticks);
        ci.cancel();
    }
}
