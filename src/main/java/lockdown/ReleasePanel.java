package lockdown;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class ReleasePanel {
    private static final String LINK = "Открыть на GitHub";
    private record Row(FormattedCharSequence text, int color) {}
    private ReleaseNotes.Release release;
    private List<Row> rows = List.of();
    private int x, y, width, height, wrapWidth, target;
    private double scroll;

    void layout(Font font, ReleaseNotes.Release next, int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        if (java.util.Objects.equals(release, next) && wrapWidth == width) {
            target = Math.min(maxScroll(), target);
            return;
        }
        if (!java.util.Objects.equals(release, next)) target = 0;
        release = next;
        wrapWidth = width;
        var result = new ArrayList<Row>();
        if (release != null) {
            add(font, result, release.title(), LobbyScreen.LIGHT);
            if (!release.description().isEmpty()) add(font, result, release.description(), LobbyScreen.MUTED);
            result.add(new Row(FormattedCharSequence.f_13691_, LobbyScreen.LIGHT));
            add(font, result, "Что нового", LobbyScreen.LIGHT);
            for (String line : release.changes().split("\\R")) {
                String text = line.replaceFirst("^#{1,6}\\s+", "").replace("**", "").replace("`", "")
                        .replaceFirst("^[-*]\\s+", "• ");
                if (!text.isBlank()) add(font, result, text, LobbyScreen.MUTED);
            }
            result.add(new Row(FormattedCharSequence.f_13691_, LobbyScreen.LIGHT));
            add(font, result, release.version() + " · " + release.date(), LobbyScreen.MUTED);
        }
        rows = List.copyOf(result);
        target = Math.min(maxScroll(), target);
    }

    private void add(Font font, List<Row> out, String text, int color) {
        for (var line : font.m_92923_(Component.m_237113_(text), width - 18)) out.add(new Row(line, color));
    }

    private int maxScroll() { return Math.max(0, (rows.size() + 1) * 11 + 8 - height); }

    boolean wheel(double mouseX, double mouseY, double delta) {
        if (release == null || !inside(mouseX, mouseY)) return false;
        int change = (int) Math.round(delta * 23);
        target = Math.max(0, Math.min(maxScroll(), target - change));
        return true;
    }

    private boolean inside(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private boolean linkHovered(Font font, double mouseX, double mouseY) {
        if (release == null || !inside(mouseX, mouseY)) return false;
        int linkY = y + 4 + rows.size() * 11 - (int) Math.round(scroll);
        return mouseX >= x + 7 && mouseX <= x + 7 + font.m_92895_(LINK)
                && mouseY >= linkY && mouseY < linkY + 10;
    }

    boolean click(Minecraft client, Screen parent, double mouseX, double mouseY) {
        if (!linkHovered(client.f_91062_, mouseX, mouseY)) return false;
        String link = release.link();
        client.m_91152_(new ConfirmLinkScreen(approved -> {
            if (approved) Util.m_137581_().m_137648_(URI.create(link));
            client.m_91152_(parent);
        }, link, true));
        return true;
    }

    void render(GuiGraphics g, Font font, int mouseX, int mouseY) {
        if (release == null) return;
        int bottom = y + height;
        g.m_280509_(x, y, x + width, bottom, 0xbc14191e);
        scroll = Math.min(maxScroll(), scroll);
        scroll += (target - scroll) * .28;
        int offset = (int) Math.round(scroll);
        LobbyScreen.clip(g, x, y, x + width, bottom);
        for (int i = Math.max(0, (offset - 4) / 11); i < rows.size(); i++) {
            int rowY = y + 4 + i * 11 - offset;
            if (rowY >= bottom) break;
            var row = rows.get(i);
            g.m_280649_(font, row.text(), x + 7, rowY, row.color(), false);
        }
        int linkY = y + 4 + rows.size() * 11 - offset;
        int color = linkHovered(font, mouseX, mouseY) ? LobbyScreen.LIGHT : LobbyScreen.palette().accent;
        g.m_280056_(font, LINK, x + 7, linkY, color, false);
        g.m_280618_();
        int max = maxScroll();
        if (max > 0) {
            int track = height - 4;
            int thumb = Math.max(6, track * track / (max + track));
            int thumbY = y + 2 + offset * (track - thumb) / max;
            g.m_280509_(x + width - 3, thumbY, x + width - 2, thumbY + thumb, 0xff889598);
        }
    }
}
