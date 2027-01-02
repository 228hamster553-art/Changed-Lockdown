package lockdown;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import lockdown.MapLayout.LinkKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

public final class MapEditor {
    enum Action {
        OPEN, CORNERS, NUDGE, ARENA, LOBBY, TRAINING, SELECT_ZONE, NEW_ZONE, UPDATE_ZONE, ADD_BOX, DELETE_ZONE,
        LOBBY_ENTRY, TRAINING_ENTRY, TRAINING_RETURN, DUMMY, INFECTION, CLEAR_INFECTION, ARM, DELETE_LINK,
        CONFIGURE, REMOVE_OBJECT, EXIT_RULE, EMERGENCY, CHECK, VISIT, EXPORT, UNDO, TRIAL, TRAP, REMOVE_TRAINING_POINT,
        REDO, PICK_TOOL, PICK_OBJECT, ANGLE, DOOR_MODE, BOX_LOOT, COPY_LOOT, TRANSFORM, TEST_HERE, BOX_ROTATE, DOOR_LINK, OBJECT_LINK, VENT_LABEL, FLOOR_ITEM, POINT_EDIT, CLEAR_CIRCUIT
    }
    private record Store(String id, Function<ServerLevel, ? extends SavedData> get,
                         Function<CompoundTag, ? extends SavedData> load) {}
    private static final List<Store> STORES = List.of(
            new Store(MapLayout.ID, MapLayout::get, MapLayout::new),
            new Store("lockdown_arena", level -> ArenaSetup.get(level.m_7654_()), ArenaSetup::new),
            new Store("lockdown_access", AccessControl::get, AccessControl::new),
            new Store("lockdown_floor_loot", FloorLootSpawns::get, FloorLootSpawns::new),
            new Store("lockdown_vents", VentNetwork::get, VentNetwork::new),
            new Store("lockdown_intercom", Intercom::wiring, Intercom.Wiring::new),
            new Store("lockdown_facility_wiring", FacilityWiring::get, FacilityWiring::new));

    private record Cell(BlockState state, CompoundTag entity) {}

    private static final class Change {
        final ServerLevel level;
        final Map<BlockPos, Cell> cells = new LinkedHashMap<>();
        final Map<Store, CompoundTag> config = new LinkedHashMap<>();

        Change(ServerLevel level) {
            this.level = level;
            for (var store : STORES) config.put(store, store.get().apply(level).m_7176_(new CompoundTag()));
        }

        boolean changed() {
            return !cells.isEmpty() || config.entrySet().stream().anyMatch(entry ->
                    !entry.getValue().equals(entry.getKey().get().apply(level).m_7176_(new CompoundTag())));
        }

        Change reverse() {
            var next = new Change(level);
            cells.keySet().forEach(pos -> {
                var entity = level.m_7702_(pos);
                next.cells.put(pos, new Cell(level.m_8055_(pos), entity == null ? null : entity.m_187480_()));
            });
            restore();
            return next;
        }

        void restore() {
            var labels = MapLayout.get(level).interactions.keySet().stream().toList();
            var npcs = Map.copyOf(MapLayout.get(level).npcs);
            config.forEach((store, tag) -> {
                SavedData previous = store.load().apply(tag);
                previous.m_77762_();
                level.m_8895_().m_164855_(store.id(), previous);
            });
            var entries = new ArrayList<>(cells.entrySet());
            for (int i = entries.size() - 1; i >= 0; i--) {
                var entry = entries.get(i);
                level.m_7731_(entry.getKey(), entry.getValue().state(), 2);
            }
            cells.forEach((pos, cell) -> {
                if (cell.entity() == null) return;
                var entity = BlockEntity.m_155241_(pos, cell.state(), cell.entity());
                if (entity != null) level.m_151523_(entity);
            });
            InteractiveLobby.refresh(level, labels);
            InteractiveLobby.restoreNpcLabels(level, npcs);
            FloorLootSpawns.reset(level.m_7654_(), true, ArenaInstance.BASE);
        }
    }

    private static final class Session {
        BlockPos first, second, source, copyBox;
        int angle;
        final ArrayDeque<Integer> recent = new ArrayDeque<>();
        UUID entity;
        LinkKind tool;
        boolean corners, reverse;
        int zone = -1;
        List<MapLayout.Issue> issues = List.of();
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<ServerLevel, ArrayDeque<Change>> HISTORY = new java.util.WeakHashMap<>();

    private static final Map<ServerLevel, ArrayDeque<Change>> REDO = new java.util.WeakHashMap<>();
    static void stop(ServerLevel level) { HISTORY.remove(level); REDO.remove(level); }
    static int angle(ServerPlayer player) {
        var session = SESSIONS.get(player.m_20148_());
        return session == null ? 0 : session.angle;
    }
    static void reopen(ServerPlayer player) {
        sync(player, SESSIONS.computeIfAbsent(player.m_20148_(), key -> new Session()), "", true);
    }
    static void suspend(ServerPlayer player) { HealthSync.mapEditor(player, new CompoundTag()); }
    private static final ThreadLocal<Change> ACTIVE = new ThreadLocal<>();
    private static final int LIMIT = 24;
    private static final int MAX_BOXES = 24;

    private MapEditor() {}

    static boolean enabled() { return !"false".equalsIgnoreCase(System.getProperty("lockdown.mapEditor")); }

    static boolean allowed(ServerPlayer player) {
        return enabled() && Lockdown.editing(player) && Lockdown.canEdit(player) && player.m_9236_() == player.m_20194_().m_129783_();
    }

    public static void capture(net.minecraft.world.level.Level level, BlockPos pos, BlockState replacement) {
        Change change = ACTIVE.get();
        if (change == null || change.level != level || level.m_8055_(pos) == replacement) return;
        change.cells.computeIfAbsent(pos.m_7949_(), p -> {
            var entity = level.m_7702_(p);
            return new Cell(level.m_8055_(p), entity == null ? null : entity.m_187480_());
        });
    }

    private static String edit(ServerLevel level, java.util.function.Supplier<String> task) {
        var change = new Change(level);
        ACTIVE.set(change);
        try {
            String result = task.get();
            if (change.changed()) {
                var history = HISTORY.computeIfAbsent(level, key -> new ArrayDeque<>());
                history.addLast(change);
                REDO.remove(level);
                if (history.size() > LIMIT) history.removeFirst();
            }
            return result;
        } catch (RuntimeException error) {
            ACTIVE.remove();
            change.restore();
            System.getLogger("Lockdown").log(System.Logger.Level.ERROR, "Ошибка редактора карты", error);
            return "Действие отменено из-за ошибки.";
        } finally {
            ACTIVE.remove();
        }
    }

