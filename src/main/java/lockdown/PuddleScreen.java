package lockdown;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;

final class PuddleScreen extends ContainerScreen {
    private final Inventory inventory;

    PuddleScreen(ChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.inventory = inventory;
    }

    @Override
    protected void m_7856_() {
        f_97727_ = 168;
        super.m_7856_();
    }

    @Override
    public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        m_280273_(graphics);
        var palette = LobbyScreen.palette();
        int left = f_97735_;
        int top = f_97736_;
        graphics.m_280509_(left, top, left + 176, top + f_97727_, palette.background);
        graphics.m_280509_(left, top, left + 176, top + 1, palette.accent);
        graphics.m_280488_(f_96547_, m_96636_().getString(), left + 8, top + 5, LobbyScreen.LIGHT);
        for (int i = 0; i < 54; i++) {
            Slot slot = f_97732_.m_38853_(i);
            int x = left + slot.f_40220_;
            int y = top + slot.f_40221_;
            drawSlotBackground(graphics, x, y,
                    hovered(slot, mouseX, mouseY) ? palette.accent : palette.border, palette.panel);
            var stack = slot.m_7993_();
            if (!stack.m_41619_()) {
                graphics.m_280480_(stack, x, y);
                graphics.m_280370_(f_96547_, stack, x, y);
            }
        }
        graphics.m_280488_(f_96547_, "Ваши предметы", left + 8, top + 130, LobbyScreen.MUTED);
        for (int i = 0; i < Lockdown.HOTBAR_SLOTS; i++) {
            int x = left + 8 + i * 18;
            int y = top + 143;
            drawSlotBackground(graphics, x, y, palette.border, palette.panel);
            var stack = inventory.m_8020_(i);
            graphics.m_280480_(stack, x, y);
            graphics.m_280370_(f_96547_, stack, x, y);
        }
        for (int i = 0; i < 54; i++) {
            Slot slot = f_97732_.m_38853_(i);
            if (hovered(slot, mouseX, mouseY) && slot.m_6657_()) {
                graphics.m_280153_(f_96547_, slot.m_7993_(), mouseX, mouseY);
                break;
            }
        }
    }

    private static void drawSlotBackground(GuiGraphics graphics, int x, int y, int border, int fill) {
        graphics.m_280509_(x - 1, y - 1, x + 17, y + 17, border);
        graphics.m_280509_(x, y, x + 16, y + 16, fill);
    }

    private boolean hovered(Slot slot, double x, double y) {
        int left = f_97735_ + slot.f_40220_;
        int top = f_97736_ + slot.f_40221_;
        return x >= left && x < left + 16 && y >= top && y < top + 16;
    }

    @Override
    public boolean m_6375_(double x, double y, int button) {
        if (button != 0) return false;
        for (int i = 0; i < 54; i++) {
            Slot slot = f_97732_.m_38853_(i);
            if (hovered(slot, x, y) && slot.m_6657_()) {
                m_6597_(slot, i, 0, ClickType.QUICK_MOVE);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean m_6348_(double x, double y, int button) {
        return false;
    }

    @Override
    public boolean m_7933_(int key, int scan, int mods) {
        if (key == 256 || f_96541_.f_91066_.f_92092_.m_90832_(key, scan)) {
            m_7379_();
            return true;
        }
        return false;
    }
}

