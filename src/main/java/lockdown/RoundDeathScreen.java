package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class RoundDeathScreen extends Screen {
    RoundDeathScreen() {
        super(Component.m_237113_("Вы выбыли"));
    }

    @Override
    protected void m_7856_() {
        int x = (f_96543_ - 176) / 2;
        int y = f_96544_ / 2 + 5;
        m_142416_(new LobbyScreen.FlatButton(x, y, 176, "Наблюдать", true, () -> {
            Minecraft client = f_96541_;
            if (client.f_91074_ == null) return;
            client.f_91074_.m_7583_();
            client.m_91152_(null);
        }));
    }

    @Override
    public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        m_280273_(graphics);
        int x = (f_96543_ - 200) / 2;
        int y = f_96544_ / 2 - 25;
        var palette = LobbyScreen.palette();
        graphics.m_280509_(x, y, x + 200, y + 58, palette.background);
        graphics.m_280509_(x, y, x + 200, y + 1, palette.accent);
        graphics.m_280488_(f_96547_, "Вы выбыли", x + 12, y + 11, LobbyScreen.LIGHT);
        super.m_88315_(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean m_6913_() {
        return false;
    }

    @Override
    public boolean m_7043_() {
        return false;
    }
}

