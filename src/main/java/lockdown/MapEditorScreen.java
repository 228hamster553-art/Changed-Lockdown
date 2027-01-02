package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
final class MapEditorScreen extends Screen {
    private static CompoundTag view = new CompoundTag();
    private static int selectedTab;
    private static final String[] TABS = {"Границы", "Зоны", "Связи", "Объекты", "Проверка"};
    private record Row(String label, boolean selected, Runnable click) {}
    private final List<Row> rows = new ArrayList<>();
    private int x, y, width, height, scroll, visible, corner = 1, action, role;
    private String name = "", floor = "", color = "76B9E6", label = "", minutes = "15", generators = "8";
    private int lastZone = Integer.MIN_VALUE;
    private long lastSource = Long.MIN_VALUE;
    private long lastExit = Long.MIN_VALUE;

    private MapEditorScreen() { super(Component.m_237113_("Редактор карты")); }

    static void receive(CompoundTag state) {
        view = state;
        var client = Minecraft.m_91087_();
        if (!state.m_128471_("Active")) {
            if (client.f_91080_ instanceof MapEditorScreen) client.m_91152_(null);
        } else if (state.m_128471_("Open")) {
            if (client.f_91080_ instanceof MapEditorScreen screen) screen.m_7856_();
            else client.m_91152_(new MapEditorScreen());
        }
    }

    static void clear() { view = new CompoundTag(); }

    static void request() { send(MapEditor.Action.OPEN, ""); }

    private static void send(MapEditor.Action action, String value) {
        HealthSync.request(LobbyProtocol.Action.MAP_EDITOR, action.ordinal(), value);
    }

    @Override protected void m_7856_() {
        m_169413_();
        rows.clear();
        var box = MenuFrame.dock(this);
        x = box.x();
        y = box.top();
        width = box.width();
        height = box.height();
        for (int i = 0; i < TABS.length; i++) {
            int tab = i;
            var control = m_142416_(MenuFrame.action(Component.m_237113_(TABS[i]), selectedTab == i, () -> {
                selectedTab = tab;
                scroll = 0;
                m_7856_();
            }));
            MenuFrame.nav(box, control, i, TABS.length + 1);
        }
        MenuFrame.nav(box, m_142416_(MenuFrame.action(MenuFrame.label("gui.back"), false, this::m_7379_)),
                TABS.length, TABS.length + 1);
        int top = y + 22;
        switch (selectedTab) {
            case 0 -> boundaries();
            case 1 -> { zones(top); top += 22; }
            case 2 -> { links(top); top += 22; }
            case 3 -> { objects(top); top += 44; }
            default -> validation();
        }
        int bottom = y + height - 23;
        visible = Math.max(1, (bottom - top) / 18);
        scroll = Math.max(0, Math.min(scroll, rows.size() - visible));
        for (int i = 0; i < visible && i + scroll < rows.size(); i++) {
            Row row = rows.get(i + scroll);
            button(x + 7, top + i * 18, width - 14, row.label(), row.selected(), row.click());
        }
        button(x + 6, bottom + 2, width - 12, MenuFrame.label("lockdown.menu.undo").getString(),
                false, () -> send(MapEditor.Action.UNDO, ""));
    }

    private void boundaries() {
        row("Выделить углы · ЛКМ / ПКМ", () -> leave(MapEditor.Action.CORNERS, ""));
        if (view.m_128441_("First") && view.m_128441_("Second")) {
            row("Угол 1 · " + coords(MapLayout.pos(view, "First")), () -> { corner = 1; m_7856_(); });
            row("Угол 2 · " + coords(MapLayout.pos(view, "Second")), () -> { corner = 2; m_7856_(); });
            for (var axis : List.of("X", "Y", "Z")) {
                for (int delta : new int[]{-1, 1}) {
                    String vector = switch (axis) {
                        case "X" -> delta + " 0 0";
                        case "Y" -> "0 " + delta + " 0";
                        default -> "0 0 " + delta;
                    };
                    row("Сдвинуть угол " + corner + " · " + axis + (delta > 0 ? "+" : "−"),
                            () -> send(MapEditor.Action.NUDGE, corner + " " + vector));
                }
            }
        }
        row("Задать границы комплекса", MapEditor.Action.ARENA);
        row("Задать границы лобби", MapEditor.Action.LOBBY);
        row("Задать границы полигона", MapEditor.Action.TRAINING);
        row("Зона аварийной изоляции", () -> send(MapEditor.Action.EMERGENCY, "ISOLATION"));
        row("Зона отключения сектора", () -> send(MapEditor.Action.EMERGENCY, "SECTOR"));
        row("Зона полного блэкаута", () -> send(MapEditor.Action.EMERGENCY, "BLACKOUT"));
    }

