package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

final class ProfileScreen extends Screen {
    private static final int LIGHT = 0xfff1f1f1;
    private static final int MUTED = 0xffa4a4a4;
    private static final int PROFILE_HEIGHT = 141;
    private final LobbyPreview preview = new LobbyPreview();
    private int scroll;
    private int maxScroll;

    ProfileScreen() {
        super(Component.m_237113_("Персонаж"));
    }

    @Override
    public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Minecraft client = f_96541_;
        if (client == null || client.f_91074_ == null) return;
        var profile = HealthSync.clientProfile();
        var health = HealthSync.clientHealth();
        var player = client.f_91074_;

        m_280273_(graphics);
        var exits = profile.generators() >= 0 ? HealthSync.clientExits() : java.util.List.<ExitStatus>of();
        int width = Math.min(exits.isEmpty() ? 290 : 440, f_96543_ - 16);
        int columns = width >= 390 ? 2 : 1;
        int rows = (exits.size() + columns - 1) / columns;
        int listHeight = exits.isEmpty() ? 0 : 20 + rows * 76;
        int height = Math.min(f_96544_ - 16, PROFILE_HEIGHT + listHeight);
        maxScroll = Math.max(0, PROFILE_HEIGHT + listHeight - height);
        scroll = Math.min(scroll, maxScroll);
        int x = (f_96543_ - width) / 2;
        int top = (f_96544_ - height) / 2;
        graphics.m_280509_(x, top, x + width, top + height, 0xee090909);
        graphics.m_280588_(x, top, x + width, top + height);
        int y = top - scroll;
        graphics.m_280509_(x, y, x + width, y + 1, 0xff666666);
        graphics.m_280509_(x + 9, y + 11, x + 72, y + 105, 0xff171717);
        var portrait = player.m_5833_() ? preview.humanModel() : player;
        if (portrait != null) InventoryScreen.m_274545_(graphics, x + 41, y + 96, 29, 0, 0, portrait);

        int textX = x + 84;
        int textWidth = width - 94;
        line(graphics, player.m_36316_().getName(), textX, y + 13, textWidth, LIGHT);
        line(graphics, profile.team(), textX, y + 29, textWidth, MUTED);
        line(graphics, profile.role(), textX, y + 41, textWidth, LIGHT);
        if (!profile.ability().isEmpty()) line(graphics, "Способность: " + profile.ability(), textX, y + 55, textWidth, LIGHT);
        if (health.maximum() > 0) line(graphics, "ХП " + health.current() + " / " + health.maximum(), textX, y + 69, textWidth, LIGHT);
        graphics.m_280509_(x + 10, y + 111, x + width - 10, y + 112, 0xff454545);
        graphics.m_280554_(f_96547_, Component.m_237113_(profile.task()), x + 12, y + 119, width - 24, LIGHT);
        if (!exits.isEmpty()) {
            int header = y + PROFILE_HEIGHT;
            line(graphics, "Выходы", x + 12, header, width - 24, LIGHT);
            int cardWidth = (width - 20) / columns;
            for (int i = 0; i < exits.size(); i++) {
                int cardX = x + 10 + i % columns * cardWidth;
                int cardY = header + 16 + i / columns * 76;
                renderExit(graphics, exits.get(i), cardX, cardY, cardWidth - 4);
            }
        }
        graphics.m_280618_();
        if (maxScroll > 0) {
            int thumb = Math.max(12, height * height / (height + maxScroll));
            int thumbY = top + scroll * (height - thumb) / maxScroll;
            graphics.m_280509_(x + width - 4, thumbY, x + width - 2, thumbY + thumb, MUTED);
        }
        super.m_88315_(graphics, mouseX, mouseY, partialTick);
    }

    private void renderExit(GuiGraphics graphics, ExitStatus exit, int x, int y, int width) {
        graphics.m_280509_(x, y, x + width, y + 72, 0xff171717);
        line(graphics, exit.name(), x + 5, y + 5, width - 10, LIGHT);
        line(graphics, exit.state(), x + 5, y + 16, width - 10, exit.ready() ? LIGHT : MUTED);
        int row = y + 28;
        for (var requirement : exit.requirements()) {
            line(graphics, requirement.text(), x + 5, row, width - 10, requirement.damaged() ? 0xffff5454 : requirement.done() ? LIGHT : MUTED);
            row += 10;
        }
    }

    @Override
    public boolean m_6050_(double mouseX, double mouseY, double delta) {
        if (maxScroll == 0) return super.m_6050_(mouseX, mouseY, delta);
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.round(delta * 36)));
        return true;
    }

    private void line(GuiGraphics graphics, String text, int x, int y, int width, int color) {
        graphics.m_280488_(f_96547_, f_96547_.m_92834_(text, width), x, y, color);
    }

    @Override
    public boolean m_7933_(int key, int scanCode, int modifiers) {
        if (f_96541_ != null && f_96541_.f_91066_.f_92092_.m_90832_(key, scanCode)) {
            m_7379_();
            return true;
        }
        return super.m_7933_(key, scanCode, modifiers);
    }

    @Override
    public boolean m_7043_() {
        return false;
    }
}
