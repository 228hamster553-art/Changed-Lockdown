package lockdown.mixin;

import lockdown.LobbyScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ConnectScreen.class, remap = false)
abstract class ConnectionMenuMixin extends Screen {
    @Shadow @Final private Screen f_95686_;
    @Shadow private Component f_95687_;
    @Shadow private void m_290022_(Button button) {}
    @Unique private Button lockdown$cancel;

    protected ConnectionMenuMixin(Component title) { super(title); }

    @Inject(method = "m_7856_", at = @At("HEAD"), cancellable = true)
    private void lockdown$init(CallbackInfo info) {
        if (!(f_95686_ instanceof LobbyScreen menu)) return;
        if (menu.f_96543_ == 0) menu.m_6575_(f_96541_, f_96543_, f_96544_);
        lockdown$cancel = m_142416_(menu.connectionButton(() -> m_290022_(lockdown$cancel)));
        info.cancel();
    }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$render(GuiGraphics graphics, int x, int y, float tick, CallbackInfo info) {
        if (!(f_95686_ instanceof LobbyScreen menu) || lockdown$cancel == null) return;
        menu.drawConnection(graphics, f_95687_.getString(), lockdown$cancel, x, y, tick);
        info.cancel();
    }
}
