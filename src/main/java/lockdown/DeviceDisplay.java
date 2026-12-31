package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Options;

final class DeviceDisplay {
    private static final int WHITE = 0xffeeeeee, GREY = 0xff999999, DARK = 0xff414141;
    static final int RED = 0xffff5353;

    static boolean scrollValve(double delta) {
        var hud = HealthSync.clientDevice();
        if (!hud.active() || hud.kind() != DeviceGame.Kind.VALVE) return false;
        if (hud.turningValve()) send(hud, delta > 0 ? DeviceGame.RIGHT : DeviceGame.LEFT);
        return true;
    }

    static void update(DeviceGame.Hud hud) {
        var client = Minecraft.m_91087_();
        if (client.f_91080_ instanceof DeviceScreen screen) {
            if (!hud.active() || !hud.screen() || screen.id != hud.id()) client.m_91152_(null);
        }
        if (hud.active() && hud.screen() && client.f_91074_ != null && client.f_91080_ == null) {
            client.m_91152_(new DeviceScreen(hud.id()));
        }
    }

    static void input(Minecraft client) {
        var hud = HealthSync.clientDevice();
        if (!hud.active()) return;
        var keys = client.f_91066_;
        if (keys.f_92090_.m_90857_() || (hud.screen() ? !(client.f_91080_ instanceof DeviceScreen) : client.f_91080_ != null)) {
            send(hud, DeviceGame.CANCEL);
            return;
        }
        if (client.f_91074_.f_19797_ % 4 == 0) send(hud, DeviceGame.HOLD);
    }

    static String key(Options keys, int action) {
        return BindingLabel.of(switch (action) {
            case DeviceGame.LEFT -> keys.f_92086_;
            case DeviceGame.RIGHT -> keys.f_92088_;
            default -> keys.f_92089_;
        });
    }

    static void send(DeviceGame.Hud hud, int action) {
        HealthSync.request(LobbyProtocol.Action.DEVICE, action, Integer.toString(hud.id()));
    }

    static void render(Minecraft client, GuiGraphics graphics, int width, int height) {
        var hud = HealthSync.clientDevice();
        if (!hud.active() || client.f_91080_ != null || hud.screen()) return;
        int x = width / 2;
        boolean blocked = hud.fault() > 0;
        String status = blocked ? "Сбой · −15% · " + (hud.fault() + 19) / 20 + " с" : "Ремонт";
        GeneratorDisplay.repairBar(client, graphics, x, height, status, hud.step(), blocked ? RED : WHITE);
        if (hud.turningValve()) valve(client, graphics, x, height / 2, hud);
    }

    private static void valve(Minecraft client, GuiGraphics graphics, int x, int y, DeviceGame.Hud hud) {
        int radius = GeneratorCheck.RADIUS;
        graphics.m_280509_(x - radius - 5, y - radius - 5, x + radius + 6, y + radius + 6, 0xd0121212);
        // Pressure runs from the bottom left up and across the top to the bottom right.
        for (int i = 0; i <= 100; i++) {
            boolean danger = i <= DeviceGame.DANGER || i >= 100 - DeviceGame.DANGER;
            boolean safe = Math.abs(i - hud.target()) <= DeviceGame.SAFE_WIDTH;
            int color = danger ? RED : safe ? WHITE : 0xff5f5f5f;
            int point = i * radius * 6 / 100 - radius * 3;
            GeneratorDisplay.mark(graphics, x, y, radius, point, safe ? 3 : 1, color);
        }
        int cursor = hud.cursor() * radius * 6 / 100 - radius * 3;
        GeneratorDisplay.mark(graphics, x, y, radius, cursor, 5, WHITE);
        GeneratorDisplay.mark(graphics, x, y, radius, cursor, 2, 0xff151515);
        var font = client.f_91062_;
        String direction = hud.code() == DeviceGame.LEFT ? "↓" : "↑";
        graphics.m_280137_(font, hud.cursor() + "% " + direction, x, y - 15, WHITE);
        graphics.m_280137_(font, "Колесо", x, y - 4, GREY);
        graphics.m_280137_(font, (hud.remaining() + 19) / 20 + " с", x, y + 7, hud.remaining() <= 40 ? RED : WHITE);
        graphics.m_280509_(x - 20, y + 19, x + 20, y + 22, DARK);
        graphics.m_280509_(x - 20, y + 19, x - 20 + hud.progress() * 40 / DeviceGame.SAFE_TICKS, y + 22, WHITE);
    }

    private DeviceDisplay() {}
}
