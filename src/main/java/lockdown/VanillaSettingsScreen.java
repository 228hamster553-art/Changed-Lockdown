package lockdown;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.controls.ControlsScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;

final class VanillaSettingsScreen extends Screen {
    private final Screen previous;
    private record Category(String key, Supplier<Screen> screen) {}

    VanillaSettingsScreen(Screen previous) {
        super(Component.m_237115_("options.title"));
        this.previous = previous;
    }

    @Override protected void m_7856_() {
        var options = f_96541_.f_91066_;
        var choices = List.of(
                new Category("options.video", () -> new VideoSettingsScreen(this, options)),
                new Category("options.sounds", () -> new SoundOptionsScreen(this, options)),
                new Category("options.language", () -> new LanguageSelectScreen(this, options, f_96541_.m_91102_())),
                new Category("options.controls", () -> new ControlsScreen(this, options)),
                new Category("options.accessibility.title", () -> new AccessibilityOptionsScreen(this, options)),
                new Category("options.resourcepack", () -> new PackSelectionScreen(f_96541_.m_91099_(), repo -> {
                    options.m_92145_(repo);
                    f_96541_.m_91152_(this);
                }, f_96541_.m_245161_(), Component.m_237115_("resourcePack.title"))),
                new Category("options.title", () -> new OptionsScreen(this, options) {}));
        int left = Math.max(12, f_96543_ / 12);
        int width = Math.min(175, f_96543_ / 2 - left);
        int step = Math.min(23, Math.max(17, (f_96544_ - 47) / 8));
        int top = Math.max(24, (f_96544_ - 8 * step) / 2);
        for (int i = 0; i < choices.size(); i++) {
            var choice = choices.get(i);
            m_142416_(new LobbyScreen.FlatButton(left, top + i * step, width, step - 2,
                    Component.m_237115_(choice.key()).getString(), false,
                    () -> f_96541_.m_91152_(choice.screen().get())));
        }
        m_142416_(new LobbyScreen.FlatButton(left, top + choices.size() * step, width, step - 2,
                Component.m_237115_("gui.back").getString(), false, this::m_7379_));
    }

    @Override public void m_88315_(GuiGraphics g, int x, int y, float ticks) {
        ScreenTheme.background(this, g);
        int left = f_96543_ / 2;
        float scale = Math.min(3, (f_96543_ - left - 12f) / f_96547_.m_92895_("Changed: Lockdown"));
        g.m_280168_().m_85836_();
        g.m_280168_().m_252880_(left, f_96544_ / 3f, 0);
        g.m_280168_().m_85841_(scale, scale, 1);
        g.m_280488_(f_96547_, "Changed: Lockdown", 0, 0, LobbyScreen.LIGHT);
        g.m_280168_().m_85849_();
        g.m_280430_(f_96547_, m_96636_(), left, f_96544_ / 3 + (int) (12 * scale), LobbyScreen.MUTED);
        super.m_88315_(g, x, y, ticks);
    }

    @Override public void m_7379_() {
        f_96541_.f_91066_.m_92140_();
        f_96541_.m_91152_(previous);
    }
}