    static String tool(ServerPlayer player, ServerLevel level, java.util.function.Supplier<String> task) {
        return allowed(player) ? edit(level, task) : task.get();
    }

    static void clear(ServerPlayer player) {
        if (SESSIONS.remove(player.m_20148_()) != null) HealthSync.mapEditor(player, new CompoundTag());
    }

    static void chooseLegacyTool(ServerPlayer player) {
        var session = SESSIONS.get(player.m_20148_());
        if (session != null) {
            session.corners = false;
            session.tool = null;
            session.source = null;
            session.entity = null;
            sync(player, session, "", false);
        }
    }

    static boolean block(ServerPlayer player, BlockPos pos, boolean left) {
        if (!allowed(player) || !MapTools.isToolkit(player.m_21205_())) return false;
        var session = SESSIONS.computeIfAbsent(player.m_20148_(), key -> new Session());
        if (session.corners) {
            if (left) session.first = pos.m_7949_();
            else session.second = pos.m_7949_();
            sync(player, session, (left ? "Первый угол · " : "Второй угол · ") + coordinates(pos), false);
            return true;
        }
        if (left) return false;
        if (session.copyBox != null) {
            var level = player.m_20194_().m_129783_();
            if (player.m_20161_()) { session.copyBox = null; sync(player, session, "Копирование завершено.", true); }
            else if (StandardObjectives.box(level.m_8055_(pos))) {
                var settings = MapLayout.get(level).boxLoot.get(session.copyBox);
                if (settings != null) edit(level, () -> {
                    MapLayout.get(level).boxLoot.put(pos.m_7949_(), settings.spent(false));
                    MapLayout.get(level).m_77762_();
                    return "Настройки скопированы.";
                });
                sync(player, session, "Настройки скопированы · Shift + ПКМ завершает.", false);
            }
            return true;
        }
        if (session.tool == null) return !player.m_20161_() && inspect(player, session, pos, false);
        var level = player.m_20194_().m_129783_();
        if (session.tool == LinkKind.OBJECT) return inspect(player, session, pos, true);
        if (session.source == null || player.m_20161_()) {
            if (session.tool == LinkKind.EXIT && MapLayout.sourceExit(level, pos) == null) {
                sync(player, session, "Выберите пол в центре выхода.", false);
                return true;
            }
            if (session.tool == LinkKind.READER && !level.m_8055_(pos).m_60713_(AccessControl.READER.get())) {
                sync(player, session, "Выберите считыватель.", false);
                return true;
            }
            session.source = pos.m_7949_();
            session.entity = null;
            sync(player, session, "Выбран объект · " + coordinates(pos), session.tool == LinkKind.OBJECT);
        } else {
            String result = edit(level, () -> link(player, level, session, pos.m_7949_()));
            sync(player, session, result, false);
        }
        return true;
    }

    private static boolean inspect(ServerPlayer player, Session session, BlockPos pos, boolean allowBlock) {
        var level = player.m_20194_().m_129783_();
        var object = MapObject.at(level, pos);
        if (object == null && !allowBlock) return false;
        session.source = object == null ? pos.m_7949_() : object.pos().m_7949_();
        session.entity = null;
        session.tool = null;
        session.reverse = false;
        sync(player, session, "Выбран объект · " + coordinates(session.source), true);
        return true;
    }

    static boolean floorItem(ServerPlayer player, BlockPos pos) {
        if (!allowed(player) || player.m_20161_()) return false;
        return inspect(player, SESSIONS.computeIfAbsent(player.m_20148_(), key -> new Session()), pos, false);
    }

    static boolean entity(ServerPlayer player, Entity target) {
        if (!allowed(player) || !MapTools.isToolkit(player.m_21205_())
                || !(target instanceof net.minecraft.world.entity.LivingEntity) || target instanceof net.minecraft.world.entity.player.Player) return false;
        var session = SESSIONS.computeIfAbsent(player.m_20148_(), key -> new Session());
        if (session.tool != LinkKind.OBJECT && !MapLayout.get(player.m_20194_().m_129783_()).npcs.containsKey(target.m_20148_())) return false;
        session.tool = null;
        session.reverse = false;
        session.entity = target.m_20148_();
        session.source = target.m_20183_();
        sync(player, session, "Выбран NPC · " + target.m_7755_().getString(), true);
        return true;
    }