    private void zones(int top) {
        var zones = view.m_128437_("Zones", 10);
        int selected = view.m_128451_("Zone");
        if (lastZone != selected) {
            lastZone = selected;
            if (selected >= 0 && selected < zones.size()) {
                var old = zones.m_128728_(selected);
                name = old.m_128461_("Name");
                floor = old.m_128461_("Floor");
                color = String.format("%06X", old.m_128451_("Color"));
            }
        }
        int third = (width - 18) / 3;
        field("Название", x + 7, top, third, name, 45, v -> name = v);
        field("Этаж", x + 9 + third, top, third, floor, 24, v -> floor = v);
        field("Цвет HEX", x + 11 + 2 * third, top, third, color, 7, v -> color = v);
        row("Создать зону из выделения", () -> send(MapEditor.Action.NEW_ZONE, zoneText()));
        if (selected >= 0 && selected < zones.size()) {
            row("Сохранить название, этаж и цвет", () -> send(MapEditor.Action.UPDATE_ZONE, zoneText()));
            row("Добавить выделение к зоне", MapEditor.Action.ADD_BOX);
            row("Удалить разметку зоны", MapEditor.Action.DELETE_ZONE);
        }
        for (int i = 0; i < zones.size(); i++) {
            int index = i;
            var zone = zones.m_128728_(i);
            rows.add(new Row(zone.m_128461_("Name") + " · этаж " + zone.m_128461_("Floor"), i == selected,
                    () -> send(MapEditor.Action.SELECT_ZONE, Integer.toString(index))));
        }
    }

    private String zoneText() { return name + "|" + floor + "|" + color; }

    private void links(int top) {
        if (view.m_128451_("Tool") == MapLayout.LinkKind.EXIT.ordinal() && view.m_128441_("Source")
                && lastExit != view.m_128454_("Source")) {
            lastExit = view.m_128454_("Source");
            minutes = view.m_128441_("Minutes") ? Integer.toString(view.m_128451_("Minutes")) : "15";
            generators = view.m_128441_("Generators") ? Integer.toString(view.m_128451_("Generators")) : "8";
        }
        field("Минута", x + 7, top, (width - 18) / 2, minutes, 2, v -> minutes = v);
        field("Генераторы", x + width / 2 + 2, top, (width - 18) / 2, generators, 2, v -> generators = v);
        var targets = view.m_128437_("Targets", 10);
        if (view.m_128441_("Source")) {
            row("Объект · " + coords(MapLayout.pos(view, "Source")), () -> {});
            if (view.m_128451_("Tool") == MapLayout.LinkKind.EXIT.ordinal()) {
                row("Применить условия к выходу", () -> send(MapEditor.Action.EXIT_RULE, minutes + " " + generators));
            }
            for (int i = 0; i < targets.size(); i++) {
                int index = i;
                var entry = targets.m_128728_(i);
                row("Убрать связь · " + coords(MapLayout.pos(entry, "Pos")),
                        () -> send(MapEditor.Action.DELETE_LINK, Integer.toString(index)));
            }
        }
        for (var target : MapLayout.LinkKind.values()) {
            if (target == MapLayout.LinkKind.OBJECT) continue;
            row(target.label, () -> leave(MapEditor.Action.ARM, Integer.toString(target.ordinal())));
        }
    }

