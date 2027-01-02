package lockdown.mixin;

import java.util.List;
import lockdown.MenuFrame;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {ReceivingLevelScreen.class, GenericDirtMessageScreen.class}, remap = false)
abstract class LoadingMenuMixin extends Screen {
    protected LoadingMenuMixin(Component title) { super(title); }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$draw(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        var title = (Object)this instanceof ReceivingLevelScreen ? MenuFrame.label("multiplayer.downloadingTerrain") : m_96636_();
        MenuFrame.status(this, g, f_96547_, title, List.of(), 0, false, -1);
        ci.cancel();
    }
}
