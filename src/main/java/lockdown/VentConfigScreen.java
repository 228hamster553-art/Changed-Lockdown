package lockdown;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

final class VentConfigScreen extends Screen {
    private int zone, x, y, width;
    private String name;
    private EditBox input;

    VentConfigScreen(ItemStack stack) {
        super(Component.m_237113_("Люк вентиляции"));
        var tag = stack.m_41783_();
        var previous = tag == null ? null : AccessZone.byId(tag.m_128461_("VentZone"));
        zone = previous == null ? 0 : previous.ordinal();
        name = tag == null ? "" : tag.m_128461_("VentName");
    }

    @Override protected void m_7856_() {
        m_169413_();
        width = Math.min(290, f_96543_ - 16);
        x = (f_96543_ - width) / 2;
        y = (f_96544_ - 154) / 2;
        var zones = AccessZone.values();
        int column = (width - 20) / 2;
        for (int i = 0; i < zones.length; i++) {
            int index = i;
            m_142416_(new LobbyScreen.FlatButton(x + 8 + (i % 2) * (column + 4), y + 24 + i / 2 * 20,
                    column, zones[i].label, i == zone, () -> {
                        zone = index;
                        m_7856_();
                    }));
        }
        input = new EditBox(f_96547_, x + 8, y + 108, width - 16, 18, Component.m_237113_("Название люка"));
        input.m_94199_(VentNetwork.NAME_LENGTH);
        input.m_94144_(name);
        input.m_94167_("Название люка");
        input.m_94151_(value -> name = value);
        m_142416_(input);
        m_264313_(input);
        m_142416_(new LobbyScreen.FlatButton(x + 8, y + 130, column, "Выбрать", true, () -> {
            String label = name.isBlank() ? zones[zone].label : name.strip();
            HealthSync.request(LobbyProtocol.Action.VENT_CONFIG, zone, label);
            m_7379_();
        }));
        m_142416_(new LobbyScreen.FlatButton(x + 12 + column, y + 130, column, "Отмена", false, this::m_7379_));
    }

    @Override public boolean m_7043_() { return false; }

    @Override public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        graphics.m_280509_(x, y, x + width, y + 154, 0xf0101214);
        graphics.m_280488_(f_96547_, "Люк вентиляции · локация", x + 8, y + 8, LobbyScreen.LIGHT);
        super.m_88315_(graphics, mouseX, mouseY, delta);
    }
}