    private void objects(int top) {
        if (view.m_128441_("Source") && view.m_128451_("Tool") == MapLayout.LinkKind.OBJECT.ordinal()
                && view.m_128454_("Source") != lastSource) {
            lastSource = view.m_128454_("Source");
            label = view.m_128461_("ObjectLabel");
            action = Math.max(0, InteractiveLobby.ACTIONS.indexOf(view.m_128461_("ObjectAction")));
            role = Math.max(0, view.m_128451_("Role"));
        }
        field("Подпись объекта", x + 7, top + 20, width - 14, label, 60, v -> label = v);
        int half = (width - 18) / 2;
        button(x + 7, top, half, actionLabel(), true, () -> {
            action = (action + 1) % InteractiveLobby.ACTIONS.size();
            m_7856_();
        });
        button(x + half + 10, top, half, Lockdown.Role.values()[role].label, false, () -> {
            role = (role + 1) % Lockdown.Role.values().length;
            m_7856_();
        });
        if (view.m_128441_("Source") && view.m_128451_("Tool") == MapLayout.LinkKind.OBJECT.ordinal()) {
            row("Сохранить действие · " + coords(MapLayout.pos(view, "Source")),
                    () -> send(MapEditor.Action.CONFIGURE, InteractiveLobby.ACTIONS.get(action) + "|" + role + "|" + label));
            row("Убрать действие объекта", MapEditor.Action.REMOVE_OBJECT);
        }
        row("Выбрать блок или NPC", () -> leave(MapEditor.Action.ARM, Integer.toString(MapLayout.LinkKind.OBJECT.ordinal())));
        row("Сохранить вход лобби здесь", MapEditor.Action.LOBBY_ENTRY);
        row("Сохранить вход полигона здесь", MapEditor.Action.TRAINING_ENTRY);
        row("Сохранить возврат с полигона здесь", MapEditor.Action.TRAINING_RETURN);
        row("Добавить манекен здесь", MapEditor.Action.DUMMY);
        row("Добавить ловушку здесь", MapEditor.Action.TRAP);
        row("Убрать манекен / ловушку здесь", MapEditor.Action.REMOVE_TRAINING_POINT);
        row("Добавить спавн инфекции здесь", MapEditor.Action.INFECTION);
        row("Убрать спавн инфекции здесь", MapEditor.Action.CLEAR_INFECTION);
        row("Блоки, спавны, выходы, лут и люки", () ->
                f_96541_.m_91152_(new MapToolScreen(MapTools.selected(f_96541_.f_91074_.m_21205_()))));
    }

    private String actionLabel() {
        return switch (InteractiveLobby.ACTIONS.get(action)) {
            case "CLASS" -> "Выбор класса";
            case "READY" -> "Готов";
            case "SHOP" -> "Открыть магазин";
            case "TRAINING" -> "На полигон";
            case "RESET" -> "Сбросить тренировку";
            case "RETURN" -> "Вернуться";
            default -> "Вернуться в меню";
        };
    }

    private void validation() {
        row("Проверить карту", MapEditor.Action.CHECK);
        row("Класс для пробы · " + Lockdown.Role.values()[role].label, () -> {
            role = (role + 1) % Lockdown.Role.values().length;
            m_7856_();
        });
        row("Пробный раунд · " + Lockdown.Role.values()[role].label,
                () -> leave(MapEditor.Action.TRIAL, Integer.toString(role)));
        row("Экспортировать карту", MapEditor.Action.EXPORT);
        var issues = view.m_128437_("Issues", 10);
        for (int i = 0; i < issues.size(); i++) {
            int index = i;
            var entry = issues.m_128728_(i);
            String location = entry.m_128441_("Pos") ? coords(MapLayout.pos(entry, "Pos")) + " · " : "";
            row((location.isEmpty() ? "" : "Перейти · ") + location + entry.m_128461_("Reason"), () -> {
                if (!location.isEmpty()) leave(MapEditor.Action.VISIT, Integer.toString(index));
            });
        }
    }

    private void leave(MapEditor.Action action, String value) {
        send(action, value);
        m_7379_();
    }

