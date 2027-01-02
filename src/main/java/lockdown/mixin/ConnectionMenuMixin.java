package lockdown.mixin;

import java.util.List;
import lockdown.MenuFrame;
import lockdown.LobbyScreen;
import org.spongepowered.asm.mixin.Final;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ConnectScreen.class, remap = false)
abstract class ConnectionMenuMixin extends Screen {
    @Shadow private Component f_95687_;
    @Shadow @Final private Screen f_95686_;

    protected ConnectionMenuMixin(Component title) { super(title); }

    @Inject(method = "m_7856_", at = @At("TAIL"))
    private void lockdown$init(CallbackInfo ci) {
        MenuFrame.statusActions(this, m_6702_().stream().filter(Button.class::isInstance).map(Button.class::cast).toList());
    }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$render(GuiGraphics graphics, int x, int y, float tick, CallbackInfo ci) {
        var cancel = m_6702_().stream().filter(Button.class::isInstance).map(Button.class::cast).findFirst();
        if (f_95686_ instanceof LobbyScreen lobby && cancel.isPresent()) {
            lobby.connecting(graphics, f_95687_, cancel.get(), f_96543_, f_96544_);
        } else MenuFrame.status(this, graphics, f_96547_, MenuFrame.label("lockdown.menu.connect"),
                List.of(f_95687_), 0, true, -1);
        super.m_88315_(graphics, x, y, tick);
        ci.cancel();
    }
}
