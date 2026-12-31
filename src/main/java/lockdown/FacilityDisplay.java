package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

final class FacilityDisplay {
    private static FacilitySystems.Hud hud = FacilitySystems.Hud.EMPTY;
    private static boolean holding;

    private FacilityDisplay() {}

    static void update(FacilitySystems.Hud value) { hud = value; }
    static void clear() { hud = FacilitySystems.Hud.EMPTY; holding = false; }

    static void menu(FacilitySystems.Menu value) {
        Minecraft client = Minecraft.m_91087_();
        if (client.f_91074_ != null && client.f_91080_ == null) client.m_91152_(new Controls(value));
    }

    static void announcement(String text) {
        var client = Minecraft.m_91087_();
        if (client.f_91074_ == null) return;
        var tone = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("minecraft", "block.note_block.bit"));
        if (tone != null) client.m_91106_().m_120367_(SimpleSoundInstance.m_119755_(tone, .78f, .55f));
        client.f_91074_.m_5661_(Component.m_237113_(text), false);
    }

    static void tick(Minecraft client) {
        boolean active = hud.work().startsWith("Снять решётку");
        boolean down = active && client.f_91080_ == null && client.f_91066_.f_92095_.m_90857_();
        if (down) HealthSync.request(LobbyProtocol.Action.FACILITY, -1, "");
        else if (active && holding) HealthSync.request(LobbyProtocol.Action.FACILITY, -2, "");
        holding = down;
    }

    static void render(Minecraft client, GuiGraphics graphics, int width, int height) {
        if (client.f_91074_ == null) return;
        if (!hud.event().isEmpty()) line(client, graphics, width, 9, hud.event());
        if (!hud.work().isEmpty()) line(client, graphics, width, height / 2 + 28, hud.work());
        int y = height / 2 + 45;
        var player = client.f_91074_;
        for (var marker : hud.markers()) {
            double dx = marker.pos().m_123341_() + .5 - player.m_20185_();
            double dy = marker.pos().m_123342_() + .5 - player.m_20186_();
            double dz = marker.pos().m_123343_() + .5 - player.m_20189_();
            double bearing = Math.toDegrees(Math.atan2(-dx, dz)) - player.m_146908_();
            String[] directions = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
            int index = Math.floorMod((int) Math.round(bearing / 45), directions.length);
            int distance = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
            line(client, graphics, width, y, marker.label() + " · " + directions[index] + " " + distance + " м");
            y += 12;
            if (y > height - 31) break;
        }
    }

    private static void line(Minecraft client, GuiGraphics g, int width, int y, String line) {
        var font = client.f_91062_;
        line = font.m_92834_(line, width - 16);
        int size = font.m_92895_(line);
        int x = (width - size) / 2;
        g.m_280509_(x - 3, y - 2, x + size + 3, y + 10, 0xb4000000);
        g.m_280488_(font, line, x, y, 0xffffffff);
    }

    private static final class Controls extends Screen {
        private final FacilitySystems.Menu menu;
        private int x, y, width;

        Controls(FacilitySystems.Menu menu) {
            super(Component.m_237113_(menu.radio() ? "Связь" : "Распределение питания"));
            this.menu = menu;
        }

        @Override protected void m_7856_() {
            width = Math.min(244, f_96543_ - 22);
            x = (f_96543_ - width) / 2;
            y = (f_96544_ - 43 - 21 * menu.options().size()) / 2;
            for (int i = 0; i < menu.options().size(); i++) {
                int choice = i;
                var button = new LobbyScreen.FlatButton(x, y + 30 + 21 * i, width, menu.options().get(i), false, () -> {
                    HealthSync.request(LobbyProtocol.Action.FACILITY, choice, Integer.toString(menu.token()));
                    m_7379_();
                });
                button.fit = true;
                m_142416_(button);
            }
        }

        @Override public void m_88315_(GuiGraphics g, int mx, int my, float tick) {
            g.m_280509_(x - 6, y - 6, x + width + 6, y + 34 + 21 * menu.options().size(), 0xe0000000);
            ProfileCard.fit(g, f_96547_, menu.radio() ? "Точка связи" : "Распределение питания", x, y, width, 0xffffffff);
            ProfileCard.fit(g, f_96547_, menu.heading(), x, y + 13, width, 0xffb7b7b7);
            super.m_88315_(g, mx, my, tick);
        }

        @Override public boolean m_7043_() { return false; }
    }
}
