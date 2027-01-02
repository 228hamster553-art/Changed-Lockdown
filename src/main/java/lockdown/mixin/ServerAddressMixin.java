package lockdown.mixin;

import lockdown.MenuFrame;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.DirectJoinServerScreen;
import net.minecraft.client.gui.screens.EditServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {DirectJoinServerScreen.class, EditServerScreen.class}, remap = false)
abstract class ServerAddressMixin extends Screen {
    protected ServerAddressMixin(Component title) { super(title); }

    @Inject(method = "m_7856_", at = @At("TAIL"))
    private void lockdown$init(CallbackInfo ci) {
        var box = MenuFrame.dock(this);
        int fields = 0, buttons = 0;
        for (var child : m_6702_()) {
            if (child instanceof EditBox input) {
                int y = box.top() + 21 + fields * 23;
                MenuFrame.place(input, box.x() + 7, y, box.width() - 14, 18);
                input.m_94167_(MenuFrame.label(fields == 0 && (Object)this instanceof EditServerScreen
                        ? "addServer.enterName" : "addServer.enterIp").getString());
                fields++;
            } else if (child instanceof AbstractWidget button) {
                MenuFrame.nav(box, button, buttons++, 3);
            }
        }
    }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$draw(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        MenuFrame.frame(this, g, f_96547_, m_96636_());
        super.m_88315_(g, x, y, ticks);
        ci.cancel();
    }
}
