package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public final class MenuFrame {
    private static final String TITLE = "Changed: Lockdown";
    public static final int GAP = 5;

    public record Dock(int left, int menuWidth, int x, int top, int right, int bottom) {
        public int width() { return right - x; }
        public int height() { return bottom - top; }
        public int step(int rows) { return Math.min(21, Math.max(12, (height() - 10) / Math.max(1, rows))); }
        public int row(int index, int rows) { return top + 5 + index * step(rows); }
    }

    public static Dock dock(Screen screen) {
        if (net.minecraft.client.Minecraft.m_91087_().f_91080_ instanceof LobbyScreen lobby
                && lobby.embedded(screen)) return embedded(screen);
        return dock(screen.f_96543_, screen.f_96544_);
    }

    public static Dock embedded(Screen screen) {
        int nav = Math.min(153, screen.f_96543_ * 2 / 5);
        return new Dock(0, nav, nav + GAP, 0, screen.f_96543_, screen.f_96544_);
    }

    public static Dock dock(int width, int height) {
        int margin = Math.min(22, Math.max(6, width / 30));
        int nav = Math.min(148, Math.max(57, (width - 2 * margin) / 4));
        int top = Math.min(54, Math.max(25, height / 7));
        return new Dock(margin, nav, nav + margin + GAP + 3, top, width - margin, height - margin);
    }

    public static void frame(Screen screen, GuiGraphics g, Font font, Component title) {
        var box = dock(screen);
        ScreenTheme.background(screen, g);
        if (ScreenTheme.pane() == null) brand(g, font, box.left(), box.top());
        text(g, font, title, box.x() + 8, box.top() + 8, box.width() - 16, LobbyScreen.LIGHT);
    }

    public static void brand(GuiGraphics g, Font font, int margin, int height) {
        float size = Math.min(2.4f, Math.min((g.m_280182_() - margin * 2f) / font.m_92895_(TITLE), (height - 8) / 10f));
        var pose = g.m_280168_();
        pose.m_85836_();
        pose.m_252880_(margin, (height - 9 * size) / 2f, 0);
        pose.m_85841_(size, size, 1);
        g.m_280488_(font, TITLE, 0, 0, LobbyScreen.LIGHT);
        pose.m_85849_();
    }

    public static void place(AbstractWidget widget, int x, int y, int width, int height) {
        widget.m_252865_(x);
        widget.m_253211_(y);
        widget.m_93674_(width);
        widget.m_257427_(height);
    }

    public static AbstractWidget action(Component label, boolean selected, Runnable press) {
        var result = new LobbyScreen.FlatButton(0, 0, 20, 18, label.getString(), selected, press);
        result.fit = true;
        return result;
    }

    public static void text(GuiGraphics g, Font font, Component component, int x, int y, int width, int color) {
        float size = Math.min(1, Math.max(1, width) / (float) Math.max(1, font.m_92852_(component)));
        var pose = g.m_280168_();
        pose.m_85836_();
        pose.m_252880_(x, y, 0);
        pose.m_85841_(size, size, 1);
        g.m_280614_(font, component, 0, 0, color, false);
        pose.m_85849_();
    }

    private static Dock statusDock(Screen screen) {
        var box = dock(screen);
        int side = Math.max(box.left(), (screen.f_96543_ - 420) / 2);
        int height = Math.min(155, box.height());
        int top = box.top() + (box.height() - height) / 2;
        return new Dock(box.left(), box.menuWidth(), side, top, screen.f_96543_ - side, top + height);
    }

    public static void statusActions(Screen screen, List<? extends AbstractWidget> actions) {
        Dock box = statusDock(screen);
        int start = box.x() + 8;
        int space = box.width() - 16 + GAP;
        for (int i = 0; i < actions.size(); i++) {
            int x = start + i * space / actions.size();
            int end = start + (i + 1) * space / actions.size() - GAP;
            place(actions.get(i), x, box.bottom() - 24, end - x, 17);
        }
    }

    public static int status(Screen screen, GuiGraphics g, Font font, Component title, List<Component> details,
                             int scroll, boolean actions, float progress) {
        ScreenTheme.background(screen, g);
        var box = statusDock(screen);
        brand(g, font, box.left(), dock(screen).top());
        ScreenTheme.panel(g, box.x(), box.top(), box.right(), box.bottom(), false);
        text(g, font, title, box.x() + 8, box.top() + 8, box.width() - 16, LobbyScreen.LIGHT);
        if (!actions && progress < 0 && details.isEmpty()) return 0;
        int y = box.top() + 24;
        int end = box.bottom() - (actions ? 30 : progress >= 0 ? 20 : 6);
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (var detail : details) lines.addAll(font.m_92923_(detail, box.width() - 18));
        int maxScroll = Math.max(0, lines.size() * 11 - (end - y));
        g.m_280588_(box.x() + 6, y, box.right() - 5, end);
        int baseline = y - Math.min(Math.max(0, scroll), maxScroll);
        for (var line : lines) {
            g.m_280649_(font, line, box.x() + 8, baseline, LobbyScreen.MUTED, false);
            baseline += 11;
        }
        g.m_280618_();
        if (progress >= 0) {
            int track = box.width() - 16;
            int x = box.x() + 8;
            g.m_280509_(x, box.bottom() - 13, x + track, box.bottom() - 8, LobbyScreen.palette().border);
            g.m_280509_(x, box.bottom() - 13, x + Math.round(Math.min(1, progress) * track), box.bottom() - 8,
                    LobbyScreen.palette().accent);
        }
        return maxScroll;
    }

    public static Component label(String key) { return Component.m_237115_(key); }

    public static void nav(Dock dock, AbstractWidget widget, int row, int rows) {
        place(widget, dock.left() + 5, dock.row(row, rows), dock.menuWidth() - 10, Math.min(18, dock.step(rows) - 3));
    }

    private MenuFrame() {}
}
