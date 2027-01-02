package lockdown;

import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.gui.screens.controls.ControlsScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ScreenEvent;

final class VanillaSettingsScreen extends Screen {
    private static final List<String> LABELS = List.of("options.video", "options.sounds", "options.language",
            "options.controls", "options.accessibility.title", "options.resourcepack", "lockdown.settings.general");
    private record View(Screen screen, int category) {}

    private final Screen previous;
    private final ArrayDeque<View> parents = new ArrayDeque<>();
    private Screen content;
    private int category;
    private int panelX, panelY, panelWidth, panelHeight, contentWidth, contentHeight;
    private float scale;
    private boolean contentFocus;

    VanillaSettingsScreen(Screen previous) {
        super(Component.m_237115_("options.title"));
        this.previous = previous;
    }

    @Override protected void m_7856_() {
        var box = MenuFrame.dock(this);
        panelX = box.x();
        panelY = box.top();
        panelWidth = box.width();
        panelHeight = box.height();
        scale = Math.min(1, Math.min(panelWidth / 322f, panelHeight / 220f));
        contentWidth = (int) Math.floor(panelWidth / scale);
        contentHeight = (int) Math.floor(panelHeight / scale);

        for (int i = 0; i < LABELS.size(); i++) {
            int index = i;
            MenuFrame.nav(box, m_142416_(MenuFrame.action(MenuFrame.label(LABELS.get(i)), i == category,
                    () -> choose(index))), i, LABELS.size() + 1);
        }
        MenuFrame.nav(box, m_142416_(MenuFrame.action(MenuFrame.label("gui.back"), false, this::m_7379_)),
                LABELS.size(), LABELS.size() + 1);
        if (content == null) content = section(category);
        content.m_6575_(f_96541_, contentWidth, contentHeight);
    }

    private Screen section(int index) {
        var options = f_96541_.f_91066_;
        List<Supplier<Screen>> choices = List.of(
                () -> new VideoSettingsScreen(this, options),
                () -> new SoundOptionsScreen(this, options),
                () -> new LanguageSelectScreen(this, options, f_96541_.m_91102_()),
                () -> new ControlsScreen(this, options),
                () -> new AccessibilityOptionsScreen(this, options),
                () -> new PackSelectionScreen(f_96541_.m_91099_(), repo -> {
                    options.m_92145_(repo);
                    f_96541_.m_91152_(this);
                }, f_96541_.m_245161_(), Component.m_237115_("resourcePack.title")),
                () -> new OptionsScreen(this, options) {});
        return choices.get(index).get();
    }

    private void choose(int index) {
        parents.clear();
        replace(section(index), index);
    }

    private void replace(Screen screen, int index) {
        if (content != null) content.m_7861_();
        content = screen;
        category = index;
        contentFocus = false;
        m_6574_(f_96541_, f_96543_, f_96544_);
    }

    static boolean navigate(ScreenEvent.Opening event) {
        if (!(event.getCurrentScreen() instanceof VanillaSettingsScreen settings)) return false;
        return settings.route(event);
    }

    boolean route(ScreenEvent.Opening event) {
        var settings = this;
        var target = event.getNewScreen();
        if (target == settings) {
            event.setCanceled(true);
            if (!settings.parents.isEmpty()) settings.back();
            else settings.leave();
            return true;
        }
        int index = settings.category;
        if (target instanceof VideoSettingsScreen) index = 0;
        else if (target instanceof SoundOptionsScreen) index = 1;
        else if (target instanceof LanguageSelectScreen) index = 2;
        else if (target instanceof ControlsScreen) index = 3;
        else if (target instanceof AccessibilityOptionsScreen) index = 4;
        else if (target instanceof PackSelectionScreen) index = 5;
        if (target == null || target == settings.previous
                || !(target instanceof OptionsSubScreen || target instanceof PackSelectionScreen)) return false;
        event.setCanceled(true);
        var parent = settings.parents.peek();
        if (parent != null && target == parent.screen()) settings.back();
        else {
            settings.parents.push(new View(settings.content, settings.category));
            settings.replace(target, index);
        }
        return true;
    }

    private void back() {
        var view = parents.pop();
        replace(view.screen(), view.category());
    }

    @Override public void m_88315_(GuiGraphics g, int x, int y, float ticks) {
        ScreenTheme.background(this, g);
        var pose = g.m_280168_();
        if (ScreenTheme.pane() == null) MenuFrame.brand(g, f_96547_, 12, panelY);
        super.m_88315_(g, x, y, ticks);
        g.m_280588_(panelX, panelY, panelX + panelWidth, panelY + panelHeight);
        pose.m_85836_();
        pose.m_252880_(panelX, panelY, 0);
        pose.m_85841_(scale, scale, 1);
        ScreenTheme.beginPane(panelX, panelY, scale);
        try {
            content.m_280264_(g, (int) Math.floor(localX(x)), (int) Math.floor(localY(y)), ticks);
        } finally {
            ScreenTheme.endPane();
            pose.m_85849_();
            g.m_280618_();
        }
    }

    private double localX(double x) { return (x - panelX) / scale; }
    private double localY(double y) { return (y - panelY) / scale; }

    private boolean inPanel(double x, double y) {
        return x >= panelX && x < panelX + panelWidth && y >= panelY && y < panelY + panelHeight;
    }

    @Override public boolean m_6375_(double x, double y, int button) {
        contentFocus = inPanel(x, y);
        return contentFocus ? content.m_6375_(localX(x), localY(y), button) : super.m_6375_(x, y, button);
    }

    @Override public boolean m_6348_(double x, double y, int button) {
        return contentFocus ? content.m_6348_(localX(x), localY(y), button) : super.m_6348_(x, y, button);
    }

    @Override public boolean m_7979_(double x, double y, int button, double dx, double dy) {
        return contentFocus ? content.m_7979_(localX(x), localY(y), button, dx / scale, dy / scale)
                : super.m_7979_(x, y, button, dx, dy);
    }

    @Override public boolean m_6050_(double x, double y, double amount) {
        return inPanel(x, y) && content.m_6050_(localX(x), localY(y), amount);
    }

    @Override public boolean m_7933_(int key, int scan, int mods) {
        if ((contentFocus || key == 256) && content.m_7933_(key, scan, mods)) return true;
        return super.m_7933_(key, scan, mods);
    }

    @Override public boolean m_7920_(int key, int scan, int mods) {
        return contentFocus && content.m_7920_(key, scan, mods);
    }

    @Override public boolean m_5534_(char value, int mods) {
        return contentFocus && content.m_5534_(value, mods);
    }

    @Override public void m_86600_() { content.m_86600_(); }

    @Override public void m_7379_() {
        if (parents.isEmpty()) leave();
        else back();
    }

    private void leave() {
        f_96541_.f_91066_.m_92140_();
        f_96541_.m_91152_(previous);
    }

    @Override public void m_7861_() { if (content != null) content.m_7861_(); }
}
