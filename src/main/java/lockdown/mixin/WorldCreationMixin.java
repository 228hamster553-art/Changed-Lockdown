package lockdown.mixin;

import lockdown.MenuFrame;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CreateWorldScreen.class, remap = false)
abstract class WorldCreationMixin extends Screen {
    @Shadow private TabNavigationBar f_267490_;
    @Shadow private GridLayout f_267391_;
    @Shadow @Final private TabManager f_267424_;

    protected WorldCreationMixin(Component title) { super(title); }

    @Inject(method = "m_267719_", at = @At("TAIL"))
    private void lockdown$layout(CallbackInfo ci) {
        if (f_267490_ == null || f_267391_ == null) return;
        var box = MenuFrame.dock(this);
        int index = 0;
        for (var child : f_267490_.m_6702_()) {
            if (child instanceof AbstractWidget tab) MenuFrame.nav(box, tab, index++, 5);
        }
        f_267391_.m_264134_(button -> MenuFrame.nav(box, button, indexFor(button), 5));
        f_267424_.m_267817_(new ScreenRectangle(box.x() + 5, box.top() + 18, box.width() - 10, box.height() - 22));
    }

    @org.spongepowered.asm.mixin.Unique private int indexFor(AbstractWidget button) {
        return button.m_6035_().equals(MenuFrame.label("selectWorld.create")) ? 3 : 4;
    }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$draw(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        MenuFrame.frame(this, g, f_96547_, MenuFrame.label("selectWorld.create"));
        super.m_88315_(g, x, y, ticks);
        ci.cancel();
    }
}
