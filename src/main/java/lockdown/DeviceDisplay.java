package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Options;

final class DeviceDisplay {
    private static final int WHITE = 0xffeeeeee, GREY = 0xff999999, DARK = 0xff414141;
    private static int previousDirection;

    static void input(Minecraft client) {
        var hud = HealthSync.clientDevice();
        if (!hud.active()) {
            previousDirection = 0;
            return;
        }
        var keys = client.f_91066_;
        if (client.f_91080_ != null || keys.f_92090_.m_90857_()) {
            send(hud, DeviceGame.CANCEL);
            return;
        }
        boolean left = keys.f_92086_.m_90859_();
        boolean right = keys.f_92088_.m_90859_();
        boolean up = keys.f_92085_.m_90859_();
        boolean down = keys.f_92087_.m_90859_();
        boolean confirm = keys.f_92089_.m_90859_();
        int action = switch (hud.stage()) {
            case VALVE, BALANCE -> confirm && hud.stage() == DeviceGame.Stage.VALVE ? DeviceGame.CONFIRM
                    : keys.f_92086_.m_90857_() ? DeviceGame.PRESS_LEFT
                    : keys.f_92088_.m_90857_() ? DeviceGame.PRESS_RIGHT : DeviceGame.HOLD;
            case CLAMP -> keys.f_92089_.m_90857_() ? DeviceGame.PRESS_SPACE : DeviceGame.HOLD;
            default -> left ? DeviceGame.LEFT : right ? DeviceGame.RIGHT : up ? DeviceGame.UP
                    : down ? DeviceGame.DOWN : confirm ? DeviceGame.CONFIRM : DeviceGame.HOLD;
        };
        boolean pressing = action >= DeviceGame.PRESS_LEFT;
        if (action != previousDirection || (action != DeviceGame.HOLD && !pressing) || client.f_91074_.f_19797_ % 4 == 0) {
            send(hud, action);
        }
        previousDirection = pressing ? action : DeviceGame.HOLD;
    }

    static String key(Options keys, int action) {
        return (switch (action) {
            case DeviceGame.LEFT -> keys.f_92086_;
            case DeviceGame.RIGHT -> keys.f_92088_;
            case DeviceGame.UP -> keys.f_92085_;
            case DeviceGame.DOWN -> keys.f_92087_;
            default -> keys.f_92089_;
        }).m_90863_().getString();
    }

    private static void send(DeviceGame.Hud hud, int action) {
        HealthSync.request(LobbyProtocol.Action.DEVICE, action, Integer.toString(hud.id()));
    }

    static void render(Minecraft client, GuiGraphics graphics, int width, int height) {
        var hud = HealthSync.clientDevice();
        if (!hud.active() || client.f_91080_ != null) return;
        int x = width / 2, y = height / 2 + 19;
        var keys = client.f_91066_;
        String sides = key(keys, DeviceGame.LEFT) + " / " + key(keys, DeviceGame.RIGHT);
        String space = key(keys, DeviceGame.CONFIRM);
        String title = switch (hud.stage()) {
            case CODE -> hud.remaining() > DeviceGame.CODE_TIME ? "Запомните порядок" : "Введите код · " + (hud.remaining() + 19) / 20 + " с";
            case RELAY -> "Реле · " + key(keys, hud.selection()) + " в белой зоне";
            case VALVE -> "Вентиль · " + (hud.remaining() + 19) / 20 + " с";
            case BALANCE -> "Стабилизация · " + hud.progress() * 100 / DeviceGame.BALANCE_TICKS + "%";
            case WIRE -> "Провод " + (hud.target() + 1) + " · выбран " + (hud.selection() + 1);
            case CLAMP -> hud.kind() == DeviceGame.Kind.CABLES ? "Последний провод" : "Перекрытие потока";
        };
        String hint = switch (hud.stage()) {
            case CODE -> "По порядку · " + hud.progress() + "/" + DeviceGame.CODE_SIZE;
            case RELAY -> "Нажмите при совпадении";
            case VALVE -> sides + " · остановите и нажмите " + space;
            case BALANCE -> sides + " · удерживайте в зоне";
            case WIRE -> sides + " · " + space + " в белой зоне";
            case CLAMP -> "Зажмите " + space + " · отпустите в зоне";
        };
        if (hud.fault() > 0) hint = hud.kind() == DeviceGame.Kind.LIFT || hud.kind() == DeviceGame.Kind.PANEL
                ? "Сбой · повторите этап" : "Сбой · начните заново";
        String cancel = keys.f_92090_.m_90863_().getString() + " — отмена";
        int half = Math.max(79, Math.max(client.f_91062_.m_92895_(title), client.f_91062_.m_92895_(hint)) / 2 + 9);
        y = Math.min(y, height - 76);
        graphics.m_280509_(x - half, y, x + half, y + 66, 0xd0121212);
        graphics.m_280137_(client.f_91062_, title, x, y + 5, WHITE);
        graphics.m_280137_(client.f_91062_, hint, x, y + 37, hud.fault() > 0 ? WHITE : GREY);
        graphics.m_280137_(client.f_91062_, cancel, x, y + 51, GREY);
        if (hud.stage() == DeviceGame.Stage.CODE) {
            for (int i = 0; i < DeviceGame.CODE_SIZE; i++) {
                int center = x - 42 + i * 28;
                boolean showing = hud.remaining() > DeviceGame.CODE_TIME;
                String value = showing ? key(keys, DeviceGame.symbol(hud.code(), i)) : i < hud.progress() ? "✓" : "·";
                graphics.m_280509_(center - 12, y + 17, center + 12, y + 31, i < hud.progress() ? GREY : DARK);
                graphics.m_280137_(client.f_91062_, value, center, y + 20, WHITE);
            }
            return;
        }
        int target = hud.stage() == DeviceGame.Stage.WIRE ? 50 : hud.target();
        int tolerance = switch (hud.stage()) {
            case RELAY -> DeviceGame.RELAY_TOLERANCE;
            case WIRE -> DeviceGame.WIRE_TOLERANCE;
            case VALVE -> DeviceGame.VALVE_TOLERANCE;
            case BALANCE -> DeviceGame.BALANCE_TOLERANCE;
            case CLAMP -> hud.kind() == DeviceGame.Kind.VALVE ? DeviceGame.CLAMP_TOLERANCE : 6;
            default -> 0;
        };
        meter(graphics, x, y + 24, hud.cursor(), target, tolerance);
    }

    private static void meter(GuiGraphics graphics, int x, int y, int cursor, int target, int tolerance) {
        int start = x - 50;
        graphics.m_280509_(start, y - 2, start + 101, y + 2, DARK);
        graphics.m_280509_(start + target - tolerance, y - 3, start + target + tolerance + 1, y + 3, WHITE);
        int mark = start + cursor;
        graphics.m_280509_(mark - 1, y - 6, mark + 2, y + 6, WHITE);
        graphics.m_280509_(mark, y - 3, mark + 1, y + 3, 0xff141414);
    }

    private DeviceDisplay() {}
}
