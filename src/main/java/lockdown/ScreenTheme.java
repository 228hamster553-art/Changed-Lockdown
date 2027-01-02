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
    private static final java.util.Deque<Pane> parents = new java.util.ArrayDeque<>();
    static void beginPane(int x, int y, float scale) {
        if (pane != null) {
            parents.push(pane);
            x = pane.left(x);
            y = pane.top(y);
            scale *= pane.scale();
        }
        pane = new Pane(x, y, scale);
    }
    static void endPane() { pane = parents.poll(); }
    public static Pane pane() { return pane; }

    static boolean menu(Screen screen) {
        return screen instanceof ConnectionErrorScreen || screen instanceof VanillaSettingsScreen || screen instanceof MapEditorScreen || screen instanceof MapToolScreen
                || screen instanceof ProfileScreen || screen instanceof ProgressScreen || screen instanceof PuddleScreen
                || screen != null && screen.getClass().getName().startsWith("net.minecraft.client.gui.screens.");
    }

    public static boolean active() { return pane != null || menu(Minecraft.m_91087_().f_91080_); }

    public static boolean background(Screen screen, GuiGraphics g) {
        if (pane != null) return true;
        if (!menu(screen)) return false;
        int w = g.m_280182_(), h = g.m_280206_();
        if (screen instanceof net.minecraft.client.gui.screens.PauseScreen
                || screen instanceof VanillaSettingsScreen && Minecraft.m_91087_().f_91073_ != null) {
            g.m_280509_(0, 0, w, h, 0x66080a0c);
        } else if (Minecraft.m_91087_().f_91073_ == null) {
            g.m_280509_(0, 0, w, h, LobbyScreen.palette().background | 0xff000000);
            LobbyBackground.render(g, w, h, LobbyScreen.palette().background);
        } else g.m_280509_(0, 0, w, h, 0xde0b1013);
        return true;
    }

    public static void panel(GuiGraphics g, int left, int top, int right, int bottom, boolean highlight) {
        var theme = LobbyScreen.palette();
        g.m_280509_(left, top, right, bottom, highlight ? 0xcd171d20 : (theme.panel & 0x00ffffff) | 0x73000000);
        g.m_280637_(left, top, right - left, bottom - top, highlight ? theme.accent : (theme.border & 0x00ffffff) | 0x44000000);
    }

    public static void slot(GuiGraphics g, int x, int y, boolean hover) {
        var theme = LobbyScreen.palette();
        g.m_280509_(x, y, x + 16, y + 16, 0xff0f1317);
        g.m_280637_(x - 1, y - 1, 18, 18, hover ? theme.accent : theme.border);
    }

    public static void widget(GuiGraphics g, AbstractWidget button, double slider) {
        var theme = LobbyScreen.palette();
        boolean focused = button.m_198029_() || button instanceof net.minecraft.client.gui.components.TabButton tab
                && tab.m_274319_();
        int x = button.m_252754_(), y = button.m_252907_(), w = button.m_5711_(), h = button.m_93694_();
        int line = focused && button.f_93623_ ? theme.accent : (theme.border & 0x00ffffff) | 0x44000000;
        g.m_280509_(x, y, x + w, y + h, focused ? 0xbb1b2227 : (theme.panel & 0x00ffffff) | 0x65000000);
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

    private ScreenTheme() {}
}
