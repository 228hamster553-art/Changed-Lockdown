package lockdown;

import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraftforge.client.event.ScreenEvent;

// Keep native world and options widgets alive inside the lobby rather than changing the current screen.
final class LobbyPane {
    private final LobbyScreen owner;
    private final ArrayDeque<Screen> parents = new ArrayDeque<>();
    private Screen view;
    private int x, y, width, height;
    private float scale;
    private boolean focused;

    LobbyPane(LobbyScreen owner) { this.owner = owner; }

    boolean active() { return view != null; }
    boolean contains(Screen screen) { return view == screen; }

    boolean settings() { return view instanceof VanillaSettingsScreen; }

    boolean in(double mx, double my) {
        return active() && mx >= x && mx < x + width && my >= y && my < y + height;
    }

    private double localX(double mx) { return (mx - x) / scale; }
    private double localY(double my) { return (my - y) / scale; }

    void layout(int left, int top, int right, int bottom) {
        x = left;
        y = top;
        width = right - left;
        height = bottom - top;
        if (!active()) return;
        scale = Math.min(1, Math.min(width / 360f, height / 222f));
        int w = (int) (width / scale);
        int h = (int) (height / scale);
        if (view.f_96543_ != w || view.f_96544_ != h) view.m_6575_(Minecraft.m_91087_(), w, h);
    }

    void open(Screen next) {
        if (view == next) return;
        if (view != null) parents.push(view);
        view = next;
        focused = true;
        owner.rebuildExtras();
    }

    void clear() {
        if (view != null) view.m_7861_();
        for (var screen : parents) screen.m_7861_();
        view = null;
        focused = false;
        parents.clear();
    }

    void back() {
        if (view == null) return;
        view.m_7861_();
        view = parents.poll();
        if (view == null) owner.worldAction(null);
        owner.rebuildExtras();
    }

    boolean route(ScreenEvent.Opening event) {
        Screen next = event.getNewScreen();
        if (settings() && ((VanillaSettingsScreen)view).route(event)) return true;
        if (next == owner && !active()) owner.returned();
        if (next == owner && active()) {
            event.setCanceled(true);
            back();
            return true;
        }
        if (next == parents.peek() && next != null) {
            event.setCanceled(true);
            back();
            return true;
        }
        if (next instanceof SelectWorldScreen || next instanceof CreateWorldScreen
                || next instanceof VanillaSettingsScreen) {
            event.setCanceled(true);
            open(next);
            return true;
        }
        return false;
    }

    void draw(GuiGraphics g, int mx, int my, float delta, float menuScale) {
        if (!active()) return;
        g.m_280588_(Math.round(x * menuScale), Math.round(y * menuScale),
                Math.round((x + width) * menuScale), Math.round((y + height) * menuScale));
        var pose = g.m_280168_();
        pose.m_85836_();
        pose.m_252880_(x, y, 0);
        pose.m_85841_(scale, scale, 1);
        ScreenTheme.beginPane(Math.round(x * menuScale), Math.round(y * menuScale), scale * menuScale);
        try {
            view.m_280264_(g, (int) Math.floor(localX(mx)), (int) Math.floor(localY(my)), delta);
        } finally {
            ScreenTheme.endPane();
            pose.m_85849_();
            g.m_280618_();
        }
    }

    void tick() { if (active()) view.m_86600_(); }

    boolean click(double mx, double my, int button) {
        focused = in(mx, my);
        return focused && view.m_6375_(localX(mx), localY(my), button);
    }

    boolean release(double mx, double my, int button) {
        return focused && active() && view.m_6348_(localX(mx), localY(my), button);
    }

    boolean drag(double mx, double my, int button, double dx, double dy) {
        return focused && active() && view.m_7979_(localX(mx), localY(my), button, dx / scale, dy / scale);
    }

    boolean scroll(double mx, double my, double amount) {
        return in(mx, my) && view.m_6050_(localX(mx), localY(my), amount);
    }

    boolean key(int key, int scan, int mods) {
        return active() && (focused || key == 256) && view.m_7933_(key, scan, mods);
    }

    boolean releaseKey(int key, int scan, int mods) {
        return active() && focused && view.m_7920_(key, scan, mods);
    }

    boolean type(char value, int mods) {
        return active() && focused && view.m_5534_(value, mods);
    }
}