    static void handle(ServerPlayer player, int actionIndex, String value) {
        if (!allowed(player) || actionIndex < 0 || actionIndex >= Action.values().length) return;
        var action = Action.values()[actionIndex];
        var level = player.m_20194_().m_129783_();
        var map = MapLayout.get(level);
        var session = SESSIONS.computeIfAbsent(player.m_20148_(), ignored -> new Session());
        var at = ArenaSetup.Point.at(player);
        boolean open = true;
        String notice = "";
        switch (action) {
            case OPEN -> {
                session.tool = null;
                session.reverse = false;
            }
            case PICK_TOOL -> {
                int tool = index(value, MapTools.Tool.values().length);
                if (tool < 0) return;
                session.tool = null;
                session.corners = false;
                session.copyBox = null;
                session.recent.remove(tool);
                session.recent.addFirst(tool);
                while (session.recent.size() > 5) session.recent.removeLast();
                MapTools.select(player, tool);
                open = false;
            }
            case OBJECT_LINK -> {
                var parts = value.split(" ");
                int kind = index(parts[0], LinkKind.values().length);
                if (kind < 0 || session.source == null || session.entity != null) return;
                session.tool = LinkKind.values()[kind];
                session.reverse = parts.length == 2 && parts[1].equals("reverse");
                session.corners = false;
                session.copyBox = null;
                open = false;
                notice = "ПКМ по второму объекту · " + session.tool.label;
            }
            case PICK_OBJECT -> {
                session.corners = false;
                session.copyBox = null;
                session.tool = LinkKind.OBJECT;
                session.source = null;
                open = false;
            }
            case ANGLE -> session.angle = Math.floorMod(session.angle + 1, 8);
            case COPY_LOOT -> {
                if (session.source == null || !map.boxLoot.containsKey(session.source)) notice = "Сначала сохраните настройки коробки.";
                else {
                    session.copyBox = session.source;
                    session.tool = null;
                    session.corners = false;
                    notice = "ПКМ по другим коробкам · Shift + ПКМ завершает.";
                    open = false;
                }
            }
            case TEST_HERE -> {
                int role = index(value, Lockdown.Role.values().length);
                if (role >= 0) Lockdown.testFromHere(player, role);
                return;
            }
            case CORNERS -> {
                session.corners = true;
                session.tool = null;
                session.copyBox = null;
                open = false;
                notice = "ЛКМ — первый угол · ПКМ — второй угол";
            }
            case NUDGE -> notice = nudge(session, value);
            case SELECT_ZONE -> session.zone = index(value, map.zones.size());
            case ARM -> {
                int selected = index(value, LinkKind.values().length);
                if (selected < 0) return;
                session.tool = LinkKind.values()[selected];
                session.reverse = false;
                session.copyBox = null;
                session.source = null;
                session.entity = null;
                session.corners = false;
                open = false;
                notice = "ПКМ по источнику · Shift + ПКМ — сменить источник";
            }
            case CHECK -> {
                session.issues = validate(level, map);
                notice = session.issues.isEmpty() ? "Проверка пройдена." : "Найдено проблем: " + session.issues.size();
            }
            case VISIT -> {
                int i = index(value, session.issues.size());
                if (i < 0) return;
                var pos = session.issues.get(i).pos();
                if (pos == null) return;
                player.m_8999_(level, pos.m_123341_() + .5, pos.m_123342_() + 1, pos.m_123343_() + .5, at.yaw(), at.pitch());
                open = false;
            }
            case UNDO, REDO -> {
                boolean undo = action == Action.UNDO;
                var changes = (undo ? HISTORY : REDO).get(level);
                if (changes == null || changes.isEmpty()) notice = "Нет действий для отмены.";
                else {
                    var inverse = (undo ? REDO : HISTORY).computeIfAbsent(level, key -> new ArrayDeque<>());
                    inverse.addLast(changes.removeLast().reverse());
                    notice = undo ? "Последнее действие отменено." : "Действие повторено.";
                }
            }
            case EXPORT -> {
                session.issues = validate(level, map);
                if (!session.issues.isEmpty()) notice = "Исправьте проблемы во вкладке «Проверка».";
                else try {
                    var path = MapExport.export(level, map);
                    notice = "Экспортировано: " + path.getFileName();
                    player.m_5661_(Component.m_237113_(path.toString()), false);
                } catch (java.io.IOException error) {
                    notice = "Экспорт: " + error.getMessage();
                }
            }
            case TRIAL -> {
                if (!ArenaSetup.get(level.m_7654_()).complete(level.m_7654_())) notice = "Настройте спавны и хотя бы один выход.";
                else {
                    int role = index(value, Lockdown.Role.values().length);
                    Lockdown.draftTrial(player, role >= 0 ? role : Lockdown.Role.LAB_ASSISTANT.ordinal());
                    return;
                }
            }
            default -> notice = edit(level, () -> apply(player, level, map, session, action, value, at));
        }
        sync(player, session, notice, open);
    }

