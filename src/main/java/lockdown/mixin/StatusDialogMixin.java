package lockdown.mixin;

import java.util.List;
import lockdown.MenuFrame;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.ErrorScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {ConfirmScreen.class, ErrorScreen.class}, remap = false)
abstract class StatusDialogMixin extends Screen {
    @Unique private int lockdown$scroll, lockdown$limit;

    protected StatusDialogMixin(Component title) { super(title); }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$draw(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        var buttons = m_6702_().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        MenuFrame.statusActions(this, buttons);
        Component message = (Object)this instanceof ConfirmScreen confirm ? confirm.m_142562_()
                : ((ErrorMessageAccessor)this).lockdown$message();
        var details = (Object)this instanceof ConfirmLinkScreen
                ? List.of(message, MenuFrame.label("chat.link.warning")) : List.of(message);
        lockdown$limit = MenuFrame.status(this, g, f_96547_, m_96636_(), details, lockdown$scroll, true, -1);
        super.m_88315_(g, x, y, ticks);
        ci.cancel();
    }

    @Override public boolean m_6050_(double x, double y, double amount) {
        if (lockdown$limit == 0) return super.m_6050_(x, y, amount);
        lockdown$scroll = Math.max(0, Math.min(lockdown$limit, lockdown$scroll - (int)(amount * 24)));
        return true;
    }
}
