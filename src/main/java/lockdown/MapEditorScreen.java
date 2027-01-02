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
    private static final String[] TABS = {"Зоны", "Двери", "Лут", "Объекты", "Точки", "Проверка"};
    private record Row(String label, boolean selected, Runnable click) {}
    private final List<Row> rows = new ArrayList<>();
    private int x, y, width, height, scroll, visible, corner = 1, action, role;
    private String name = "", floor = "", color = "76B9E6", label = "", minutes = "15", generators = "8";
    private String count = "1", chance = "100";
    private boolean refill = true;
    private CompoundTag lastContents;
    private String ventName = "";
    private int ventZone;
    private long ventSource = Long.MIN_VALUE;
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
            else {
                var type = kind();
                if (type != null) selectedTab = type.tab;
                client.m_91152_(new MapEditorScreen());
            }
        }
    }

    static void clear() { view = new CompoundTag(); }

    static void request() { send(MapEditor.Action.OPEN, ""); }

    static int angle() { return view.m_128451_("Angle"); }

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
        var kind = kind();
        if (kind != null && kind.tab == selectedTab) top += context(kind, top);
        switch (selectedTab) {
            case 0 -> { zones(top); boundaries(); top += 22; }
            case 1 -> doors();
            case 2 -> { loot(top); top += 20; }
            case 3 -> { if (kind == null) { objects(top); links(top + 42); top += 64; } else if (kind == MapObject.Kind.NPC || kind == MapObject.Kind.DEVICE) { objects(top); top += 44; } }
            case 4 -> points();
            default -> validation();
        }
        int bottom = y + height - 42;
        var recent = view.m_128465_("Recent");
        for (int i = (kind == null ? Math.min(3, recent.length) : 0) - 1; i >= 0; i--) {
            var last = MapTools.Tool.values()[recent[i]];
            rows.add(0, new Row("Недавний · " + last.label, true, () -> tool(last)));
        }
        if (top + 18 > bottom) bottom = top + 18;
        visible = Math.max(1, (bottom - top) / 18);
        scroll = Math.max(0, Math.min(scroll, rows.size() - visible));
        for (int i = 0; i < visible && i + scroll < rows.size(); i++) {
            Row row = rows.get(i + scroll);
            button(x + 7, top + i * 18, width - 14, row.label(), row.selected(), row.click());
        }
        int half = (width - 16) / 2;
        button(x + 6, bottom + 2, half, "Отменить", false, () -> send(MapEditor.Action.UNDO, ""));
        button(x + half + 10, bottom + 2, half, "Повторить", false, () -> send(MapEditor.Action.REDO, ""));
        button(x + 6, bottom + 22, width - 12, "Тестировать отсюда · " + Lockdown.Role.values()[role].label,
                false, () -> leave(MapEditor.Action.TEST_HERE, Integer.toString(role)));
    }

    private void boundaries() {
        row("Выделить углы · ЛКМ / ПКМ", () -> leave(MapEditor.Action.CORNERS, ""));
        if (view.m_128441_("First") && view.m_128441_("Second")) {
            row("Угол 1 · " + coords(MapLayout.pos(view, "First")), () -> { corner = 1; m_7856_(); });
            row("Угол 2 · " + coords(MapLayout.pos(view, "Second")), () -> { corner = 2; m_7856_(); });
            for (String[] op : new String[][] {
                    {"Переместить к ногам", "move"}, {"Копировать к ногам", "copy"},
                    {"Копировать со связями дверей", "copy_links"}, {"Повернуть на 90°", "rotate"},
                    {"Отразить по X", "mirror"}})
                row(op[0], () -> send(MapEditor.Action.TRANSFORM, op[1]));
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

    private void tool(MapTools.Tool tool) {
        if (tool == MapTools.Tool.VENT) {
            f_96541_.m_91152_(new VentConfigScreen(f_96541_.f_91074_.m_21205_()));
        } else leave(MapEditor.Action.PICK_TOOL, Integer.toString(tool.ordinal()));
    }

    private void tools(MapTools.Tool... choices) {
        for (var choice : choices) row(choice.label, () -> tool(choice));
    }

    private static MapObject.Kind kind() {
        String value = view.m_128461_("Kind");
        if (value.isEmpty()) return null;
        return MapObject.Kind.valueOf(value);
    }

    private void linkFrom(String label, MapLayout.LinkKind kind, boolean reverse) {
        row(label, () -> leave(MapEditor.Action.OBJECT_LINK, kind.ordinal() + (reverse ? " reverse" : "")));
    }

    private int context(MapObject.Kind kind, int top) {
        String title = kind == MapObject.Kind.EXIT ? view.m_128461_("ExitName")
                : kind == MapObject.Kind.POINT ? view.m_128461_("PointName") : kind.label;
        row(title + " · " + coords(MapLayout.pos(view, "Source")), () -> {});
        switch (kind) {
            case READER -> linkFrom("Привязать дверь", MapLayout.LinkKind.READER, false);
            case DOOR -> linkFrom("Привязать кейпад", MapLayout.LinkKind.READER, true);
            case GENERATOR -> {
                linkFrom("Указать щиток питания", MapLayout.LinkKind.POWER, true);
                linkFrom("Привязать к терминалу связи", MapLayout.LinkKind.TERMINAL, true);
            }
            case PANEL -> {
                linkFrom("Настроить питание · генератор и два потребителя", MapLayout.LinkKind.POWER, false);
                row("Сбросить цепь питания", MapEditor.Action.CLEAR_CIRCUIT);
                linkFrom("Назначить аварийным щитком сектора", MapLayout.LinkKind.SECTOR, false);
                linkFrom("Привязать к терминалу связи", MapLayout.LinkKind.TERMINAL, true);
            }
            case PUMP -> linkFrom("Привязать к терминалу связи", MapLayout.LinkKind.TERMINAL, true);
            case MICROPHONE -> linkFrom("Привязать громкоговоритель", MapLayout.LinkKind.INTERCOM, false);
            case SPEAKER -> linkFrom("Привязать микрофон", MapLayout.LinkKind.INTERCOM, true);
            case TERMINAL -> linkFrom("Привязать задачу или выход", MapLayout.LinkKind.TERMINAL, false);
            case GRATE -> linkFrom("Задать противоположный выход", MapLayout.LinkKind.GRATE, false);
            case LOOT -> {
                row("Предмет · " + view.m_128461_("ItemName"), () -> {});
                row("Заменить предметом из второй руки", MapEditor.Action.FLOOR_ITEM);
                row("Удалить точку лута", () -> send(MapEditor.Action.FLOOR_ITEM, "remove"));
            }
            case POINT -> {
                row("Применить текущее направление взгляда", MapEditor.Action.POINT_EDIT);
                row("Удалить точку", () -> send(MapEditor.Action.POINT_EDIT, "remove"));
            }
            case EXIT -> {
                long position = view.m_128454_("Source");
                if (lastExit != position) {
                    lastExit = position;
                    minutes = Integer.toString(view.m_128451_("Minutes"));
                    generators = Integer.toString(view.m_128451_("Generators"));
                }
                int half = (width - 18) / 2;
                field("Минута открытия", x + 7, top, half, minutes, 2, v -> minutes = v);
                field("Генераторы", x + half + 11, top, half, generators, 2, v -> generators = v);
                row("Сохранить условия открытия", () -> send(MapEditor.Action.EXIT_RULE, minutes + " " + generators));
                linkFrom("Привязать дверь выхода", MapLayout.LinkKind.EXIT, false);
                linkFrom("Привязать к терминалу связи", MapLayout.LinkKind.TERMINAL, true);
                if (view.m_128471_("Plain")) {
                    row("Радиус 1,5 блока", () -> send(MapEditor.Action.POINT_EDIT, "narrow"));
                    row("Радиус 4 блока", () -> send(MapEditor.Action.POINT_EDIT, "wide"));
                }
                row("Удалить зону выхода", () -> send(MapEditor.Action.POINT_EDIT, "remove"));
                targets();
                return 20;
            }
            case VENT -> {
                long position = view.m_128454_("Source");
                if (ventSource != position) {
                    ventSource = position;
                    ventName = view.m_128461_("VentName");
                    ventZone = view.m_128451_("VentZone");
                }
                field("Название люка", x + 7, top, width - 14, ventName, VentNetwork.NAME_LENGTH, v -> ventName = v);
                row("Локация · " + AccessZone.values()[ventZone].label, () -> {
                    ventZone = (ventZone + 1) % AccessZone.values().length;
                    m_7856_();
                });
                row("Сохранить название", () -> send(MapEditor.Action.VENT_LABEL, ventZone + "|" + ventName));
                row("Автоматическое название", MapEditor.Action.VENT_LABEL);
                return 20;
            }
            case DEVICE -> {
                linkFrom("Использовать как терминал связи", MapLayout.LinkKind.TERMINAL, false);
                linkFrom("Использовать как служебную решётку", MapLayout.LinkKind.GRATE, false);
                linkFrom("Подключить аварийную изоляцию", MapLayout.LinkKind.ISOLATION, false);
                linkFrom("Указать щиток сектора", MapLayout.LinkKind.SECTOR, false);
            }
            default -> { }
        }
        if (kind != MapObject.Kind.DOOR && kind != MapObject.Kind.READER) targets();
        return 0;
    }

    private void doors() {
        tools(MapTools.Tool.DOOR_SMALL, MapTools.Tool.DOOR, MapTools.Tool.READER, MapTools.Tool.ACCESS);
        row("Привязать кейпад или удалённый пульт", () ->
                leave(MapEditor.Action.ARM, Integer.toString(MapLayout.LinkKind.READER.ordinal())));
        row("Настроить дверь · ПКМ по блоку", () -> leave(MapEditor.Action.PICK_OBJECT, ""));
        if (view.m_128461_("SelectedType").equals("Door")) {
            row("Дверь · " + coords(MapLayout.pos(view, "Source")) + " · " + view.m_128461_("DoorMode"), () -> {});
            for (String[] mode : new String[][] {{"Вручную", "0"}, {"По ключ-карте из второй руки", "1"},
                    {"Приближение и редстоун", "2"}})
                row(mode[0], () -> send(MapEditor.Action.DOOR_MODE, mode[1]));
        }
        targets();
    }

    private void loot(int top) {
        tools(MapTools.Tool.BOX, MapTools.Tool.LOOT);
        row("Угол новой коробки · " + (angle() * 45) + "°", MapEditor.Action.ANGLE);
        row("Настроить коробку · ПКМ по блоку", () -> leave(MapEditor.Action.PICK_OBJECT, ""));
        if (!view.m_128461_("SelectedType").equals("Box")) return;
        var contents = view.m_128469_("Contents");
        if (!contents.equals(lastContents)) {
            lastContents = contents;
            var saved = MapLayout.Loot.read(contents);
            count = contents.m_128441_("Item") ? Integer.toString(saved.stack().m_41613_()) : "1";
            chance = contents.m_128441_("Chance") ? Integer.toString(saved.chance()) : "100";
            refill = !contents.m_128441_("Refill") || saved.refill();
        }
        int half = (width - 18) / 2;
        field("Количество", x + 7, top, half, count, 2, v -> count = v);
        field("Шанс, %", x + half + 11, top, half, chance, 3, v -> chance = v);
        row("Пополнение в начале раунда · " + (refill ? "Да" : "Нет"), () -> { refill = !refill; m_7856_(); });
        row("Повернуть выбранную коробку на 45°", MapEditor.Action.BOX_ROTATE);
        row("Сохранить предмет из второй руки", () -> send(MapEditor.Action.BOX_LOOT, count + " " + chance + " " + (refill ? 1 : 0)));
        row("Копировать содержимое на другие коробки", () -> leave(MapEditor.Action.COPY_LOOT, ""));
    }

    private void targets() {
        var targets = view.m_128437_("Targets", 10);
        for (int i = 0; i < targets.size(); i++) {
            int index = i;
            var entry = targets.m_128728_(i);
            row("Убрать связь · " + coords(MapLayout.pos(entry, "Pos")),
                    () -> send(MapEditor.Action.DELETE_LINK, Integer.toString(index)));
        }
    }

    private void links(int top) {
        if (view.m_128451_("Tool") == MapLayout.LinkKind.EXIT.ordinal() && view.m_128441_("Source")
                && lastExit != view.m_128454_("Source")) {
            lastExit = view.m_128454_("Source");
            minutes = view.m_128441_("Minutes") ? Integer.toString(view.m_128451_("Minutes")) : "15";
            generators = view.m_128441_("Generators") ? Integer.toString(view.m_128451_("Generators")) : "8";
        }
        field("Минута", x + 7, top, (width - 18) / 2, minutes, 2, v -> minutes = v);
        field("Генераторы", x + width / 2 + 2, top, (width - 18) / 2, generators, 2, v -> generators = v);
        if (view.m_128441_("Source")) {
            row("Объект · " + coords(MapLayout.pos(view, "Source")), () -> {});
            if (view.m_128451_("Tool") == MapLayout.LinkKind.EXIT.ordinal()) {
                row("Применить условия к выходу", () -> send(MapEditor.Action.EXIT_RULE, minutes + " " + generators));
            }
            targets();
        }
        for (var target : MapLayout.LinkKind.values()) {
            if (target == MapLayout.LinkKind.OBJECT) continue;
            row(target.label, () -> leave(MapEditor.Action.ARM, Integer.toString(target.ordinal())));
        }
    }

    private void objects(int top) {
        if (view.m_128441_("Source")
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
        tools(MapTools.Tool.GENERATOR, MapTools.Tool.PUMP, MapTools.Tool.PANEL, MapTools.Tool.VENT_PLACE,
                MapTools.Tool.VENT, MapTools.Tool.CARGO, MapTools.Tool.EMERGENCY, MapTools.Tool.MICROPHONE, MapTools.Tool.SPEAKER);
        row("Настроить установленный объект · ПКМ", () -> leave(MapEditor.Action.PICK_OBJECT, ""));
        row("Выбрать блок или NPC", () -> leave(MapEditor.Action.ARM, Integer.toString(MapLayout.LinkKind.OBJECT.ordinal())));
    }

    private void points() {
        tools(MapTools.Tool.SURVIVOR, MapTools.Tool.HUNTER, MapTools.Tool.LOBBY, MapTools.Tool.EXIT_WIDE,
                MapTools.Tool.GATE, MapTools.Tool.DECON, MapTools.Tool.RUPTURE);
        row("Сохранить вход лобби здесь", MapEditor.Action.LOBBY_ENTRY);
        row("Сохранить вход полигона здесь", MapEditor.Action.TRAINING_ENTRY);
        row("Сохранить возврат с полигона здесь", MapEditor.Action.TRAINING_RETURN);
        row("Добавить манекен здесь", MapEditor.Action.DUMMY);
        row("Добавить ловушку здесь", MapEditor.Action.TRAP);
        row("Убрать манекен / ловушку здесь", MapEditor.Action.REMOVE_TRAINING_POINT);
        row("Добавить спавн инфекции здесь", MapEditor.Action.INFECTION);
        row("Убрать спавн инфекции здесь", MapEditor.Action.CLEAR_INFECTION);
        tools(MapTools.Tool.REMOVE_SURVIVOR, MapTools.Tool.REMOVE_HUNTER, MapTools.Tool.REMOVE_EXIT, MapTools.Tool.MARKERS);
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
        row("Пробный раунд со спавна · " + Lockdown.Role.values()[role].label,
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
        var client = Minecraft.m_91087_();
        if (view.m_128441_("Source")) {
            var a = MapLayout.pos(view, "Source");
            var list = view.m_128437_("Targets", 10);
            for (int i = 0; i < list.size(); i++) {
                var b = MapLayout.pos(list.m_128728_(i), "Pos");
                line(pose, consumer, a, b);
            }
        }
        if (client.f_91080_ == null && client.f_91074_ != null
                && client.f_91077_ instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.m_6662_() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && hit.m_82434_() == net.minecraft.core.Direction.UP) {
            var tool = MapTools.selected(client.f_91074_.m_21205_());
            var at = hit.m_82425_().m_7494_();
            if (tool == MapTools.Tool.DOOR_SMALL) {
                var facing = client.f_91074_.m_6350_().m_122424_();
                var right = AccessControl.smallDoorRight(at, facing);
                var other = at.m_121945_(right);
                outline(pose, consumer, MapLayout.Box.between(at, other.m_7494_()), 0xeeeeee, .95f);
                var leftPocket = at.m_121945_(right.m_122424_());
                var rightPocket = other.m_121945_(right);
                for (var pocket : List.of(leftPocket, rightPocket)) {
                    var color = client.f_91073_.m_8055_(pocket).m_60795_()
                            && client.f_91073_.m_8055_(pocket.m_7494_()).m_60795_() ? 0x62e4ae : 0xec6f69;
                    outline(pose, consumer, MapLayout.Box.between(pocket, pocket.m_7494_()), color, .75f);
                }
                line(pose, consumer, at, leftPocket);
                line(pose, consumer, other, rightPocket);
            } else if (tool == MapTools.Tool.BOX && !client.f_91074_.m_20161_() && client.f_91073_.m_8055_(at).m_60795_()) {
                pose.m_85836_();
                pose.m_85837_(at.m_123341_(), at.m_123342_(), at.m_123343_());
                client.m_91289_().m_110912_(StandardObjectives.BOX.get().m_49966_().m_61124_(StandardObjectives.ANGLE, angle()),
                        pose, buffers, 0xf000f0, net.minecraft.client.renderer.texture.OverlayTexture.f_118083_);
                pose.m_85849_();
            }
        }
        pose.m_85849_();
        buffers.m_109911_();
    }

    private static void line(com.mojang.blaze3d.vertex.PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer out,
                             BlockPos a, BlockPos b) {
        var entry = pose.m_85850_();
        var direction = new org.joml.Vector3f(b.m_123341_() - a.m_123341_(), b.m_123342_() - a.m_123342_(),
                b.m_123343_() - a.m_123343_());
        if (direction.lengthSquared() == 0) return;
        direction.normalize();
        for (var pos : List.of(a, b)) {
            out.m_252986_(entry.m_252922_(), pos.m_123341_() + .5f, pos.m_123342_() + .5f, pos.m_123343_() + .5f)
                    .m_85950_(.35f, .85f, 1f, 1f).m_252939_(entry.m_252943_(), direction.x, direction.y, direction.z).m_5752_();
        }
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