    private static String apply(ServerPlayer player, ServerLevel level, MapLayout map, Session session, Action action,
                                String value, ArenaSetup.Point point) {
        var selection = session.first == null || session.second == null ? null : MapLayout.Box.between(session.first, session.second);
        String result = switch (action) {
            case ARENA, LOBBY, TRAINING -> {
                if (selection == null || !selection.playableSize()) yield "Выделите область допустимого размера.";
                if (action == Action.ARENA) map.arena = selection;
                if (action == Action.LOBBY) map.lobby = selection;
                if (action == Action.TRAINING) map.training = selection;
                yield "Границы сохранены.";
            }
            case NEW_ZONE, UPDATE_ZONE, ADD_BOX, DELETE_ZONE -> zone(map, session, action, value, selection);
            case LOBBY_ENTRY -> {
                if (map.lobby == null || !map.lobby.contains(point.block())) yield "Встаньте внутри границ лобби.";
                map.lobbyEntry = point;
                yield "Вход лобби сохранён.";
            }
            case TRAINING_ENTRY, DUMMY, TRAP -> {
                if (map.training == null || !map.training.contains(point.block())) yield "Встаньте внутри полигона.";
                if (action == Action.TRAINING_ENTRY) map.trainingEntry = point;
                else {
                    var points = action == Action.TRAP ? map.traps : map.targets;
                    if (points.size() >= 16) yield "Лимит — 16 точек каждого типа.";
                    if (points.stream().noneMatch(p -> p.sameBlock(point))) points.add(point);
                    if (action == Action.DUMMY && map.dummy == null) map.dummy = point;
                }
                yield "Точка сохранена.";
            }
            case REMOVE_TRAINING_POINT -> {
                map.targets.removeIf(p -> p.sameBlock(point));
                map.traps.removeIf(p -> p.sameBlock(point));
                if (map.dummy != null && map.dummy.sameBlock(point)) map.dummy = map.targets.stream().findFirst().orElse(null);
                yield "Точки манекена и ловушки здесь удалены.";
            }
            case TRAINING_RETURN -> {
                map.trainingReturn = point;
                yield "Точка возврата сохранена.";
            }
            case INFECTION -> {
                if (map.arena == null || !map.arena.contains(point.block()) || map.infection.size() >= 32) yield "Выберите место внутри арены. Лимит — 32 спавна.";
                map.infection.removeIf(existing -> existing.sameBlock(point));
                map.infection.add(point);
                yield "Спавн инфекции сохранён.";
            }
            case CLEAR_INFECTION -> {
                boolean removed = map.infection.removeIf(existing -> existing.sameBlock(point));
                yield removed ? "Спавн инфекции удалён." : "Встаньте на точку, которую нужно убрать.";
            }
            case TRANSFORM -> {
                if (selection == null) yield "Выделите участок.";
                var resultBox = MapTransform.apply(level, selection, value, point.block());
                if (resultBox == null) yield "Не удалось выполнить операцию. Проверьте размер, свободное место и полные многоблочные объекты.";
                session.first = resultBox.min();
                session.second = resultBox.max();
                yield "Участок обновлён.";
            }
            case BOX_ROTATE, BOX_LOOT -> {
                var source = session.source;
                if (source == null || !StandardObjectives.box(level.m_8055_(source))) yield "Выберите коробку.";
                var state = level.m_8055_(source);
                if (action == Action.BOX_ROTATE) {
                    level.m_7731_(source, state.m_61124_(StandardObjectives.ANGLE,
                            (state.m_61143_(StandardObjectives.ANGLE) + 1) % 8), 3);
                    yield "Коробка повёрнута.";
                }
                var values = value.split(" ");
                int count = values.length == 3 ? index(values[0], 65) : -1;
                int chance = values.length == 3 ? index(values[1], 101) : -1;
                if (count < 0 || chance < 0) yield "Количество 0–64, шанс 0–100.";
                var stack = player.m_21206_().m_41777_();
                if (count > 0 && stack.m_41619_()) {
                    var existing = map.boxLoot.get(source);
                    if (existing != null) stack = existing.stack().m_41777_();
                }
                if (count > 0 && (stack.m_41619_() || MapTools.isToolkit(stack))) yield "Возьмите предмет во вторую руку.";
                stack.m_41764_(Math.min(count, stack.m_41776_()));
                map.boxLoot.put(source, new MapLayout.Loot(stack, chance, values[2].equals("1"), false));
                level.m_7731_(source, StandardObjectives.boxState(state, false), 3);
                yield "Содержимое коробки сохранено.";
            }
            case DOOR_MODE -> {
                var source = session.source;
                var door = source == null ? null : AccessControl.anchor(level.m_8055_(source), source);
                int mode = index(value, AccessControl.DoorMode.values().length);
                if (door == null || mode < 0) yield "Выберите дверь.";
                var type = AccessControl.DoorMode.values()[mode];
                var zone = RoundItems.accessZone(player.m_21206_());
                if (type == AccessControl.DoorMode.CARD && zone == null) yield "Возьмите ключ-карту зоны во вторую руку.";
                AccessControl.get(level).mode(door, type, zone);
                AccessControl.setDoor(level, door, false);
                yield "Режим двери сохранён.";
            }
            case VENT_LABEL -> {
                if (session.source == null) yield "Выберите люк.";
                var data = value.split("\\|", 2);
                if (value.isEmpty()) yield VentNetwork.get(level).label(level, session.source, null, "");
                int zone = index(data[0], AccessZone.values().length);
                if (zone < 0 || data.length != 2) yield "Выберите локацию и название.";
                yield VentNetwork.get(level).label(level, session.source, AccessZone.values()[zone], data[1]);
            }
            case FLOOR_ITEM -> {
                var loot = FloorLootSpawns.get(level);
                if (session.source == null || !loot.contains(session.source)) yield "Выберите лут на полу.";
                if (value.equals("remove")) {
                    loot.remove(level, session.source);
                    yield "Точка лута удалена.";
                }
                var item = player.m_21206_().m_41777_();
                if (item.m_41619_() || MapTools.isToolkit(item)) yield "Возьмите новый предмет во вторую руку.";
                if (!loot.add(level, session.source, item)) yield "Место перекрыто или это старая случайная точка.";
                FloorLootSpawns.refresh(level, session.source, item, true);
                yield "Предмет обновлён.";
            }
            case CLEAR_CIRCUIT -> {
                if (session.source == null) yield "Выберите щиток.";
                FacilityWiring.get(level).unlink(session.source);
                var wiring = map.links.get(session.source);
                if (wiring != null) wiring.removeIf(link -> link.kind().equals("POWER"));
                yield "Цепь щитка сброшена.";
            }
            case POINT_EDIT -> editPoint(level, map, session.source, point, value);
            case CONFIGURE -> configure(level, map, session, value);
            case REMOVE_OBJECT -> {
                if (session.source == null) yield "Выберите объект.";
                if (session.entity != null) {
                    var old = map.npcs.remove(session.entity);
                    if (old != null) InteractiveLobby.restoreNpcLabel(level, session.entity, old);
                } else {
                    map.interactions.remove(session.source);
                    InteractiveLobby.refresh(level, List.of(session.source));
                }
                yield "Действие убрано.";
            }
            case EXIT_RULE -> {
                if (MapLayout.sourceExit(level, session.source) == null) yield "Выберите центр выхода.";
                var numbers = value.split(" ");
                int minutes = numbers.length == 2 ? index(numbers[0], 61) : -1;
                int generators = numbers.length == 2 ? index(numbers[1], 65) : -1;
                if (minutes < 0 || generators < 0) yield "Укажите минуту (0–60) и число генераторов (0–64).";
                map.exitRules.put(MapLayout.sourceExit(level, session.source).point().block(), new MapLayout.ExitRule(minutes, generators));
                yield "Условия выхода сохранены.";
            }
            case EMERGENCY -> {
                if (selection == null || !List.of("SECTOR", "BLACKOUT", "ISOLATION").contains(value)) yield "Выделите область аварии.";
                map.emergencies.put(value, selection);
                yield "Зона аварии сохранена.";
            }
            case DELETE_LINK -> removeLink(player, level, map, session, value);
            default -> "";
        };
        map.m_77762_();
        return result;
    }

    private static String zone(MapLayout map, Session session, Action action, String value, MapLayout.Box box) {
        if (action == Action.NEW_ZONE) {
            if (box == null || map.zones.size() >= 64) return "Нужно выделение. Лимит — 64 зоны.";
            var zone = zoneDetails(value, List.of(box));
            if (zone == null) return "Введите название, этаж и HEX-цвет.";
            session.zone = map.zones.size();
            map.zones.add(zone);
            return "Зона добавлена.";
        }
        if (session.zone < 0 || session.zone >= map.zones.size()) return "Выберите зону.";
        var old = map.zones.get(session.zone);
        if (action == Action.DELETE_ZONE) {
            map.zones.remove(session.zone);
            session.zone = -1;
            return "Разметка зоны удалена.";
        }
        if (action == Action.UPDATE_ZONE) {
            var zone = zoneDetails(value, old.boxes());
            if (zone == null) return "Введите название, этаж и HEX-цвет.";
            map.zones.set(session.zone, zone);
        } else {
            if (box == null || old.boxes().size() >= MAX_BOXES) return "Нужно выделение. Лимит — 24 области в зоне.";
            var areas = new ArrayList<>(old.boxes());
            areas.add(box);
            map.zones.set(session.zone, new MapLayout.Zone(old.name(), old.floor(), old.color(), List.copyOf(areas)));
        }
        return "Зона обновлена.";
    }

