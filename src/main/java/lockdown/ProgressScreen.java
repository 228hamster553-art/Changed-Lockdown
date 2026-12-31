package lockdown;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class ProgressScreen extends Screen {
    private final Screen previous;
    private final boolean first;

    ProgressScreen(Screen previous) {
        super(Component.m_237113_("Сохранения мира"));
        this.previous = previous;
        first = PlayerProgress.mode == WorldStats.Mode.UNSET;
    }

    @Override
    protected void m_7856_() {
        int left = f_96543_ / 2 - 140;
        int y = f_96544_ / 2 - 44;
        for (var mode : new WorldStats.Mode[]{WorldStats.Mode.WORLD, WorldStats.Mode.PLAYER}) {
            var button = new LobbyScreen.FlatButton(left, y, 280, mode.label, mode == PlayerProgress.mode, () -> {
                HealthSync.request(LobbyProtocol.Action.SAVE_MODE, mode.ordinal(), "");
                if (!first) m_7379_();
            });
            m_142416_(button);
            y += 44;
        }
    }

    @Override
    public void m_88315_(GuiGraphics g, int x, int y, float partial) {
        g.m_280509_(0, 0, f_96543_, f_96544_, 0xff101214);
        int cx = f_96543_ / 2, top = f_96544_ / 2 - 44;
        g.m_280137_(f_96547_, "Где хранить прогресс игроков?", cx, top - 28, LobbyScreen.LIGHT);
        g.m_280137_(f_96547_, "Отдельный профиль для этого мира", cx, top + 22, LobbyScreen.MUTED);
        g.m_280137_(f_96547_, "Общий профиль игрока для всех таких миров", cx, top + 66, LobbyScreen.MUTED);
        g.m_280137_(f_96547_, "Режим действует для всех игроков мира", cx, top + 94, LobbyScreen.MUTED);
        super.m_88315_(g, x, y, partial);
    }

    @Override
    public void m_86600_() {
        if (first && PlayerProgress.mode != WorldStats.Mode.UNSET) f_96541_.m_91152_(previous);
    }

    @Override
    public void m_7379_() {
        if (!first) f_96541_.m_91152_(previous);
    }

    @Override public boolean m_7043_() { return false; }
}
