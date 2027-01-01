package lockdown;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import de.maxhenkel.voicechat.voice.client.ClientManager;
import static lockdown.LobbyTransition.*;

final class LobbyMotion {
    private static final int LIGHT = LobbyScreen.LIGHT;
    private static final int MUTED = LobbyScreen.MUTED;
    private final Map<String, Member> members = new LinkedHashMap<>();
    private LobbyProtocol.Stats previous, current;
    private long statsAt, pageAt, chatAt, entrance;
    private long frame, previousFrame;
    private float oldOpacity;
    private int oldTop;
    private boolean leaving;

    void frame() {
        long time = now();
        if (previousFrame == 0) frame = time;
        else frame += Math.min(42, time - previousFrame);
        previousFrame = time;
    }

    private long clock() {
        return frame == 0 ? now() : frame;
    }

    float opacity(int y, int top) {
        return leaving ? oldOpacity : pageProgress(y, top);
    }

    boolean outgoing() { return leaving; }
    private List<Renderable> outgoing = List.of();
    private List<String> messages = List.of();
    private int unread;
    private boolean general;
    private boolean creating;

    private static final class Member {
        long entered;
        long leaving;
        Member(long entered) { this.entered = entered; }
    }

    void animateStats(LobbyProtocol.Stats last) {
        previous = last;
        statsAt = clock() + 420;
    }

    void enter(boolean opening) {
        entrance = opening ? clock() : 0;
    }

    void changePage(Screen screen, int left, int right, int top, boolean create) {
        oldTop = top;
        var old = new ArrayList<Renderable>();
        for (var child : screen.m_6702_()) {
            if (child instanceof AbstractWidget widget && widget.m_252754_() >= left && widget.m_252754_() < right) {
                old.add(widget);
            }
        }
        outgoing = old;
        creating = create;
        pageAt = clock();
    }

    void page(GuiGraphics g, int left, int top, int right, int bottom) {
        long elapsed = clock() - pageAt;
        float out = ease(elapsed, 240);
        if (!outgoing.isEmpty() && out < 1) {
            var pose = g.m_280168_();
            pose.m_85836_();
            pose.m_85837_(-8 * out, 0, 0);
            oldOpacity = 1 - out;
            leaving = true;
            g.m_280246_(1, 1, 1, 1 - out);
            for (var widget : outgoing) {
                g.m_280246_(1, 1, 1, oldOpacity);
                widget.m_88315_(g, -1, -1, 0);
                g.m_280262_();
            }
            leaving = false;
            g.m_280262_();
            g.m_280246_(1, 1, 1, 1);
            pose.m_85849_();
        } else outgoing = List.of();
        if (creating && elapsed < 400) {
            float expand = ease(elapsed, 300);
            int y = oldTop + 23;
            g.m_280509_(left, Math.round(y + (top - y) * expand), left + Math.round((right - left) * (.5f + .5f * expand)),
                    y + 17 + Math.round((bottom - y - 17) * expand), 0x74000000);
        }
    }

    float pageProgress(int y, int top) {
        long delay = creating ? Math.max(0, y - top) * 2L : 0;
        return ease(clock() - pageAt - delay, 320);
    }

    float title() { return ease(clock() - entrance, 520); }

    float buttonProgress(int y, int top) {
        return ease(clock() - entrance - 390 - Math.max(0, y - top) * 2L, 330);
    }

    void update(LobbyProtocol.State state, boolean initial) {
        long time = clock();
        if (!state.stats().equals(current)) {
            previous = current;
            current = state.stats();
            statsAt = initial ? 0 : time;
        }
        if (!state.joined()) members.clear();
        for (var entry : members.entrySet()) {
            if (!state.roster().contains(entry.getKey()) && entry.getValue().leaving == 0) entry.getValue().leaving = time;
        }
        for (String name : state.roster()) {
            var member = members.computeIfAbsent(name, n -> new Member(initial ? 0 : time));
            member.leaving = 0;
        }
    }

    void roster(GuiGraphics g, LobbyProtocol.State state, int x, int y, int width, int rows, int scroll) {
        var font = Minecraft.m_91087_().f_91062_;
        long time = clock();
        members.entrySet().removeIf(e -> e.getValue().leaving > 0 && time - e.getValue().leaving >= 220);
        int step = state.cards().values().stream().anyMatch(ProfileCard::decorated) ? 23 : 12;
        float offset = -scroll * step;
        LobbyScreen.clip(g, x, y, x + width, y + rows * step);
        for (var entry : members.entrySet()) {
            var member = entry.getValue();
            float size = member.leaving == 0 ? ease(time - member.entered, 175) : 1 - ease(time - member.leaving, 220);
            int row = y + Math.round(offset);
            offset += size * step;
            if (row < y - step + 1 || row >= y + rows * step) continue;
            String name = entry.getKey();
            int count = Math.min(name.length(), Math.max(0, (int) ((time - member.entered - 100) / 32)));
            String shown = name.substring(0, count);
            boolean host = name.equals(state.hostName());
            boolean spectator = state.spectators().contains(name);
            var card = state.cards().getOrDefault(name, ProfileCard.EMPTY);
            if (count == name.length()) shown += host ? " · ведущий" : spectator ? " · зритель" : "";
            int color = host ? LIGHT : MUTED;
            if (!spectator) {
                g.m_280509_(x, row + 1, x + 7, row + 8, MUTED);
                g.m_280509_(x + 1, row + 2, x + 6, row + 7, state.ready().contains(name) ? LIGHT : 0xff141414);
            }
            if (card.decorated()) card.draw(g, font, shown, x + 10, row, Math.max(20, width - 23), 22);
            else g.m_280056_(font, font.m_92834_(shown, Math.max(1, width - 25)), x + 11, row, color, false);
            voice(g, name, x + width - 11, row);
        }
        g.m_280618_();
    }