    private static MapLayout.Zone zoneDetails(String value, List<MapLayout.Box> boxes) {
        String[] parts = value.split("\\|", -1);
        if (parts.length != 3 || parts[0].isBlank() || parts[0].length() > 45 || parts[1].length() > 24
                || !parts[2].matches("#?[0-9a-fA-F]{6}")) return null;
        return new MapLayout.Zone(parts[0].strip(), parts[1].strip(), Integer.parseInt(parts[2].replace("#", ""), 16), boxes);
    }

    private static String configure(ServerLevel level, MapLayout map, Session session, String value) {
        if (session.source == null || map.lobby == null && map.training == null) return "Выберите объект лобби или полигона.";
        if ((map.lobby == null || !map.lobby.contains(session.source)) && (map.training == null || !map.training.contains(session.source))) {
            return "Объект должен стоять внутри лобби или полигона.";
        }
        String[] parts = value.split("\\|", 3);
        if (parts.length != 3 || !InteractiveLobby.ACTIONS.contains(parts[0]) || parts[2].length() > 60) return "Проверьте действие и подпись.";
        int role = index(parts[1], Lockdown.Role.values().length);
        if (parts[0].equals("CLASS") && role < 0) return "Выберите класс.";
        var npc = new CompoundTag();
        if (session.entity != null) {
            if (map.lobby == null || !map.lobby.contains(session.source)) return "NPC с действиями помещаются в физическое лобби.";
            var entity = level.m_8791_(session.entity);
            if (entity == null || !entity.m_20086_(npc)) return "NPC недоступен для сохранения.";
            npc.m_128473_("Passengers");
        }
        var object = new MapLayout.Interactive(parts[0], role, parts[2].strip(), npc);
        if (session.entity == null) {
            map.interactions.put(session.source, object);
            InteractiveLobby.refresh(level, List.of(session.source));
        } else {
            map.npcs.put(session.entity, object);
            InteractiveLobby.name(level.m_8791_(session.entity), object.label());
        }
        return "Действие назначено.";
    }

    private static String editPoint(ServerLevel level, MapLayout map, BlockPos pos, ArenaSetup.Point at, String value) {
        if (pos == null) return "Выберите точку.";
        var setup = ArenaSetup.get(level.m_7654_());
        var exit = MapLayout.sourceExit(level, pos);
        if (exit != null) {
            if (value.equals("remove")) {
                setup.editExit(exit.point().block(), exit.radius(), true);
                map.exitRules.remove(exit.point().block());
                var links = map.links.get(exit.point().block());
                if (links != null) links.removeIf(link -> link.kind().equals("EXIT"));
            } else if (exit.kind() == ExitSite.Kind.PLAIN && (value.equals("wide") || value.equals("narrow"))) {
                setup.editExit(exit.point().block(), value.equals("wide") ? 4 : 1.5, false);
            } else return "Ширина меняется у обычного выхода.";
            return "Выход обновлён.";
        }
        String kind = MapObject.pointName(level, map, pos);
        if (kind == null) return "Точка не найдена.";
        var next = new ArenaSetup.Point(at.dimension(), pos.m_123341_() + .5, pos.m_123342_(),
                pos.m_123343_() + .5, at.yaw(), at.pitch());
        boolean remove = value.equals("remove");
        if (setup.editPoint(next, kind, remove)) return "Точка обновлена.";
        ArenaSetup.Point replacement = remove ? null : next;
        switch (kind) {
            case "Инфекция" -> replacePoint(map.infection, pos, replacement);
            case "Манекен" -> {
                replacePoint(map.targets, pos, replacement);
                if (map.dummy != null && map.dummy.block().equals(pos)) map.dummy = replacement;
            }
            case "Ловушка" -> replacePoint(map.traps, pos, replacement);
            case "Вход лобби" -> map.lobbyEntry = replacement;
            case "Вход полигона" -> map.trainingEntry = replacement;
            case "Возврат с полигона" -> map.trainingReturn = replacement;
            default -> { return "Точка не найдена."; }
        }
        return "Точка обновлена.";
    }

    private static void replacePoint(List<ArenaSetup.Point> list, BlockPos pos, ArenaSetup.Point replacement) {
        for (int i = 0; i < list.size(); i++) {
            if (!list.get(i).block().equals(pos)) continue;
            if (replacement == null) list.remove(i);
            else list.set(i, replacement);
            return;
        }
    }

