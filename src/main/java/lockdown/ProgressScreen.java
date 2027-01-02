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
        var box = MenuFrame.dock(this);
        int width = box.menuWidth() - 10;
        int left = box.left() + 5;
        int y = box.top() + 5;
        for (var mode : new WorldStats.Mode[]{WorldStats.Mode.WORLD, WorldStats.Mode.PLAYER, WorldStats.Mode.MOD}) {
            var button = new LobbyScreen.FlatButton(left, y, width, mode.label, mode == PlayerProgress.mode, () -> {
                HealthSync.request(LobbyProtocol.Action.SAVE_MODE, mode.ordinal(), "");
                if (!first) m_7379_();
            });
            button.fit = true;
            m_142416_(button);
            y += box.step(4);
        }
        if (!first) MenuFrame.nav(box, m_142416_(MenuFrame.action(MenuFrame.label("gui.back"), false, this::m_7379_)), 3, 4);
    }

    @Override
    public void m_88315_(GuiGraphics g, int x, int y, float partial) {
        var box = MenuFrame.dock(this);
        MenuFrame.frame(this, g, f_96547_, m_96636_());
        String[] descriptions = {"Отдельный профиль для этого мира", "Переносится вместе с файлом игрока",
                "Общий профиль сервиса Changed: Lockdown"};
        for (int i = 0; i < descriptions.length; i++)
            ProfileCard.fit(g, f_96547_, descriptions[i], box.x() + 8, box.top() + 24 + i * 18, box.width() - 16, LobbyScreen.MUTED);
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