    private void field(String hint, int x, int y, int width, String text, int limit, java.util.function.Consumer<String> update) {
        var field = new EditBox(f_96547_, x, y, width, 16, Component.m_237113_(hint));
        field.m_94199_(limit);
        field.m_94144_(text);
        field.m_94167_(hint);
        field.m_94151_(update);
        m_142416_(field);
    }

    private void row(String name, Runnable click) { rows.add(new Row(name, false, click)); }
    private void row(String name, MapEditor.Action action) { row(name, () -> send(action, "")); }

    private void button(int x, int y, int width, String text, boolean selected, Runnable click) {
        var button = new LobbyScreen.FlatButton(x, y, width, text, selected, click);
        button.fit = true;
        m_142416_(button);
    }

    @Override public boolean m_7043_() { return false; }
    @Override public boolean m_6050_(double x, double y, double delta) {
        int position = Math.max(0, Math.min(rows.size() - visible, scroll - (int) Math.signum(delta)));
        if (position == scroll) return false;
        scroll = position;
        m_7856_();
        return true;
    }

    @Override public void m_88315_(GuiGraphics g, int mx, int my, float partial) {

        String notice = view.m_128461_("Notice");
        String text = notice.isBlank() ? "Редактор карты" : notice;
        if (view.m_128441_("First") && view.m_128441_("Second")) {
            text += " · " + MapLayout.Box.between(MapLayout.pos(view, "First"), MapLayout.pos(view, "Second")).dimensions();
        }
        MenuFrame.frame(this, g, f_96547_, Component.m_237113_(text));
        super.m_88315_(g, mx, my, partial);
    }

    @SubscribeEvent public static void outlines(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !HealthSync.lobby.editing() || !view.m_128471_("Active")) return;
        var camera = event.getCamera().m_90583_();
        var buffers = Minecraft.m_91087_().m_91269_().m_110104_();
        var lines = RenderType.m_110504_();
        var consumer = buffers.m_6299_(lines);
        var pose = event.getPoseStack();
        pose.m_85836_();
        pose.m_85837_(-camera.f_82479_, -camera.f_82480_, -camera.f_82481_);
        for (var key : List.of("Arena", "Lobby", "Training")) {
            if (view.m_128441_(key)) outline(pose, consumer, MapLayout.Box.read(view.m_128469_(key)), 0xc3cdd5, .45f);
        }
        var zones = view.m_128437_("Zones", 10);
        for (int i = 0; i < zones.size(); i++) {
            var zone = zones.m_128728_(i);
            var boxes = zone.m_128437_("Boxes", 10);
            for (int j = 0; j < boxes.size(); j++) {
                outline(pose, consumer, MapLayout.Box.read(boxes.m_128728_(j)), zone.m_128451_("Color"),
                        i == view.m_128451_("Zone") ? 1f : .45f);
            }
        }
        for (var key : List.of("First", "Second")) {
            if (!view.m_128441_(key)) continue;
            var pos = MapLayout.pos(view, key);
            outline(pose, consumer, new MapLayout.Box(pos, pos), key.equals("First") ? 0x4fe1f2 : 0xf6a947, 1f);
        }
        if (view.m_128441_("First") && view.m_128441_("Second")) {
            outline(pose, consumer, MapLayout.Box.between(MapLayout.pos(view, "First"), MapLayout.pos(view, "Second")), 0xffffff, .95f);
        }
        pose.m_85849_();
        buffers.m_109912_(lines);
    }

    private static void outline(com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer out,
                                MapLayout.Box box, int color, float alpha) {
        var low = box.min();
        var high = box.max();
        LevelRenderer.m_109608_(pose, out, low.m_123341_() - .02, low.m_123342_() - .02, low.m_123343_() - .02,
                high.m_123341_() + 1.02, high.m_123342_() + 1.02, high.m_123343_() + 1.02,
                ((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f, (color & 255) / 255f, alpha);
    }

    private static String coords(BlockPos p) { return p.m_123341_() + " " + p.m_123342_() + " " + p.m_123343_(); }
}
