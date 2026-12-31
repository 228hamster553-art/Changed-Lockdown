package lockdown;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import static lockdown.ExitSite.Kind;
import static lockdown.LobbyTransition.*;

final class LobbySchedule {
    private static final List<Kind> EXITS = List.of(Kind.CARGO, Kind.EMERGENCY, Kind.GATE, Kind.DECON, Kind.RUPTURE);
    private final EnumMap<Kind, Float> positions = new EnumMap<>(Kind.class);
    private long previous;

    void render(GuiGraphics g, RoundRules rules, int minutes, int x, int y, int width, int mouseX, int mouseY) {
        if (width < 125 || y < 24) return;
        var font = Minecraft.m_91087_().f_91062_;
        int duration = minutes * RoundRules.MINUTE;
        int line = y + 15;
        int start = x + 12;
        int end = x + width - 18;
        g.m_280509_(x, y, x + width, y + 33, 0x99000000);
        g.m_280509_(start, line, end, line + 1, 0xff888888);
        g.m_280056_(font, "0", start - 3, line + 5, LobbyScreen.MUTED, false);
        g.m_280056_(font, minutes + "м", end - 7, line + 5, LobbyScreen.MUTED, false);
        float speed = Math.min(1, (now() - previous) / 160f);
        previous = now();
        var used = new ArrayList<Integer>();
        Kind hovered = null;
        for (var kind : EXITS) {
            if (kind == Kind.RUPTURE && !rules.standard()) continue;
            int ticks = rules.opensAt(kind);
            float target = Math.min(1f, ticks / (float) duration);
            float old = positions.getOrDefault(kind, target);
            float position = old + (target - old) * speed;
            positions.put(kind, position);
            int px = start + Math.round((end - start) * position);
            int py = line - 10;
            while (used.contains(px)) px -= 12;
            used.add(px);
            String mark = switch (kind) {
                case CARGO -> rules.standard() ? "Л1" : "Г";
                case EMERGENCY -> rules.standard() ? "Л2" : "С";
                case GATE -> "1";
                case DECON -> "2";
                case RUPTURE -> "Р";
                default -> "";
            };
            boolean hot = Math.abs(mouseX - px) <= 6 && mouseY >= y && mouseY < line + 6;
            if (hot) hovered = kind;
            int color = ticks >= duration ? 0xff666666 : hot ? 0xffffffff : 0xffcccccc;
            g.m_280509_(px - 1, line, px + 1, line + 4, color);
            g.m_280056_(font, mark, px - font.m_92895_(mark) / 2, py, color, false);
        }
        if (hovered == null) return;
        String name = ExitObjective.label(hovered, rules.standard());
        var progress = new ExitStatus.Progress(0, 0, 0, false, false, false, null, false, hovered.capacity);
        var status = ExitStatus.evaluate(hovered, name, rules, 0, duration, false, progress);
        int seconds = rules.opensAt(hovered) / 20;
        var lines = new ArrayList<String>();
        lines.add(name + " · " + String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60));
        for (var requirement : status.requirements()) lines.add(requirement.label());
        if (!status.unavailable().isEmpty()) lines.add(status.unavailable());
        if (status.closesIn() >= 0) lines.add("Открыт · " + rules.serviceWindow() / RoundRules.MINUTE + " мин");
        int top = y - lines.size() * 11 - 8;
        int panel = Math.min(width, 215);
        int left = Math.max(x, Math.min(mouseX - 10, x + width - panel));
        g.m_280509_(left, top, left + panel, y - 2, 0xff060606);
        for (int i = 0; i < lines.size(); i++) {
            g.m_280056_(font, font.m_92834_(lines.get(i), panel - 10), left + 5, top + 4 + 11 * i,
                    i == 0 ? LobbyScreen.LIGHT : LobbyScreen.MUTED, false);
        }
    }
}