    private void voice(GuiGraphics g, String name, int x, int y) {
        var client = ClientManager.getClient();
        var states = ClientManager.getPlayerStateManager();
        if (client == null || states == null) return;
        for (var player : states.getPlayerStates(true)) {
            if (!player.getName().equals(name)) continue;
            var id = player.getUuid();
            boolean own = id.equals(states.getOwnID());
            if (player.isDisabled() || player.isDisconnected() || own && states.isMuted()) {
                g.m_280509_(x, y + 4, x + 10, y + 5, MUTED);
                return;
            }
            var cache = client.getTalkCache();
            if (!cache.isTalking(id) && !(own && client.getMicThread() != null && client.getMicThread().isTalking())) return;
            double level = Math.min(1, Math.max(0.1, cache.getPlayerAudioLevel(id)));
            for (int i = 0; i < 3; i++) {
                int h = 2 + (int) (6 * level * (.6 + .4 * Math.sin(now() / 75.0 + i * 2)));
                g.m_280509_(x + i * 4, y + 4 - h / 2, x + i * 4 + 2, y + 4 + (h + 1) / 2, LIGHT);
            }
            return;
        }
    }

    void chat(List<String> next, boolean channel, int scroll) {
        if (channel != general || scroll == 0) unread = 0;
        if (channel == general && !messages.equals(next) && !messages.isEmpty() && !next.isEmpty()) {
            int overlap = Math.min(messages.size(), next.size());
            while (overlap > 0 && !messages.subList(messages.size() - overlap, messages.size()).equals(next.subList(0, overlap))) overlap--;
            if (scroll > 0) unread += next.size() - overlap;
            chatAt = clock();
        }
        messages = next;
        general = channel;
    }

    int unread() { return unread; }
    int chatOffset() { return Math.round(7 * (1 - ease(clock() - chatAt, 230))); }

    private static long value(LobbyProtocol.Stats stats, int row) {
        return switch (row) {
            case 0 -> stats.wins();
            case 1 -> stats.losses();
            case 2 -> stats.winRate();
            case 3 -> stats.kills();
            case 4 -> stats.deaths();
            case 5 -> stats.deaths() == 0 ? 0 : Math.round(100.0 * stats.kills() / stats.deaths());
            case 6 -> stats.tasks();
            default -> SharedShop.balance(stats);
        };
    }

    private static String display(long number, int row) {
        return switch (row) {
            case 2 -> number + "%";
            case 5 -> String.format(java.util.Locale.ROOT, "%d.%02d", number / 100, number % 100);
            case 7 -> RoundPoints.format(number);
            default -> Long.toString(number);
        };
    }

    void stats(GuiGraphics g, int x, int y, int width, int row, int heading) {
        var font = Minecraft.m_91087_().f_91062_;
        String[] names = {"Победы", "Поражения", "Винрейт", "Убийства", "Смерти", "K/D", "Задачи", "Баланс"};
        g.m_280056_(font, "Статистика", x, y, LIGHT, false);
        long elapsed = clock() - statsAt;
        float progress = ease(elapsed, 700);
        for (int i = 0; i < names.length; i++) {
            int top = y + heading + row * i;
            long target = value(current, i);
            long start = previous == null ? target : value(previous, i);
            String text = (i == 2 && current.rounds() == 0 || i == 5 && current.deaths() == 0) ? "—" : display(target, i);
            int space = font.m_92895_(text);
            g.m_280056_(font, font.m_92834_(names[i], Math.max(1, width - space - 4)), x, top, MUTED, false);
            if (target != start && progress < 1) {
                double moving = start + (target - start) * progress;
                long base = (long) Math.floor(moving);
                int shift = Math.round((float) (moving - base) * 9);
                LobbyScreen.clip(g, x, top, x + width, top + 9);
                for (int j = 0; j < 2; j++) {
                    String part = display(base + j, i);
                    g.m_280056_(font, part, x + width - font.m_92895_(part), top - shift + 9 * j, LIGHT, false);
                }
                g.m_280618_();
            } else g.m_280056_(font, text, x + width - space, top, LIGHT, false);
            if (target > start && elapsed < 1300 && (i == 0 || i == 7)) {
                String gain = "+" + (i == 7 ? RoundPoints.format(target - start) : (target - start) + " побед");
                int gx = x + width + 6;
                g.m_280509_(gx - 2, top - 1, gx + font.m_92895_(gain) + 2, top + 9, 0xdd000000);
                g.m_280056_(font, gain, gx, top, LIGHT, false);
            }
        }
    }
}
