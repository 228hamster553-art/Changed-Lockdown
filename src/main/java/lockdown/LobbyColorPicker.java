package lockdown;

import java.awt.Color;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

final class LobbyColorPicker {
    private static final int HUE_WIDTH = 9;
    private final int x, y, size, hueX, fieldX, fieldWidth;
    private final EditBox input;
    private float hue, saturation, brightness;
    private boolean synchronizing;
    private int drag;

    LobbyColorPicker(Font font, int x, int y, int size, int width) {
        this.x = x;
        this.y = y;
        this.size = size;
        hueX = x + size + 6;
        fieldX = hueX + HUE_WIDTH + 10;
        fieldWidth = Math.max(50, Math.min(115, x + width - fieldX));
        input = new EditBox(font, fieldX, y + 12, fieldWidth, 16, Component.m_237113_("Цвет HEX"));
        input.m_94199_(7);
        input.m_94153_(value -> value.matches("#?[0-9a-fA-F]{0,6}"));
        int rgb = LobbyPreferences.get().customColor();
        fromRgb(rgb);
        input.m_94144_(hex(rgb));
        input.m_94151_(this::typed);
    }

    EditBox input() { return input; }

    private void fromRgb(int rgb) {
        float[] hsv = Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        hue = hsv[0];
        saturation = hsv[1];
        brightness = hsv[2];
    }

    private static String hex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xffffff);
    }

    private void typed(String text) {
        if (synchronizing) return;
        String digits = text.startsWith("#") ? text.substring(1) : text;
        if (digits.length() != 6) return;
        int rgb = Integer.parseInt(digits, 16);
        fromRgb(rgb);
        var preferences = LobbyPreferences.get();
        if (preferences.palette == LobbyPreferences.Palette.CUSTOM && preferences.customColor() == rgb) return;
        preferences.selectColor(rgb);
        preferences.save();
    }

    boolean click(double mouseX, double mouseY) {
        if (mouseY < y || mouseY >= y + size) return false;
        if (mouseX >= x && mouseX < x + size) drag = 1;
        else if (mouseX >= hueX - 2 && mouseX < hueX + HUE_WIDTH + 2) drag = 2;
        else return false;
        move(mouseX, mouseY);
        return true;
    }

    boolean move(double mouseX, double mouseY) {
        if (drag == 0) return false;
        float vertical = clamp((mouseY - y) / (size - 1));
        if (drag == 1) {
            saturation = clamp((mouseX - x) / (size - 1));
            brightness = 1 - vertical;
        } else hue = Math.min(.99999f, vertical);
        int rgb = Color.HSBtoRGB(hue, saturation, brightness) & 0xffffff;
        LobbyPreferences.get().selectColor(rgb);
        synchronizing = true;
        input.m_94144_(hex(rgb));
        synchronizing = false;
        return true;
    }

    boolean release() {
        if (drag == 0) return false;
        drag = 0;
        LobbyPreferences.get().save();
        return true;
    }

    private static float clamp(double value) {
        return (float) Math.max(0, Math.min(1, value));
    }

    void render(GuiGraphics g, Font font) {
        for (int i = 0; i < size; i++) {
            g.m_280024_(x + i, y, x + i + 1, y + size,
                    Color.HSBtoRGB(hue, i / (size - 1f), 1), 0xff000000);
            g.m_280509_(hueX, y + i, hueX + HUE_WIDTH, y + i + 1, Color.HSBtoRGB(i / (size - 1f), 1, 1));
        }
        int cx = x + Math.round(saturation * (size - 1));
        int cy = y + Math.round((1 - brightness) * (size - 1));
        g.m_280509_(cx - 3, cy - 3, cx + 4, cy + 4, 0xff000000);
        g.m_280509_(cx - 2, cy - 2, cx + 3, cy + 3, 0xffffffff);
        g.m_280509_(cx - 1, cy - 1, cx + 2, cy + 2, Color.HSBtoRGB(hue, saturation, brightness));
        int hy = y + Math.round(hue * (size - 1));
        g.m_280509_(hueX - 2, hy - 1, hueX + HUE_WIDTH + 2, hy + 2, 0xff000000);
        g.m_280509_(hueX - 1, hy, hueX + HUE_WIDTH + 1, hy + 1, 0xffffffff);
        g.m_280056_(font, "HEX", fieldX, y + 1, LobbyScreen.MUTED, false);
        g.m_280509_(fieldX, y + 32, fieldX + fieldWidth, y + 45, 0xff000000 | LobbyPreferences.get().customColor());
    }
}
