package lockdown;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

final class MelodyScreen extends Screen {
    private static final int WIDTH = 132;
    private static final int ROW = 15;
    private static final int WHITE = 0xffeeeeee;
    private static final int GRAY = 0xffa4a4a4;
    private MelodyState.Track track;
    private MelodyState.Difficulty difficulty;
    private int radius;
    private int selected;

    MelodyScreen() {
        super(Component.m_237113_("Бумбокс"));
        var state = MelodyClient.state();
        track = state.track();
        difficulty = state.difficulty();
        radius = state.radius();
    }

    private int left() { return (f_96543_ - WIDTH) / 2; }
    private int top() { return f_96544_ / 2 + 10; }
    private int rows() { return track == MelodyState.Track.SPEED ? 3 : 2; }

    private int rowAt(double x, double y) {
        if (x < left() || x >= left() + WIDTH || y < top()) return -1;
        int row = (int) (y - top()) / ROW;
        return row <= rows() ? row : -1;
    }

    private void change(int step) {
        switch (selected) {
            case 0 -> {
                var tracks = MelodyState.Track.values();
                track = tracks[Math.floorMod(track.ordinal() + step, tracks.length)];
            }
            case 1 -> {
                var levels = MelodyState.Difficulty.values();
                difficulty = levels[Math.floorMod(difficulty.ordinal() + step, levels.length)];
            }
            case 2 -> radius = Math.max(10, Math.min(40, radius + step * 2));
        }
    }

    @Override public boolean m_6050_(double x, double y, double amount) {
        int row = rowAt(x, y);
        if (row >= 0 && row < rows()) selected = row;
        if (amount != 0) change(amount > 0 ? -1 : 1);
        return true;
    }

    @Override public boolean m_6375_(double x, double y, int button) {
        int row = rowAt(x, y);
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            apply(true);
        } else if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && row >= 0) {
            if (row == rows()) apply(x >= f_96543_ / 2);
            else {
                selected = row;
                change(x < left() + 18 ? -1 : 1);
            }
        }
        return true;
    }

    @Override public boolean m_7933_(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            selected = Math.floorMod(selected + (key == GLFW.GLFW_KEY_UP ? -1 : 1), rows());
        } else if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            change(key == GLFW.GLFW_KEY_LEFT ? -1 : 1);
        } else if (key == GLFW.GLFW_KEY_ENTER || LobbyClient.SURVIVOR_ABILITY.m_90832_(key, scan)) {
            apply(true);
        } else if (LobbyClient.MELODY_SETUP.m_90832_(key, scan)) {
            apply(false);
        } else return super.m_7933_(key, scan, modifiers);
        return true;
    }

    private void apply(boolean start) {
        HealthSync.request(LobbyProtocol.Action.MELODY_SELECT,
                track.ordinal() * MelodyState.Difficulty.values().length + difficulty.ordinal(),
                Integer.toString(radius));
        if (start && MelodyClient.state().cooldown() == 0) HealthSync.request(LobbyProtocol.Action.ABILITY, 0, "");
        m_7379_();
    }

    @Override public boolean m_7043_() { return false; }

    @Override public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        int x = left(), y = top();
        int hover = rowAt(mouseX, mouseY);
        if (hover >= 0 && hover < rows()) selected = hover;
        double range = track.radius(radius, difficulty);
        String meters = range == (int) range ? Integer.toString((int) range) : Double.toString(range).replace('.', ',');
        String[] labels = {track.label, difficulty.label + (rows() == 2 ? " · " + meters + " м" : ""),
                "Радиус · " + meters + " м"};
        for (int i = 0; i < rows(); i++) {
            int line = y + i * ROW;
            boolean active = i == selected;
            graphics.m_280509_(x, line, x + WIDTH, line + ROW - 1, active ? 0xcd101010 : 0x9a101010);
            int color = active ? WHITE : GRAY;
            centered(graphics, labels[i], x + WIDTH / 2, line + 3, color);
            centered(graphics, "‹", x + 8, line + 3, color);
            centered(graphics, "›", x + WIDTH - 8, line + 3, color);
        }
        int bottom = y + rows() * ROW;
        int half = WIDTH / 2;
        graphics.m_280509_(x, bottom, x + WIDTH, bottom + ROW - 1, 0xb0101010);
        int cooldown = MelodyClient.state().cooldown();
        centered(graphics, "Сохранить", x + half / 2, bottom + 3, hover == rows() && mouseX < x + half ? WHITE : GRAY);
        centered(graphics, cooldown > 0 ? cooldown + " с" : "Включить",
                x + half + half / 2, bottom + 3, cooldown > 0 ? GRAY : WHITE);
    }

    private void centered(GuiGraphics graphics, String text, int x, int y, int color) {
        graphics.m_280488_(f_96547_, text, x - f_96547_.m_92895_(text) / 2, y, color);
    }
}
