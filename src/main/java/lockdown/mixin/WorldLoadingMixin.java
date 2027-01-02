package lockdown.mixin;

import java.util.List;
import lockdown.MenuFrame;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LevelLoadingScreen.class, remap = false)
abstract class WorldLoadingMixin extends Screen {
    @Shadow @Final private StoringChunkProgressListener f_96138_;

    protected WorldLoadingMixin(Component title) { super(title); }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$draw(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        int percent = Math.max(0, Math.min(100, f_96138_.m_9674_()));
        MenuFrame.status(this, g, f_96547_, MenuFrame.label("lockdown.menu.loading"),
                List.of(Component.m_237113_(percent + "%")), 0, false, percent / 100f);
        ci.cancel();
    }
}
