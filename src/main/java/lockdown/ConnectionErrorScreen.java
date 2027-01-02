package lockdown;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

final class ConnectionErrorScreen extends Screen {
    private final Screen previous;
    private final Component reason;
    private int scroll, limit;

    ConnectionErrorScreen(Screen previous, Component title, Component reason) {
        super(title);
        this.previous = previous;
        this.reason = reason;
    }

    @Override protected void m_7856_() {
        var back = m_142416_(MenuFrame.action(MenuFrame.label("gui.back"), false, this::m_7379_));
        MenuFrame.statusActions(this, List.of(back));
    }

    @Override public void m_88315_(GuiGraphics g, int x, int y, float partial) {
        limit = MenuFrame.status(this, g, f_96547_, m_96636_(), List.of(reason), scroll, true, -1);
        super.m_88315_(g, x, y, partial);
    }

    @Override public boolean m_6050_(double x, double y, double amount) {
        scroll = Math.max(0, Math.min(limit, scroll - (int)(amount * 24)));
        return true;
    }

    @Override public void m_7379_() {
        f_96541_.m_91152_(previous == null ? new TitleScreen() : previous);
    }
}
