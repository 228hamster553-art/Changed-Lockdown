package lockdown;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class DeviceScreen extends Screen {
    private static final int WHITE = 0xfff3f3f3, GREY = 0xffa0a0a0, DARK = 0xff282828, RED = 0xffff5454;
    private static final int WIDTH = 224, HEIGHT = 172;
    private static final int REPAIR_CELL = 12, CONTACT_CELL = 16;
    final int id;
    private int x, y;

    DeviceScreen(int id) {
        super(Component.m_237113_("Панель управления"));
        this.id = id;
    }

    @Override protected void m_7856_() {
        x = (f_96543_ - WIDTH) / 2;
        y = (f_96544_ - HEIGHT) / 2;
    }

    @Override public boolean m_7043_() { return false; }

    @Override public void m_7861_() {
        var hud = HealthSync.clientDevice();
        if (hud.id() == id && hud.screen() && f_96541_.f_91074_ != null) DeviceDisplay.send(hud, DeviceGame.CANCEL);
    }

    @Override public boolean m_7933_(int key, int scan, int modifiers) {
        if (f_96541_.f_91066_.f_92090_.m_90832_(key, scan)) {
            m_7379_();
            return true;
        }
        return super.m_7933_(key, scan, modifiers);
    }

    @Override public boolean m_6375_(double mouseX, double mouseY, int button) {
        var hud = HealthSync.clientDevice();
        if (button != 0 || hud.id() != id) return false;
        int px = (int) mouseX - x, py = (int) mouseY - y;
        if (hud.kind() == DeviceGame.Kind.PANEL) {
            if (py >= 28 && py < 127 && (py - 28) % 33 < 18 && px >= 85 && px < 214) {
                int row = (py - 28) / 33;
                int mode = (px - 85) / 43;
                if ((px - 85) % 43 < 41) DeviceDisplay.send(hud, DeviceGame.CELL + row * 3 + mode);
            } else if (px >= 108 && px < 214 && py >= 146 && py < 165) {
                DeviceDisplay.send(hud, DeviceGame.CONFIRM);
            }
        } else if (hud.kind() == DeviceGame.Kind.LIFT) {
            if (px >= 108 && px < 204 && py >= 146 && py < 165 && hud.progress() == 7) {
                DeviceDisplay.send(hud, DeviceGame.CONFIRM);
            } else if (px >= 112 && px < 112 + REPAIR_CELL * LiftBoard.WIDTH && py >= 20 && py < 140) {
                int row = (py - 20) / 40;
                int local = (py - 20) % 40;
                if (local < REPAIR_CELL * LiftBoard.REPAIR_ROWS) {
                    int index = (row * LiftBoard.REPAIR_ROWS + local / REPAIR_CELL) * LiftBoard.WIDTH + (px - 112) / REPAIR_CELL;
                    DeviceDisplay.send(hud, DeviceGame.CELL + index);
                }
            }
        } else if (hud.selection() < 0) {
            if (px >= 12 && px < WIDTH - 12 && py >= 34 && py < 133 && (py - 34) % 33 < 29) {
                DeviceDisplay.send(hud, DeviceGame.LINE + (py - 34) / 33);
            }
        } else if (px >= 56 && px < 56 + LiftBoard.WIDTH * CONTACT_CELL && py >= 25 && py < 25 + LiftBoard.HEIGHT * CONTACT_CELL) {
            int index = (py - 25) / CONTACT_CELL * LiftBoard.WIDTH + (px - 56) / CONTACT_CELL;
            DeviceDisplay.send(hud, DeviceGame.CELL + index);
        }
        return true;
    }

    @Override public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        var hud = HealthSync.clientDevice();
        if (hud.id() != id || !hud.screen()) return;
        graphics.m_280509_(x, y, x + WIDTH, y + HEIGHT, 0xee090909);
        if (hud.kind() == DeviceGame.Kind.PANEL) water(graphics, hud);
        else if (hud.kind() == DeviceGame.Kind.LIFT) repair(graphics, hud);
        else if (hud.selection() < 0) choose(graphics, mouseX, mouseY);
        else sabotage(graphics, hud);
        String time = (hud.remaining() + 19) / 20 + " с";
        graphics.m_280488_(f_96547_, time, x + WIDTH - 10 - f_96547_.m_92895_(time), y + 6, WHITE);
        String cancel = BindingLabel.of(f_96541_.f_91066_.f_92090_) + " — отмена";
        graphics.m_280488_(f_96547_, f_96547_.m_92895_(cancel) > 90 ? "Esc — отмена" : cancel, x + 10, y + 151, GREY);
    }

    private void water(GuiGraphics graphics, DeviceGame.Hud hud) {
        boolean tripped = hud.fault() < 0;
        boolean overloaded = hud.progress() > WaterPanel.CAPACITY;
        String load = "Сеть · " + hud.progress() + "/" + WaterPanel.CAPACITY;
        graphics.m_280488_(f_96547_, load, x + 10, y + 6, overloaded || tripped ? RED : WHITE);
        graphics.m_280488_(f_96547_, "Безопасно < " + WaterPanel.SAFE + "%", x + 86, y + 6, GREY);
        boolean safe = !overloaded && !tripped;
        for (int row = 0; row < WaterPanel.COUNT; row++) {
            int top = y + 28 + row * 33;
            int level = hud.cells()[row];
            int color = level >= WaterPanel.SAFE ? RED : WHITE;
            safe &= level < WaterPanel.SAFE;
            graphics.m_280488_(f_96547_, "Отсек " + (row + 1), x + 10, top + 1, WHITE);
            String percent = level + "%";
            graphics.m_280488_(f_96547_, percent, x + 78 - f_96547_.m_92895_(percent), top + 1, color);
            graphics.m_280509_(x + 10, top + 13, x + 78, top + 18, DARK);
            graphics.m_280509_(x + 10, top + 13, x + 10 + level * 68 / 100, top + 18, color);
            int threshold = x + 10 + WaterPanel.SAFE * 68 / 100;
            graphics.m_280509_(threshold, top + 11, threshold + 1, top + 20, WHITE);
            for (int mode = 0; mode < 3; mode++) {
                int left = x + 85 + mode * 43;
                boolean selected = hud.cells()[row + WaterPanel.COUNT] == mode;
                graphics.m_280509_(left, top, left + 41, top + 18, selected ? WHITE : DARK);
                String label = switch (mode) {
                    case WaterPanel.OFF -> "Выкл";
                    case WaterPanel.NORMAL -> "Обычн.";
                    default -> "Усил.";
                };
                graphics.m_280137_(f_96547_, label, left + 20, top + 5, selected ? DARK : GREY);
            }
        }
        boolean ready = safe;
        int tenths = ((WaterPanel.TRIP_TICKS - hud.fault()) * HealthSync.lobby.rules().pace() + 2) / 2;
        String hint = tripped ? "Защита сработала" : overloaded ? "Перегрузка · " + tenths / 10 + "," + tenths % 10 + " с"
                : ready ? "Включите рубильник" : "ЛКМ · режим насоса";
        graphics.m_280488_(f_96547_, hint, x + 10, y + 128, tripped || overloaded ? RED : ready ? WHITE : GREY);
        String progress = "Ремонт · " + hud.step() + "%";
        graphics.m_280488_(f_96547_, progress, x + WIDTH - 10 - f_96547_.m_92895_(progress), y + 128, WHITE);
        graphics.m_280509_(x + 108, y + 146, x + 214, y + 165, ready || tripped ? 0xff484848 : DARK);
        graphics.m_280137_(f_96547_, tripped ? "Сброс защиты" : "Рубильник", x + 161, y + 151, ready || tripped ? WHITE : GREY);
    }

    private void repair(GuiGraphics graphics, DeviceGame.Hud hud) {
        graphics.m_280488_(f_96547_, "Ремонт лифта · ЛКМ", x + 10, y + 6, WHITE);
        for (var line : LiftBoard.Line.values()) {
            int row = line.ordinal(), top = y + 20 + row * 40;
            boolean connected = (hud.progress() & 1 << row) != 0;
            boolean damaged = hud.selection() == row;
            int color = damaged ? RED : connected ? WHITE : GREY;
            graphics.m_280488_(f_96547_, line.label, x + 10, top + 8, color);
            graphics.m_280488_(f_96547_, damaged ? "Повреждена" : connected ? "Подключена" : "Разрыв", x + 10, top + 19, color);
            int center = top + REPAIR_CELL + REPAIR_CELL / 2;
            graphics.m_280509_(x + 105, center - 2, x + 112, center + 2, color);
            graphics.m_280509_(x + 196, center - 2, x + 203, center + 2, color);
            for (int i = 0; i < LiftBoard.REPAIR_ROWS * LiftBoard.WIDTH; i++) {
                int cell = hud.cells()[row * LiftBoard.REPAIR_ROWS * LiftBoard.WIDTH + i];
                int left = x + 112 + i % LiftBoard.WIDTH * REPAIR_CELL;
                int cy = top + i / LiftBoard.WIDTH * REPAIR_CELL;
                drawCell(graphics, left, cy, REPAIR_CELL, cell, color);
            }
        }
        boolean ready = hud.progress() == 7;
        graphics.m_280509_(x + 108, y + 146, x + 204, y + 165, ready ? 0xff484848 : DARK);
        graphics.m_280137_(f_96547_, "Проверка", x + 156, y + 151, ready ? WHITE : GREY);
    }

    private void choose(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.m_280488_(f_96547_, "Саботаж · выберите линию", x + 10, y + 10, WHITE);
        for (var line : LiftBoard.Line.values()) {
            int top = y + 34 + line.ordinal() * 33;
            boolean hovered = mouseX >= x + 12 && mouseX < x + WIDTH - 12 && mouseY >= top && mouseY < top + 29;
            graphics.m_280509_(x + 12, top, x + WIDTH - 12, top + 29, hovered ? 0xff454545 : DARK);
            graphics.m_280488_(f_96547_, line.label, x + 18, top + 4, WHITE);
            graphics.m_280488_(f_96547_, line.effect(HealthSync.lobby.rules()), x + 18, top + 16, GREY);
        }
    }

    private void sabotage(GuiGraphics graphics, DeviceGame.Hud hud) {
        var line = LiftBoard.Line.values()[hud.selection()];
        String heading = line.label;
        graphics.m_280137_(f_96547_, heading, x + WIDTH / 2, y + 8, WHITE);
        for (int i = 0; i < hud.cells().length; i++) {
            int cell = hud.cells()[i];
            int left = x + 56 + i % LiftBoard.WIDTH * CONTACT_CELL;
            int top = y + 25 + i / LiftBoard.WIDTH * CONTACT_CELL;
            boolean protection = (cell & LiftBoard.PROTECTED) != 0;
            int color = protection && hud.fault() > 0 ? RED : (cell & LiftBoard.CONNECTED) != 0 ? WHITE : GREY;
            drawCell(graphics, left, top, CONTACT_CELL, cell, color);
            if (protection) graphics.m_280137_(f_96547_, "×", left + 8, top + 4, color);
        }
        graphics.m_280488_(f_96547_, "Вход", x + 17, y + 77, WHITE);
        graphics.m_280488_(f_96547_, "Узел", x + 174, y + 77, WHITE);
        String hint = hud.fault() > 0 ? "Защита сработала" : "ЛКМ · по линии, избегайте ×";
        graphics.m_280137_(f_96547_, hint, x + WIDTH / 2, y + 138, hud.fault() > 0 ? RED : GREY);
    }

    private static void drawCell(GuiGraphics graphics, int left, int top, int size, int cell, int color) {
        if (cell == 0) return;
        int cx = left + size / 2, cy = top + size / 2;
        graphics.m_280509_(left + 1, top + 1, left + size - 1, top + size - 1, DARK);
        if ((cell & LiftBoard.UP) != 0) graphics.m_280509_(cx - 1, top, cx + 1, cy, color);
        if ((cell & LiftBoard.DOWN) != 0) graphics.m_280509_(cx - 1, cy, cx + 1, top + size, color);
        if ((cell & LiftBoard.LEFT) != 0) graphics.m_280509_(left, cy - 1, cx, cy + 1, color);
        if ((cell & LiftBoard.RIGHT) != 0) graphics.m_280509_(cx, cy - 1, left + size, cy + 1, color);
        graphics.m_280509_(cx - 2, cy - 2, cx + 2, cy + 2, color);
    }
}
