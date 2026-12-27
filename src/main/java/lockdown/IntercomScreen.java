package lockdown;

import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

final class IntercomScreen extends Screen {
    private static final int ROW = 20;
    private final Screen previous;
    private final IntercomMenu.Options options;
    private final LinkedHashSet<BlockPos> selected;
    private int page, x, y, width, height;

    private IntercomScreen(IntercomMenu.Options options, Screen previous) {
        super(Component.m_237113_("Интерком"));
        this.options = options;
        this.previous = previous;
        selected = new LinkedHashSet<>(options.selected());
    }

    static void open(IntercomMenu.Options options) {
        Minecraft client = Minecraft.m_91087_();
        if (client.f_91074_ == null) return;
        Screen previous = client.f_91080_;
        if (previous instanceof IntercomScreen old) previous = old.previous;
        client.m_91152_(new IntercomScreen(options, previous));
    }

    @Override
    protected void m_7856_() {
        m_169413_();
        int perPage = Math.max(1, Math.min(7, (f_96544_ - 82) / ROW));
        int maxPage = (options.speakers().size() - 1) / perPage;
        page = Math.min(page, maxPage);
        width = Math.min(290, f_96543_ - 16);
        height = 68 + Math.min(perPage, options.speakers().size()) * ROW;
        x = (f_96543_ - width) / 2;
        y = Math.max(3, (f_96544_ - height) / 2);
        int start = page * perPage;
        int end = Math.min(start + perPage, options.speakers().size());
        for (int i = start; i < end; i++) {
            BlockPos pos = options.speakers().get(i);
            boolean checked = selected.contains(pos);
            String label = (checked ? "✓ " : "□ ") + "Громкоговоритель " + (i + 1) + "  ·  "
                    + pos.m_123341_() + " " + pos.m_123342_() + " " + pos.m_123343_();
            button(x + 8, y + 34 + (i - start) * ROW, width - 16, label, checked, true, () -> {
                if (!selected.remove(pos)) selected.add(pos);
                m_7856_();
            });
        }
        int bottom = y + height - 23;
        if (maxPage > 0) {
            button(x + width - 54, y + 6, 20, "‹", false, page > 0, () -> { page--; m_7856_(); });
            button(x + width - 30, y + 6, 20, "›", false, page < maxPage, () -> { page++; m_7856_(); });
        }
        int split = (width - 20) / 2;
        button(x + 8, bottom, split, "Передавать", true, !selected.isEmpty(),
                () -> apply(List.copyOf(selected)));
        button(x + 12 + split, bottom, split, options.transmitting() ? "Выключить" : "Отмена", false, true,
                () -> { if (options.transmitting()) apply(List.of()); else m_7379_(); });
    }

    private void button(int x, int y, int width, String label, boolean selected, boolean enabled, Runnable action) {
        var button = new LobbyScreen.FlatButton(x, y, width, label, selected, action);
        button.f_93623_ = enabled;
        m_142416_(button);
    }

    private void apply(List<BlockPos> speakers) {
        HealthSync.chooseSpeakers(new IntercomMenu.Choice(options.token(), speakers));
        m_7379_();
    }

    @Override
    public void m_7379_() {
        f_96541_.m_91152_(previous);
    }

    @Override
    public boolean m_7043_() {
        return false;
    }

    @Override
    public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        var palette = LobbyScreen.palette();
        graphics.m_280509_(0, 0, f_96543_, f_96544_, 0x80000000);
        graphics.m_280509_(x, y, x + width, y + height, palette.background);
        graphics.m_280509_(x, y, x + width, y + 1, palette.accent);
        graphics.m_280488_(f_96547_, "Интерком", x + 8, y + 8, LobbyScreen.LIGHT);
        graphics.m_280488_(f_96547_, "Выберите динамики · " + selected.size(), x + 8, y + 21, LobbyScreen.MUTED);
        super.m_88315_(graphics, mouseX, mouseY, delta);
    }
}
