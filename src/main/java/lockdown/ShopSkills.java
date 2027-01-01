package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

final class ShopSkills {
    private record Icon(ClassGuide.Entry entry, int x, int y) {}
    private record Group(String label, int y) {}
    private static final int ICON = 15, ROW = 17, HEADER = 12;
    private List<ClassGuide.Entry> entries = List.of();
    private List<Icon> icons = List.of();
    private List<Group> groups = List.of();
    private ClassGuide.Entry selected, shown;
    private int x, top, split, right, bottom, iconScroll, textScroll, iconHeight;
    private boolean includeBase;

    boolean includeBase() { return includeBase; }
    void toggle() { includeBase = !includeBase; iconScroll = textScroll = 0; }

    void reset() {
        selected = shown = null;
        iconScroll = textScroll = 0;
    }

    void layout(Lockdown.Role role, LobbyProtocol.State state, int x, int y, int width, int height) {
        this.x = x;
        top = y;
        right = x + width;
        bottom = top + Math.max(0, height);
        split = x + Math.min(94, Math.max(64, width * 2 / 5));
        entries = ClassGuide.entries(role, state.enabled(LobbyProtocol.Modifier.FAST_ABILITIES), state.rules().pace(), includeBase);
        if (!entries.contains(selected)) selected = entries.isEmpty() ? null : entries.get(0);
        int columns = Math.max(1, (split - x - 9) / ROW);
        var cells = new ArrayList<Icon>();
        var headers = new ArrayList<Group>();
        int dy = 4;
        for (boolean passive : new boolean[]{false, true}) {
            var group = entries.stream().filter(entry -> entry.passive() == passive).toList();
            if (group.isEmpty()) continue;
            headers.add(new Group(passive ? "Пассивные" : "Активные", dy));
            dy += HEADER;
            for (int i = 0; i < group.size(); i++)
                cells.add(new Icon(group.get(i), x + 4 + (i % columns) * ROW, dy + (i / columns) * ROW));
            dy += (group.size() + columns - 1) / columns * ROW + 3;
        }
        iconHeight = dy;
        icons = List.copyOf(cells);
        groups = List.copyOf(headers);
        iconScroll = clamp(iconScroll, iconHeight - height);
    }

    void render(GuiGraphics g, Font font, int mouseX, int mouseY) {
        if (bottom <= top) return;
        var hover = hovered(mouseX, mouseY);
        var active = hover == null ? selected : hover;
        if (active != shown) {
            shown = active;
            textScroll = 0;
        }
        g.m_280509_(x, top, right, bottom, 0xc018191b);
        g.m_280509_(split, top, split + 1, bottom, 0x568b989e);
        LobbyScreen.clip(g, x, top, split, bottom);
        for (Group group : groups) {
            var pose = g.m_280168_();
            float scale = Math.min(1, (split - x - 8) / (float) font.m_92895_(group.label));
            pose.m_85836_();
            pose.m_252880_(x + 4, top + group.y - iconScroll, 0);
            pose.m_85841_(scale, scale, 1);
            g.m_280056_(font, group.label, 0, 0, LobbyScreen.MUTED, false);
            pose.m_85849_();
        }
        for (Icon icon : icons) {
            int y = top + icon.y - iconScroll;
            boolean current = icon.entry.equals(active);
            g.m_280509_(icon.x, y, icon.x + ICON, y + ICON, current ? 0xff53575c : 0xff27292c);
            if (icon.entry.equals(selected)) g.m_280509_(icon.x, y + ICON - 1, icon.x + ICON, y + ICON, LobbyScreen.LIGHT);
            var texture = new ResourceLocation("lockdown", "textures/ability/" + icon.entry.icon() + ".png");
            g.m_280411_(texture, icon.x + 1, y + 1, 13, 13, 0, 0, 16, 16, 16, 16);
        }
        g.m_280618_();
        LobbyScreen.clip(g, split + 1, top, right, bottom);
        var title = wrap(font, active == null ? "Нет навыков" : active.title());
        var detail = wrap(font, active == null ? "" : active.detail());
        int y = top + 4 - textScroll;
        for (var line : title) {
            g.m_280649_(font, line, split + 5, y, LobbyScreen.LIGHT, false);
            y += 11;
        }
        y += 3;
        for (var line : detail) {
            g.m_280649_(font, line, split + 5, y, LobbyScreen.MUTED, false);
            y += 11;
        }
        g.m_280618_();
        if (iconHeight > bottom - top) scrollbar(g, split - 2, iconScroll, iconHeight);
        int textHeight = (title.size() + detail.size()) * 11 + 10;
        if (textHeight > bottom - top) scrollbar(g, right - 2, textScroll, textHeight);
    }

    private void scrollbar(GuiGraphics g, int x, int scroll, int full) {
        int height = bottom - top;
        int thumb = Math.max(4, height * height / full);
        int start = top + (height - thumb) * scroll / Math.max(1, full - height);
        g.m_280509_(x, start, x + 1, start + thumb, 0x90d3d8dc);
    }

    boolean click(double mx, double my) {
        if (mx < x || mx >= right || my < top || my >= bottom) return false;
        var target = hovered(mx, my);
        if (target != null) {
            selected = shown = target;
            textScroll = 0;
        }
        return true;
    }

    boolean scroll(Font font, double mx, double my, double delta) {
        if (mx < x || mx >= right || my < top || my >= bottom) return false;
        int step = delta > 0 ? -ROW : ROW;
        if (mx < split) {
            iconScroll = clamp(iconScroll + step, iconHeight - (bottom - top));
        } else if (shown != null) {
            int lines = wrap(font, shown.title()).size() + wrap(font, shown.detail()).size();
            textScroll = clamp(textScroll + step, lines * 11 + 10 - (bottom - top));
        }
        return true;
    }

    private ClassGuide.Entry hovered(double mx, double my) {
        if (mx < x || mx >= split || my < top || my >= bottom) return null;
        for (var icon : icons) {
            int y = top + icon.y - iconScroll;
            if (mx >= icon.x && mx < icon.x + ICON && my >= y && my < y + ICON) return icon.entry;
        }
        return null;
    }

    private List<FormattedCharSequence> wrap(Font font, String value) {
        return font.m_92923_(Component.m_237113_(value), Math.max(1, right - split - 10));
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(value, max));
    }
}
