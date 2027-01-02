package lockdown.mixin;

import java.util.ArrayList;
import java.util.List;
import lockdown.LobbyClient;
import lockdown.MenuFrame;
import lockdown.ScreenTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PauseScreen.class, remap = false)
abstract class PauseLayoutMixin extends Screen {
    @Shadow @Final private boolean f_96306_;
    @Unique private boolean lockdown$more;
    @Unique private final List<AbstractWidget> lockdown$primary = new ArrayList<>();
    @Unique private final List<AbstractWidget> lockdown$secondary = new ArrayList<>();

    protected PauseLayoutMixin(Component title) { super(title); }

    @Inject(method = "m_7856_", at = @At("TAIL"))
    private void lockdown$init(CallbackInfo ci) {
        if (!f_96306_) return;
        lockdown$primary.clear();
        lockdown$secondary.clear();
        AbstractWidget disconnect = null;
        for (var child : List.copyOf(m_6702_())) {
            if (child instanceof net.minecraft.client.gui.components.StringWidget label) {
                label.f_93624_ = false;
                continue;
            }
            if (!(child instanceof Button button)) continue;
            var text = button.m_6035_();
            if (text.equals(MenuFrame.label("menu.returnToGame"))) {
                button.m_93666_(MenuFrame.label("lockdown.menu.continue"));
                lockdown$primary.add(button);
            } else if (text.equals(MenuFrame.label("menu.options"))) {
                lockdown$primary.add(button);
            }
            else if (text.equals(MenuFrame.label("menu.returnToMenu")) || text.equals(MenuFrame.label("menu.disconnect")))
                disconnect = button;
            else if (text.getString().isBlank()) {
                var action = m_142416_(MenuFrame.action(MenuFrame.label("lockdown.menu.changed"), false, button::m_5691_));
                button.f_93624_ = false;
                lockdown$secondary.add(action);
            } else lockdown$secondary.add(button);
        }
        if (LobbyClient.building()) lockdown$secondary.add(m_142416_(MenuFrame.action(
                MenuFrame.label("lockdown.menu.lobby"), false, LobbyClient::leaveEditor)));
        lockdown$primary.add(m_142416_(MenuFrame.action(MenuFrame.label("lockdown.menu.more"), false,
                () -> lockdown$page(true))));
        if (disconnect != null) lockdown$primary.add(disconnect);
        lockdown$secondary.add(m_142416_(MenuFrame.action(MenuFrame.label("gui.back"), false,
                () -> lockdown$page(false))));
        lockdown$page(lockdown$more);
    }

    @Unique private void lockdown$page(boolean more) {
        lockdown$more = more;
        m_7522_(null);
        var dock = MenuFrame.dock(this);
        int step = Math.min(21, (dock.height() - 4) / lockdown$secondary.size());
        int top = dock.bottom() - lockdown$primary.size() * 21;
        int width = Math.max(dock.menuWidth(), f_96547_.m_92895_(MenuFrame.label("menu.returnToMenu").getString()) + 15);
        for (int i = 0; i < lockdown$primary.size(); i++) {
            var button = lockdown$primary.get(i);
            button.f_93624_ = !more;
            MenuFrame.place(button, dock.left(), top + i * 21, width, 18);
        }
        for (int i = 0; i < lockdown$secondary.size(); i++) {
            var button = lockdown$secondary.get(i);
            button.f_93624_ = more;
            if (i == lockdown$secondary.size() - 1) MenuFrame.place(button, dock.left(), dock.bottom() - 21, width, 18);
            else MenuFrame.place(button, dock.left() + width + 15, dock.bottom() - (lockdown$secondary.size() - 1 - i) * step,
                    Math.min(260, dock.right() - dock.left() - width - 15), Math.min(18, step - 2));
        }
    }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$draw(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        if (!f_96306_) return;
        ScreenTheme.background(this, g);
        var box = MenuFrame.dock(this);
        MenuFrame.brand(g, f_96547_, box.left(), Math.max(34, f_96544_ - 205));
        super.m_88315_(g, x, y, ticks);
        ci.cancel();
    }

    @Override public boolean m_7933_(int key, int scan, int mods) {
        if (key == 256 && lockdown$more) {
            lockdown$page(false);
            return true;
        }
        return super.m_7933_(key, scan, mods);
    }
}
