package lockdown;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class InteractiveClassScreen extends Screen {
    private final Lockdown.Role role;
    private List<ClassGuide.Entry> entries = List.of();
    private int x, y, width, height, index, scroll;

    private InteractiveClassScreen(Lockdown.Role role) {
        super(Component.m_237113_(role.label));
        this.role = role;
    }

    static void open(String page, int role) {
        var client = Minecraft.m_91087_();
        if (page.equals("CLOSE")) client.m_91152_(null);
        else if (page.equals("SHOP")) client.m_91152_(new LobbyScreen(LobbyScreen.Page.SHOP));
        else if (page.equals("CLASS") && role >= 0 && role < Lockdown.Role.values().length) {
            client.m_91152_(new InteractiveClassScreen(Lockdown.Role.values()[role]));
        }
    }

    @Override protected void m_7856_() {
        m_169413_();
        width = Math.min(290, f_96543_ - 14);
        height = Math.min(158, f_96544_ - 10);
        x = (f_96543_ - width) / 2;
        y = (f_96544_ - height) / 2;
        var state = HealthSync.lobby;
        boolean allowed = state.rules().allows(role) && !state.banned(role);
        boolean owned = state.stats().unlocked(role);
        entries = ClassGuide.entries(role, false, state.rules().pace());
        if (!entries.isEmpty()) {
            button(x + 6, y + 44, 18, "‹", () -> select(-1));
            button(x + width - 24, y + 44, 18, "›", () -> select(1));
        }
        if (allowed && owned) {
            button(x + 6, y + height - 23, width - 94, "Выбрать", () -> {
                int selected = role.hunter ? state.hunterClass() : state.survivorClass();
                if (selected != role.ordinal()) HealthSync.request(LobbyProtocol.Action.CLASS, role.ordinal(), "");
                m_7379_();
            });
        } else if (allowed) {
            button(x + 6, y + height - 23, width - 94, "В магазин · " + role.price() + " ОА",
                    () -> f_96541_.m_91152_(new LobbyScreen(LobbyScreen.Page.SHOP)));
        }
        button(x + width - 80, y + height - 23, 74, "Закрыть", this::m_7379_);
    }

    private void select(int step) {
        index = Math.floorMod(index + step, entries.size());
        scroll = 0;
    }

    private void button(int x, int y, int width, String text, Runnable click) {
        m_142416_(new LobbyScreen.FlatButton(x, y, width, text, false, click));
    }

    @Override public boolean m_7043_() { return false; }
    @Override public boolean m_6050_(double x, double y, double delta) {
        scroll = Math.max(0, Math.min(Math.max(0, description().size() - visibleLines()), scroll - (int) Math.signum(delta)));
        return true;
    }

    private int visibleLines() { return Math.max(1, (height - 93) / 11); }

    private List<FormattedCharSequence> description() {
        return entries.isEmpty() ? List.of() : f_96547_.m_92923_(Component.m_237113_(entries.get(index).detail()), width - 16);
    }

    @Override public void m_88315_(GuiGraphics g, int mx, int my, float partial) {
        g.m_280509_(x, y, x + width, y + height, 0xee111418);
        ProfileCard.fit(g, f_96547_, role.label, x + 7, y + 8, width - 14, LobbyScreen.LIGHT);
        var state = HealthSync.lobby;
        boolean allowed = state.rules().allows(role) && !state.banned(role);
        String status = allowed ? role.maxHealth() + " ХП · Защита " + role.protection() : "Недоступен в текущих правилах";
        ProfileCard.fit(g, f_96547_, status, x + 7, y + 23, width - 14, LobbyScreen.MUTED);
        if (!entries.isEmpty()) {
            var entry = entries.get(index);
            ProfileCard.fit(g, f_96547_, (entry.passive() ? "Пассивная · " : "Активная · ") + entry.title(),
                    x + 29, y + 47, width - 58, LobbyScreen.LIGHT);
            var lines = description();
            for (int i = 0; i < visibleLines() && i + scroll < lines.size(); i++) {
                g.m_280649_(f_96547_, lines.get(i + scroll), x + 8, y + 65 + i * 11, LobbyScreen.MUTED, false);
            }
        }
        super.m_88315_(g, mx, my, partial);
    }
}