    private static String link(ServerPlayer player, ServerLevel level, Session session, BlockPos target) {
        var map = MapLayout.get(level);
        var source = session.source;
        if (session.reverse) {
            var clicked = target;
            target = source;
            source = clicked;
        }
        var door = AccessControl.anchor(level.m_8055_(target), target);
        var exit = MapLayout.sourceExit(level, target);
        switch (session.tool) {
            case READER -> {
                if (!level.m_8055_(source).m_60713_(AccessControl.READER.get()) || door == null) return "Выберите считыватель и дверь Changed.";
                String error = AccessControl.get(level).changeLink(level, source, door, true);
                if (error != null) return error;
                target = door;
            }
            case POWER -> {
                if (level.m_8055_(source).m_60795_() || GeneratorObjective.center(level, source) != null
                        || FacilitySystems.consumer(level, source) != null) return "Выберите блок щитка.";
                var current = map.links.getOrDefault(source, List.of()).stream().filter(link -> link.kind().equals("POWER")).toList();
                if (current.isEmpty()) {
                    target = GeneratorObjective.center(level, target);
                    if (target == null) return "Сначала укажите генератор.";
                    if (FacilitySystems.reservedGenerator(level, target, source)) return "Генератор уже связан с другим щитком.";
                } else {
                    if (current.size() >= 3) return "Цепь заполнена. Уберите связь из списка.";
                    target = FacilitySystems.consumer(level, target);
                    if (target == null) return "Выберите дверь Changed либо пол в центре лифта.";
                    for (var link : current) if (link.target().equals(target)) return "Это устройство уже в цепи.";
                }
            }
            case TERMINAL -> {
                if (level.m_8055_(source).m_60795_()) return "Выберите блок терминала.";
                var generator = GeneratorObjective.center(level, target);
                if (exit == null && generator == null && !level.m_8055_(target).m_60713_(StandardObjectives.PUMP.get())
                        && !level.m_8055_(target).m_60713_(StandardObjectives.PANEL.get())) return "Выберите задачу или выход.";
                if (exit != null) target = exit.point().block().m_7495_();
                else if (generator != null) target = generator;
            }
            case EXIT -> {
                var from = MapLayout.sourceExit(level, source);
                if (from == null || door == null) return "Выберите центр выхода и дверь Changed.";
                source = from.point().block();
                target = door;
            }
            case GRATE -> {
                if (source.equals(target)) return "Выберите блок пола у противоположного конца.";
                target = target.m_7494_();
            }
            case ISOLATION -> {
                if (door == null) return "Выберите герметичную дверь Changed.";
                target = door;
            }
            case SECTOR -> {
                if (level.m_8055_(target).m_60795_()) return "Выберите блок аварийного щитка.";
            }
            case INTERCOM -> {
                if (!level.m_8055_(source).m_60713_(Intercom.MICROPHONE.get())
                        || !level.m_8055_(target).m_60713_(Intercom.SPEAKER.get())) return "Выберите микрофон и громкоговоритель.";
                return Intercom.wiring(level).link(source, target, true) ? "Интерком связан." : "Связь уже есть или достигнут лимит.";
            }
            case OBJECT -> { return "Выберите действие в меню."; }
        }
        if (source.equals(target) && session.tool != LinkKind.SECTOR) return "Источник и назначение должны отличаться.";
        var destinations = map.links.computeIfAbsent(source, ignored -> new ArrayList<>());
        var link = new MapLayout.Link(session.tool.name(), target);
        if (session.tool == LinkKind.GRATE || session.tool == LinkKind.SECTOR) {
            destinations.removeIf(existing -> existing.kind().equals(link.kind()));
        }
        if (!destinations.contains(link) && destinations.size() < 24) destinations.add(link);
        if (session.tool == LinkKind.POWER) {
            if (session.reverse) {
                session.source = source;
                session.reverse = false;
            }
            if (destinations.stream().filter(entry -> entry.kind().equals("POWER")).count() == 3)
                FacilityWiring.get(level).unlink(source);
        }
        map.m_77762_();
        return "Связь · " + coordinates(source) + " → " + coordinates(target);
    }

    private static List<MapLayout.Link> targets(ServerLevel level, Session session) {
        BlockPos source = selectedLinksPosition(level, session);
        if (source == null) return List.of();
        var map = MapLayout.get(level);
        var access = AccessControl.get(level);
        var wiring = Intercom.wiring(level);
        var entries = new java.util.LinkedHashSet<>(map.links.getOrDefault(source, List.of()));
        access.linkedDoors(source).forEach(pos -> entries.add(new MapLayout.Link("READER", pos)));
        access.readers(source).forEach(pos -> entries.add(new MapLayout.Link("KEYPAD", pos)));
        wiring.speakers(source).forEach(pos -> entries.add(new MapLayout.Link("INTERCOM", pos)));
        wiring.microphones(source).forEach(pos -> entries.add(new MapLayout.Link("MICROPHONE", pos)));
        var facility = FacilityWiring.get(level);
        var legacy = facility.circuit(source);
        if (legacy != null) for (var pos : List.of(legacy.generator(), legacy.first(), legacy.second()))
            entries.add(new MapLayout.Link("LEGACY_POWER", pos));
        if (GeneratorObjective.center(level, source) != null) {
            map.links.forEach((panel, links) -> {
                if (links.stream().filter(link -> link.kind().equals("POWER")).findFirst()
                        .filter(link -> link.target().equals(source)).isPresent())
                    entries.add(new MapLayout.Link("PANEL", panel));
            });
            facility.circuits().stream().filter(circuit -> circuit.generator().equals(source))
                    .forEach(circuit -> entries.add(new MapLayout.Link("PANEL", circuit.panel())));
        }
        return List.copyOf(entries);
    }

    private static String removeLink(ServerPlayer player, ServerLevel level, MapLayout map, Session session, String value) {
        var source = selectedLinksPosition(level, session);
        var entries = targets(level, session);
        int index = index(value, entries.size());
        if (index < 0) return "Выберите связь.";
        var link = entries.get(index);
        var access = AccessControl.get(level);
        var target = link.target();
        switch (link.kind()) {
            case "KEYPAD" -> {
                var error = access.changeLink(level, target, source, false);
                if (error != null) return error;
                removeMapLink(map, target, new MapLayout.Link("READER", source));
            }
            case "READER" -> {
                access.changeLink(level, source, target, false);
                removeMapLink(map, source, link);
            }
            case "INTERCOM" -> Intercom.wiring(level).link(source, target, false);
            case "MICROPHONE" -> Intercom.wiring(level).link(target, source, false);
            case "LEGACY_POWER", "PANEL" -> {
                var panel = link.kind().equals("PANEL") ? target : source;
                FacilityWiring.get(level).unlink(panel);
                var links = map.links.get(panel);
                if (links != null) links.removeIf(entry -> entry.kind().equals("POWER"));
            }
            default -> removeMapLink(map, source, link);
        }
        return "Связь удалена.";
    }

    private static void removeMapLink(MapLayout map, BlockPos source, MapLayout.Link link) {
        var links = map.links.get(source);
        if (links == null) return;
        links.remove(link);
        if (link.kind().equals("POWER") && links.stream().filter(entry -> entry.kind().equals("POWER")).count() < 2)
            links.removeIf(entry -> entry.kind().equals("POWER"));
        if (links.isEmpty()) map.links.remove(source);
    }

    private static BlockPos selectedLinksPosition(ServerLevel level, Session session) {
        var selected = session.source;
        var exit = MapLayout.sourceExit(level, selected);
        if (exit != null) return exit.point().block();
        return selected;
    }

    private static String nudge(Session session, String value) {
        var moves = value.split(" ");
        if (moves.length != 4 || !moves[0].matches("[12]")) return "Выберите угол.";
        try {
            int dx = Integer.parseInt(moves[1]), dy = Integer.parseInt(moves[2]), dz = Integer.parseInt(moves[3]);
            if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != 1) return "Сдвиг по одной оси.";
            if (moves[0].equals("1") && session.first != null) session.first = session.first.m_7918_(dx, dy, dz);
            else if (moves[0].equals("2") && session.second != null) session.second = session.second.m_7918_(dx, dy, dz);
            else return "Сначала отметьте угол.";
            return "Угол передвинут.";
        } catch (NumberFormatException ignored) {
            return "Неверные координаты.";
        }
    }

