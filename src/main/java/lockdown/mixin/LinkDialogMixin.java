package lockdown.mixin;

import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ConfirmLinkScreen.class, remap = false)
abstract class LinkDialogMixin {
    @Redirect(method = "m_88315_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;m_280653_(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"))
    private void lockdown$warning(net.minecraft.client.gui.GuiGraphics g, net.minecraft.client.gui.Font font,
                                  net.minecraft.network.chat.Component text, int x, int y, int color) {
        // The link warning is already part of the scrollable message.
    }
}
