package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
final class MapToolScreen extends Screen {
    private static final int ROW = 20;
    private static final List<MapTools.Tool> EXITS = List.of(MapTools.Tool.GATE, MapTools.Tool.DECON,
            MapTools.Tool.CARGO, MapTools.Tool.EMERGENCY, MapTools.Tool.RUPTURE, MapTools.Tool.REMOVE_EXIT);
    private static final List<MapTools.Tool> TOOLS = java.util.Arrays.stream(MapTools.Tool.values())
            .filter(tool -> !EXITS.contains(tool)).toList();
    private final MapTools.Tool selected;
    private final List<ToolButton> choices = new ArrayList<>();
    private int page, x, y, width, height;
    private boolean exitsTab;

    private record ToolButton(MapTools.Tool tool, LobbyScreen.FlatButton button) {}

    MapToolScreen(MapTools.Tool selected) {
        super(Component.m_237113_("Инструмент строителя"));
        this.selected = selected;
        exitsTab = selected != null && EXITS.contains(selected);
    }

    @SubscribeEvent
    public static void openFromItem(PlayerInteractEvent.RightClickItem event) {
        if (!event.getLevel().f_46443_ || !HealthSync.lobby.editing() || event.getHand() != InteractionHand.MAIN_HAND
                || !MapTools.isToolkit(event.getItemStack())) return;
        var client = Minecraft.m_91087_();
        if (event.getEntity() != client.f_91074_ || client.f_91080_ != null) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        client.m_91152_(new MapToolScreen(MapTools.selected(event.getItemStack())));
    }

    @SubscribeEvent
    public static void reserveBlockClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().f_46443_ && HealthSync.lobby.editing() && event.getHand() == InteractionHand.MAIN_HAND
                && MapTools.isToolkit(event.getItemStack())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    @Override
    protected void m_7856_() {
        m_169413_();
        choices.clear();
        width = Math.min(364, f_96543_ - 16);
        int columns = width >= 240 ? 2 : 1;
        var tools = exitsTab ? EXITS : TOOLS;
        int rows = Math.max(1, Math.min((tools.size() + columns - 1) / columns, (f_96544_ - 96) / ROW));
        int perPage = rows * columns;
        int lastPage = (tools.size() - 1) / perPage;
        page = Math.min(page, lastPage);
        height = 88 + rows * ROW;
        x = (f_96543_ - width) / 2;
        y = Math.max(3, (f_96544_ - height) / 2);
        int choiceWidth = (width - 16 - (columns - 1) * 4) / columns;
        tab("Инструменты", x + 8, false);
        tab("Выходы", x + 100, true);
        if (MapEditor.enabled()) {
            var editor = new LobbyScreen.FlatButton(x + width - 84, y + 4, 76, "Редактор", true, MapEditorScreen::request);
            m_142416_(editor);
        }
        for (int i = 0; i < perPage && page * perPage + i < tools.size(); i++) {
            var tool = tools.get(page * perPage + i);
            var button = new LobbyScreen.FlatButton(x + 8 + (i % columns) * (choiceWidth + 4),
                    y + 46 + i / columns * ROW, choiceWidth, tool.label, tool == selected, () -> choose(tool));
            m_142416_(button);
            choices.add(new ToolButton(tool, button));
        }
        int footer = y + height - 23;
        if (lastPage > 0) {
            arrow(x + 8, footer, "‹", page > 0, -1);
            arrow(x + 32, footer, "›", page < lastPage, 1);
        }
        m_142416_(new LobbyScreen.FlatButton(x + width - 72, footer, 64, "Закрыть", false, this::m_7379_));
    }

    private void tab(String label, int left, boolean exits) {
        m_142416_(new LobbyScreen.FlatButton(left, y + 23, 88, label, exitsTab == exits, () -> {
            exitsTab = exits;
            page = 0;
            m_7856_();
        }));
    }

    private void arrow(int x, int y, String label, boolean enabled, int step) {
        var button = new LobbyScreen.FlatButton(x, y, 20, label, false, () -> {
            page += step;
            m_7856_();
        });
        button.f_93623_ = enabled;
        m_142416_(button);
    }

    private void choose(MapTools.Tool tool) {
        if (tool == MapTools.Tool.VENT) {
            f_96541_.m_91152_(new VentConfigScreen(f_96541_.f_91074_.m_21205_()));
            return;
        }
        HealthSync.request(LobbyProtocol.Action.MAP_TOOL, tool.ordinal(), "");
        m_7379_();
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
        graphics.m_280488_(f_96547_, m_96636_().getString(), x + 8, y + 8, LobbyScreen.LIGHT);
        super.m_88315_(graphics, mouseX, mouseY, delta);
        var hovered = selected;
        for (var entry : choices) if (entry.button.m_93696_()) hovered = entry.tool;
        String hint = hovered == null ? "Выберите действие" : hovered.hint;
        graphics.m_280488_(f_96547_, f_96547_.m_92834_(hint, width - 16), x + 8, y + height - 37, LobbyScreen.MUTED);
    }
}
