package lockdown;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import lockdown.updater.SignedRelease.Build;

final class UpdateScreen extends Screen {
    private final Screen parent;
    private final String version, address;
    private final ReleasePanel panel = new ReleasePanel();
    private Build build, installed;
    private int x, width;
    private boolean requested;

    UpdateScreen(Screen parent, String version, String address) {
        super(Component.m_237113_("Обновление Lockdown"));
        this.parent = parent;
        this.version = version;
        this.address = address;
    }

    @Override protected void m_7856_() {
        x = Math.max(12, (f_96543_ - 390) / 2);
        width = f_96543_ - 2 * x;
        build = ModUpdates.find(version);
        installed = ModUpdates.ready();
        var note = ReleaseNotes.notes().stream().filter(r -> r.version().equals(version)).findFirst().orElse(null);
        panel.layout(f_96547_, note, x, 38, width, f_96544_ - 112);
        var back = new LobbyScreen.FlatButton(x, f_96544_ - 31, 56, "Назад", false, this::m_7379_);
        m_142416_(back);
        if (build == null || !ModUpdates.dependencies(build).isEmpty()) return;
        boolean ready = build.equals(installed);
        String label = ready ? ModUpdates.canRestart() ? "Перезапустить" : "Установить после выхода"
                : address == null ? "Скачать" : "Скачать и перезапустить";
        var apply = new LobbyScreen.FlatButton(x + 62, f_96544_ - 31, width - 62, label, true, () -> {
            if (ready) ModUpdates.install(f_96541_, build, address);
            else {
                requested = address != null;
                ModUpdates.download(f_96541_, build);
            }
        });
        apply.fit = true;
        m_142416_(apply);
    }

    @Override public void m_86600_() {
        if (build != ModUpdates.find(version) || installed != ModUpdates.ready()) {
            m_169413_();
            m_7856_();
            if (requested && build != null && build.equals(installed)) {
                requested = false;
                ModUpdates.install(f_96541_, build, address);
            }
        }
    }

    @Override public void m_88315_(GuiGraphics g, int mx, int my, float tick) {
        g.m_280509_(0, 0, f_96543_, f_96544_, 0xff13171a);
        LobbyBackground.render(g, f_96543_, f_96544_, 0xff13171a);
        g.m_280509_(x - 6, 12, x + width + 6, f_96544_ - 8, 0xd411161a);
        ProfileCard.fit(g, f_96547_, "Changed: Lockdown · " + version, x, 21, width, LobbyScreen.LIGHT);
        panel.render(g, f_96547_, mx, my);
        String status = build == null ? "Нет подписанной сборки этой версии в официальном каталоге" : ModUpdates.dependencies(build);
        if (status.isEmpty()) status = ModUpdates.notice();
        if (status.isEmpty() && build != null && build.equals(installed) && !ModUpdates.canRestart())
            status = "После закрытия запустите игру через лаунчер";
        ProfileCard.fit(g, f_96547_, status, x, f_96544_ - 63, width, LobbyScreen.MUTED);
        if (MatchReturn.remaining() > 0) ProfileCard.fit(g, f_96547_, MatchReturn.countdown(), x,
                f_96544_ - 49, width, LobbyScreen.LIGHT);
        super.m_88315_(g, mx, my, tick);
    }

    @Override public boolean m_6050_(double x, double y, double delta) { return panel.wheel(x, y, delta); }
    @Override public boolean m_6375_(double x, double y, int button) {
        return button == 0 && panel.click(f_96541_, this, x, y) || super.m_6375_(x, y, button);
    }
    @Override public void m_7379_() { f_96541_.m_91152_(parent); }
    @Override public boolean m_7043_() { return false; }
}
