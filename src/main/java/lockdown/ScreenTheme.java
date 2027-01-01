package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;

public final class ScreenTheme {
    public record Pane(int x, int y, float scale) {
        public int left(int value) { return x + (int) Math.floor(value * scale); }
        public int right(int value) { return x + (int) Math.ceil(value * scale); }
        public int top(int value) { return y + (int) Math.floor(value * scale); }
        public int bottom(int value) { return y + (int) Math.ceil(value * scale); }
    }

    private static Pane pane;
    static void beginPane(int x, int y, float scale) { pane = new Pane(x, y, scale); }
    static void endPane() { pane = null; }
    public static Pane pane() { return pane; }

    static boolean menu(Screen screen) {
        return screen instanceof VanillaSettingsScreen
                || screen != null && screen.getClass().getName().startsWith("net.minecraft.client.gui.screens.");
    }

    public static boolean active() { return menu(Minecraft.m_91087_().f_91080_); }

    public static boolean background(Screen screen, GuiGraphics g) {
        if (pane != null) return true;
        if (!menu(screen)) return false;
        int w = g.m_280182_(), h = g.m_280206_();
        if (screen instanceof VanillaSettingsScreen || Minecraft.m_91087_().f_91073_ == null) {
            g.m_280509_(0, 0, w, h, LobbyScreen.palette().background | 0xff000000);
            LobbyBackground.render(g, w, h, LobbyScreen.palette().background);
        } else g.m_280509_(0, 0, w, h, 0xb20b1013);
        return true;
    }

    public static void panel(GuiGraphics g, int left, int top, int right, int bottom, boolean highlight) {
        var theme = LobbyScreen.palette();
        g.m_280509_(left, top, right, bottom, highlight ? 0xf0171d20 : theme.panel);
        g.m_280637_(left, top, right - left, bottom - top, highlight ? theme.accent : theme.border);
    }

    public static void widget(GuiGraphics g, AbstractWidget button, double slider) {
        var theme = LobbyScreen.palette();
        boolean focused = button.m_93696_() || button.m_142518_();
        int x = button.m_252754_(), y = button.m_252907_(), w = button.m_5711_(), h = button.m_93694_();
        int line = focused && button.f_93623_ ? theme.accent : theme.border;
        g.m_280509_(x, y, x + w, y + h, focused ? 0xed1b2227 : theme.panel);
        g.m_280637_(x, y, w, h, line);
        if (slider >= 0) {
            g.m_280509_(x + 2, y + h - 4, x + w - 2, y + h - 2, 0xff303840);
            g.m_280509_(x + 2, y + h - 4, x + 2 + (int) ((w - 4) * slider), y + h - 2, theme.accent);
        }
        var font = Minecraft.m_91087_().f_91062_;
        var label = button.m_6035_();
        float textScale = Math.min(1, Math.max(1, w - 12) / (float) Math.max(1, font.m_92852_(label)));
        var pose = g.m_280168_();
        pose.m_85836_();
        pose.m_252880_(x + 6, y + (h - 8) / 2 - (slider >= 0 ? 1 : 0), 0);
        pose.m_85841_(textScale, textScale, 1);
        g.m_280614_(font, label, 0, 0, button.f_93623_ ? LobbyScreen.LIGHT : LobbyScreen.MUTED, false);
        pose.m_85849_();
    }

    static void compactPause(Screen screen) {
        var buttons = screen.m_6702_().stream()
                .filter(net.minecraft.client.gui.components.Button.class::isInstance)
                .map(net.minecraft.client.gui.components.Button.class::cast).toList();
        if (buttons.isEmpty()) return;
        int width = Math.min(256, screen.f_96543_ - 16);
        int left = (screen.f_96543_ - width) / 2;
        int rows = (buttons.size() + 1) / 2;
        int step = Math.min(22, (screen.f_96544_ - 34) / rows);
        for (int i = 0; i < buttons.size(); i++) {
            var button = buttons.get(i);
            boolean full = i == buttons.size() - 1 && i % 2 == 0;
            button.m_252865_(left + (i % 2) * (width / 2 + 2));
            button.m_253211_(20 + i / 2 * step);
            button.m_93674_(full ? width : width / 2 - 2);
            button.m_257427_(step - 2);
        }
        for (var widget : screen.m_6702_()) {
            if (widget instanceof net.minecraft.client.gui.components.StringWidget label)
                label.m_253211_(5);
        }
    }

    private ScreenTheme() {}
}