    static int index(String value, int bound) {
        try {
            int index = Integer.parseInt(value);
            return index >= 0 && index < bound ? index : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static List<MapLayout.Issue> validate(ServerLevel level, MapLayout map) {
        var problems = new ArrayList<MapLayout.Issue>();
        var arena = ArenaSetup.get(level.m_7654_());
        if (map.arena == null) problems.add(new MapLayout.Issue(null, "Не обозначены границы комплекса."));
        if (map.lobby == null || map.lobbyEntry == null) problems.add(new MapLayout.Issue(null, "Не настроено физическое лобби."));
        if (map.training == null || map.trainingEntry == null || map.trainingReturn == null) {
            problems.add(new MapLayout.Issue(null, "Не настроен вход или возврат полигона."));
        }
        var areas = map.exportAreas();
        for (int i = 0; i < areas.size(); i++) for (int j = i + 1; j < areas.size(); j++) {
            if (areas.get(i).intersects(areas.get(j))) problems.add(new MapLayout.Issue(areas.get(j).min(), "Границы комплекса, лобби и полигона пересекаются."));
        }
        if (map.lobby != null) checkPoint(level, problems, map.lobby, map.trainingReturn, "Возврат с полигона");
        for (var zone : map.zones) for (var box : zone.boxes()) {
            if (areas.stream().noneMatch(area -> area.contains(box.min()) && area.contains(box.max())))
                problems.add(new MapLayout.Issue(box.min(), "Зона за границами: " + zone.name()));
        }
        if (map.dummy == null) problems.add(new MapLayout.Issue(null, "Нет точки манекена."));
        if (map.infection.isEmpty()) problems.add(new MapLayout.Issue(null, "Нет спавна инфекции."));
        for (boolean hunter : new boolean[]{false, true}) {
            var spawns = arena.shuffledSpawns(hunter);
            if (spawns.isEmpty()) problems.add(new MapLayout.Issue(null, "Нет спавна " + (hunter ? "охотников." : "выживших.")));
            for (var point : spawns) checkPoint(level, problems, map.arena, point, "Спавн");
        }
        if (arena.exits().stream().noneMatch(exit -> map.arena != null && map.arena.contains(exit.point().block()))) {
            problems.add(new MapLayout.Issue(null, "В комплексе нет выхода."));
        }
        for (var exit : arena.exits()) {
            var position = exit.point().block();
            if (map.training == null || !map.training.contains(position)) checkPoint(level, problems, map.arena, exit.point(), "Выход");
        }
        for (var point : map.infection) checkPoint(level, problems, map.arena, point, "Спавн инфекции");
        checkPoint(level, problems, map.lobby, map.lobbyEntry, "Вход лобби");
        checkPoint(level, problems, map.training, map.trainingEntry, "Вход полигона");
        checkPoint(level, problems, map.training, map.dummy, "Манекен");
        for (var point : map.targets) if (!point.equals(map.dummy)) checkPoint(level, problems, map.training, point, "Манекен");
        for (var point : map.traps) checkPoint(level, problems, map.training, point, "Ловушка");
        for (var entry : map.links.entrySet()) {
            var from = entry.getKey();
            if (!map.contains(from)) problems.add(new MapLayout.Issue(from, "Источник связи за границами."));
            if (level.m_8055_(from).m_60795_() && MapLayout.sourceExit(level, from) == null) {
                problems.add(new MapLayout.Issue(from, "У связи отсутствует исходный объект."));
            }
            var power = entry.getValue().stream().filter(link -> link.kind().equals("POWER")).toList();
            if (!power.isEmpty() && (power.size() != 3 || GeneratorObjective.center(level, power.get(0).target()) == null)) {
                problems.add(new MapLayout.Issue(from, "Щиток должен иметь генератор и два устройства."));
            }
            for (var link : entry.getValue()) {
                if (!map.contains(link.target())) problems.add(new MapLayout.Issue(link.target(), "Цель связи за границами."));
                else if (!link.kind().equals("GRATE") && level.m_8055_(link.target()).m_60795_()
                        && MapLayout.sourceExit(level, link.target()) == null) problems.add(new MapLayout.Issue(link.target(), "Цель связи отсутствует."));
            }
        }
        var loot = FloorLootSpawns.get(level).m_7176_(new CompoundTag()).m_128437_("Points", 10);
        for (int i = 0; i < loot.size(); i++) {
            var pos = MapLayout.pos(loot.m_128728_(i), "Position");
            if (!map.contains(pos) || !FloorLootSpawns.hasSpace(level, pos)) problems.add(new MapLayout.Issue(pos, "Точка лута за границами или перекрыта."));
        }
        var access = AccessControl.get(level);
        var available = java.util.EnumSet.noneOf(AccessZone.class);
        boolean randomBoxes = false;
        for (int i = 0; i < loot.size(); i++) {
            var row = loot.m_128728_(i);
            var zone = RoundItems.accessZone(net.minecraft.world.item.ItemStack.m_41712_(row.m_128469_("Stack")));
            if (zone != null) available.add(zone);
        }
        for (var area : areas) for (var pos : BlockPos.m_121940_(area.min(), area.max())) {
            if (!level.m_46805_(pos)) continue;
            var state = level.m_8055_(pos);
            if (state.m_60713_(AccessControl.READER.get()) && access.linkedDoors(pos).isEmpty())
                problems.add(new MapLayout.Issue(pos.m_7949_(), "Кейпад не привязан к двери."));
            if (StandardObjectives.box(state)) {
                var contents = map.boxLoot.get(pos);
                if (contents == null) randomBoxes = true;
                else if (contents.chance() > 0 && !contents.spent()) {
                    var zone = RoundItems.accessZone(contents.stack());
                    if (zone != null) available.add(zone);
                }
            }
        }
        if (randomBoxes) available.addAll(java.util.EnumSet.allOf(AccessZone.class));
        access.checkDoors(level, problems, available);
        var readers = access.m_7176_(new CompoundTag()).m_128437_("Readers", 10);
        for (int i = 0; i < readers.size(); i++) {
            var entry = readers.m_128728_(i);
            var reader = MapLayout.pos(entry, "Reader");
            var door = MapLayout.pos(entry, "Door");
            if (!map.contains(reader) || !level.m_8055_(reader).m_60713_(AccessControl.READER.get())) problems.add(new MapLayout.Issue(reader, "Считыватель отсутствует или стоит за границами."));
            if (!map.contains(door) || AccessControl.anchor(level.m_8055_(door), door) == null) problems.add(new MapLayout.Issue(door, "Привязанная дверь отсутствует или стоит за границами."));
        }
        for (var vent : VentNetwork.get(level).positions()) {
            if (!map.contains(vent) || level.m_8055_(vent).m_60795_()) problems.add(new MapLayout.Issue(vent, "Люк отсутствует или стоит за границами."));
        }
        map.npcs.forEach((id, object) -> {
            var entity = level.m_8791_(id);
            if (entity == null || map.lobby == null || !map.lobby.contains(entity.m_20183_()))
                problems.add(new MapLayout.Issue(entity == null ? null : entity.m_20183_(), "NPC отсутствует или стоит за границами лобби."));
        });
        map.interactions.forEach((pos, object) -> {
            if (!map.contains(pos) || level.m_8055_(pos).m_60795_()) problems.add(new MapLayout.Issue(pos, "Блок с действием отсутствует или стоит за границами."));
        });
        return List.copyOf(problems);
    }

    private static void checkPoint(ServerLevel level, List<MapLayout.Issue> problems, MapLayout.Box box, ArenaSetup.Point point, String name) {
        if (point == null) return;
        var pos = point.block();
        if (box == null || !box.contains(pos)) problems.add(new MapLayout.Issue(pos, name + " за границами."));
        else if (!FloorLootSpawns.hasSpace(level, pos)) problems.add(new MapLayout.Issue(pos, name + ": нужен свободный проход и пол."));
    }

    private static String coordinates(BlockPos pos) {
        return pos.m_123341_() + " " + pos.m_123342_() + " " + pos.m_123343_();
    }

    private static void sync(ServerPlayer player, Session session, String notice, boolean open) {
        var level = player.m_20194_().m_129783_();
        var map = MapLayout.get(level);
        var tag = new CompoundTag();
        tag.m_128379_("Active", true);
        tag.m_128379_("Open", open);
        tag.m_128359_("Notice", notice == null ? "" : notice);
        if (session.first != null) MapLayout.put(tag, "First", session.first);
        if (session.second != null) MapLayout.put(tag, "Second", session.second);
        tag.m_128405_("Zone", session.zone);
        tag.m_128405_("Angle", session.angle);
        tag.m_128385_("Recent", session.recent.stream().mapToInt(Integer::intValue).toArray());
        tag.m_128405_("Tool", session.tool == null ? -1 : session.tool.ordinal());
        var regions = map.m_7176_(new CompoundTag());
        for (String key : List.of("Arena", "Lobby", "Training", "Zones")) {
            if (regions.m_128441_(key)) tag.m_128365_(key, regions.m_128423_(key));
        }
        if (session.source != null) {
            MapLayout.put(tag, "Source", session.source);
            var selected = MapObject.at(level, session.source);
            var kind = session.entity != null ? MapObject.Kind.NPC : selected == null ? MapObject.Kind.DEVICE : selected.kind();
            tag.m_128359_("Kind", kind.name());
            if (kind == MapObject.Kind.VENT) {
                var label = VentNetwork.get(level).configured(session.source);
                if (label != null) {
                    tag.m_128359_("VentName", label.name());
                    for (var zone : AccessZone.values()) if (zone.label.equals(label.zone())) tag.m_128405_("VentZone", zone.ordinal());
                }
            }
            if (kind == MapObject.Kind.LOOT)
                tag.m_128359_("ItemName", FloorLootSpawns.get(level).item(session.source).m_41786_().getString());
            if (kind == MapObject.Kind.POINT) {
                var name = MapObject.pointName(level, map, session.source);
                if (name != null) tag.m_128359_("PointName", name);
            }
            var exit = MapLayout.sourceExit(level, session.source);
            if (kind == MapObject.Kind.EXIT && exit != null) {
                tag.m_128359_("ExitName", exit.kind().label);
                tag.m_128379_("Plain", exit.kind() == ExitSite.Kind.PLAIN);
            }
            var state = level.m_8055_(session.source);
            var door = AccessControl.anchor(state, session.source);
            if (door != null) {
                var mode = AccessControl.get(level).mode(door);
                tag.m_128359_("SelectedType", "Door");
                tag.m_128359_("DoorMode", mode == null ? "CHANGED" : mode.name());
            }
            if (StandardObjectives.box(state)) {
                tag.m_128359_("SelectedType", "Box");
                var settings = map.boxLoot.get(session.source);
                if (settings != null) tag.m_128365_("Contents", settings.write());
            }
            var rule = map.exitRules.get(selectedLinksPosition(level, session));
            if (rule != null) {
                tag.m_128405_("Minutes", rule.minutes());
                tag.m_128405_("Generators", rule.generators());
            } else if (exit != null) {
                tag.m_128405_("Minutes", RoundRules.STANDARD.opensAt(exit.kind()) / RoundRules.MINUTE);
                tag.m_128405_("Generators", exit.kind().power);
            }
            var positions = new ListTag();
            for (var link : targets(level, session)) {
                var entry = new CompoundTag();
                entry.m_128359_("Kind", link.kind());
                MapLayout.put(entry, "Pos", link.target());
                positions.add(entry);
            }
            tag.m_128365_("Targets", positions);
            var object = session.entity != null ? map.npcs.get(session.entity) : map.interactions.get(session.source);
            if (object != null) {
                tag.m_128359_("ObjectAction", object.action());
                tag.m_128405_("Role", object.role());
                tag.m_128359_("ObjectLabel", object.label());
            }
        }
        var issues = new ListTag();
        for (var issue : session.issues.stream().limit(256).toList()) {
            var entry = new CompoundTag();
            entry.m_128359_("Reason", issue.message());
            if (issue.pos() != null) MapLayout.put(entry, "Pos", issue.pos());
            issues.add(entry);
        }
        tag.m_128365_("Issues", issues);
        HealthSync.mapEditor(player, tag);
        if (!open && notice != null && !notice.isEmpty()) player.m_5661_(Component.m_237113_(notice), true);
    }
}
