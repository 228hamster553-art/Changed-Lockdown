package lockdown;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.ltxprogrammer.changed.block.AbstractLabDoor;
import net.ltxprogrammer.changed.block.AbstractLargeLabDoor;
import net.ltxprogrammer.changed.block.AbstractCustomShapeEntityBlock;
import net.ltxprogrammer.changed.block.NineSection;
import net.ltxprogrammer.changed.block.QuarterSection;
import net.ltxprogrammer.changed.block.entity.OpenableDoor;
import net.ltxprogrammer.changed.init.ChangedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

final class AccessControl extends SavedData {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "lockdown");
    static final RegistryObject<Block> READER = BLOCKS.register("card_reader", Reader::new);
    static final String B01 = "Lockdown · Комплекс B-01 · Переходы";
    private static final Gate[] B01_GATES = {
        new Gate(82, 102, 54, Direction.EAST, 82, 102, 52, AccessZone.WAREHOUSE),
        new Gate(158, 102, 50, Direction.EAST, 158, 102, 48, AccessZone.LABORATORY),
        new Gate(162, 93, 51, Direction.EAST, 162, 93, 49, AccessZone.SAMPLES),
        new Gate(76, 84, 96, Direction.EAST, 76, 84, 94, AccessZone.HOUSING),
        new Gate(130, 75, 52, Direction.SOUTH, 128, 75, 52, AccessZone.FLOODED),
        new Gate(184, 66, 63, Direction.EAST, 184, 66, 61, AccessZone.DEEP),
        new Gate(88, 66, 66, Direction.SOUTH, 86, 66, 66, AccessZone.DARK),
        new Gate(110, 84, 72, Direction.EAST, 110, 84, 70, AccessZone.SERVICE)
    };
    private static final BlockPos[] B01_CARD_POINTS = {
        new BlockPos(31, 101, 44), new BlockPos(75, 101, 57), new BlockPos(143, 101, 50),
        new BlockPos(149, 92, 56), new BlockPos(58, 83, 96), new BlockPos(127, 74, 38),
        new BlockPos(107, 65, 71), new BlockPos(160, 65, 87)
    };
    private static final AccessZone[] B01_CARD_ZONES = {
        AccessZone.WAREHOUSE, AccessZone.LABORATORY, AccessZone.SAMPLES, AccessZone.HOUSING,
        AccessZone.SERVICE, AccessZone.FLOODED, AccessZone.DARK, AccessZone.DEEP
    };

    private final Map<BlockPos, Set<BlockPos>> readers = new HashMap<>();
    private Map<BlockPos, Set<BlockPos>> readersByDoor;
    private final Map<BlockPos, Set<AccessZone>> requiredZones = new HashMap<>();
    private final Set<BlockPos> publicDoors = new LinkedHashSet<>();
    enum DoorMode { MANUAL, CARD, REDSTONE }
    private final Map<BlockPos, DoorMode> modes = new LinkedHashMap<>();
    private final Set<BlockPos> redstoneDoors = new LinkedHashSet<>();
    // Runtime positions include the arena offset. Never persist an unlock across rounds.
    private final Set<BlockPos> unlockedDoors = new LinkedHashSet<>();
    private final Map<UUID, BlockPos> selectedReaders = new HashMap<>();
    private final Set<BlockPos> legacyCaches = new LinkedHashSet<>();
    private boolean b01Installed;
    private boolean b01FloorLoot;
    private boolean b01Keypads;
    private boolean b01ZoneCards;
    private boolean b01DoorZones;
    private boolean separateZones;
    private boolean zoneLayout;

    private AccessControl() {}

    AccessControl(CompoundTag tag) {
        b01Installed = tag.m_128471_("B01");
        b01FloorLoot = tag.m_128471_("B01FloorLoot");
        b01Keypads = tag.m_128471_("B01Keypads");
        b01ZoneCards = tag.m_128471_("B01ZoneCards");
        b01DoorZones = tag.m_128471_("B01DoorZones");
        separateZones = tag.m_128471_("SeparateZones");
        zoneLayout = tag.m_128471_("ZoneLayout");
        ListTag links = tag.m_128437_("Readers", 10);
        for (int i = 0; i < links.size(); i++) {
            CompoundTag entry = links.m_128728_(i);
            var reader = BlockPos.m_122022_(entry.m_128454_("Reader"));
            readers.computeIfAbsent(reader, ignored -> new LinkedHashSet<>()).add(BlockPos.m_122022_(entry.m_128454_("Door")));
        }
        ListTag zones = tag.m_128437_("DoorZones", 10);
        for (int i = 0; i < zones.size(); i++) {
            CompoundTag entry = zones.m_128728_(i);
            AccessZone zone = AccessZone.byId(entry.m_128461_("Zone"));
            if (zone != null) requiredZones.computeIfAbsent(BlockPos.m_122022_(entry.m_128454_("Door")), ignored -> new LinkedHashSet<>()).add(zone);
        }
        for (long position : tag.m_128467_("Caches")) legacyCaches.add(BlockPos.m_122022_(position));
        for (long position : tag.m_128467_("PublicDoors")) publicDoors.add(BlockPos.m_122022_(position));
        var settings = tag.m_128437_("DoorModes", 10);
        for (int i = 0; i < settings.size(); i++) {
            var row = settings.m_128728_(i);
            int mode = row.m_128451_("Mode");
            if (mode >= 0 && mode < DoorMode.values().length) modes.put(MapLayout.pos(row, "Door"), DoorMode.values()[mode]);
        }
        for (long position : tag.m_128467_("RedstoneDoors")) redstoneDoors.add(BlockPos.m_122022_(position));
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
    }

    static AccessControl get(ServerLevel level) {
        return level.m_8895_().m_164861_(AccessControl::new, AccessControl::new, "lockdown_access");
    }

    @Override
    public CompoundTag m_7176_(CompoundTag tag) {
        tag.m_128379_("B01", b01Installed);
        tag.m_128379_("B01FloorLoot", b01FloorLoot);
        tag.m_128379_("B01Keypads", b01Keypads);
        tag.m_128379_("B01ZoneCards", b01ZoneCards);
        tag.m_128379_("B01DoorZones", b01DoorZones);
        tag.m_128379_("SeparateZones", separateZones);
        tag.m_128379_("ZoneLayout", zoneLayout);
        var links = new ListTag();
        readers.forEach((reader, doors) -> doors.forEach(door -> {
            var entry = new CompoundTag();
            entry.m_128356_("Reader", reader.m_121878_());
            entry.m_128356_("Door", door.m_121878_());
            links.add(entry);
        }));
        tag.m_128365_("Readers", links);
        var zones = new ListTag();
        requiredZones.forEach((door, keys) -> keys.forEach(zone -> {
            var entry = new CompoundTag();
            entry.m_128356_("Door", door.m_121878_());
            entry.m_128359_("Zone", zone.id);
            zones.add(entry);
        }));
        tag.m_128365_("DoorZones", zones);
        if (!publicDoors.isEmpty()) {
            tag.m_128388_("PublicDoors", publicDoors.stream().mapToLong(BlockPos::m_121878_).toArray());
        }
        var settings = new ListTag();
        modes.forEach((pos, mode) -> {
            var row = new CompoundTag();
            MapLayout.put(row, "Door", pos);
            row.m_128405_("Mode", mode.ordinal());
            settings.add(row);
        });
        tag.m_128365_("DoorModes", settings);
        if (!redstoneDoors.isEmpty()) {
            tag.m_128388_("RedstoneDoors", redstoneDoors.stream().mapToLong(BlockPos::m_121878_).toArray());
        }
        if (!legacyCaches.isEmpty()) {
            tag.m_128388_("Caches", legacyCaches.stream().mapToLong(BlockPos::m_121878_).toArray());
        }
        return tag;
    }

    boolean isB01() {
        return b01Installed;
    }

    static void initialize(MinecraftServer server) {
        ServerLevel level = server.m_129783_();
        AccessControl access = get(level);
        if (MapLayout.get(level).arena == null && (access.isB01() || server.m_129910_().m_5462_().equals(B01))) {
            access.installB01(level);
            GeneratorObjective.installB01(level);
        }
        for (ServerLevel dimension : server.m_129785_()) {
            AccessControl control = get(dimension);
            if (control.legacyCaches.removeIf(position -> control.moveCardToFloor(dimension, position))) control.m_77762_();
        }
    }

    private void installB01(ServerLevel level) {
        if (!b01Installed) {
            for (int i = 0; i < 6; i++) installGate(level, B01_GATES[i]);
            b01Installed = true;
            m_77762_();
        }
        if (!b01Keypads) {
            for (int i = 0; i < 6; i++) relocateB01Reader(level, B01_GATES[i]);
            b01Keypads = true;
            m_77762_();
        }
        if (!b01DoorZones) {
            for (int i = 0; i < 6; i++) {
                Gate gate = B01_GATES[i];
                BlockPos door = new BlockPos(gate.x, gate.y, gate.z);
                Set<AccessZone> keys = requiredZones.computeIfAbsent(door, ignored -> new LinkedHashSet<>());
                keys.add(gate.zone);
            }
            b01DoorZones = true;
            m_77762_();
        }
        if (!separateZones) {
            boolean allInstalled = true;
            for (int i = 6; i < B01_GATES.length; i++) {
                Gate gate = B01_GATES[i];
                BlockPos center = new BlockPos(gate.x, gate.y, gate.z);
                if (!level.m_8055_(center).m_60713_(ChangedBlocks.LARGE_LAB_DOOR.get())) installGate(level, gate);
                relocateB01Reader(level, gate);
                if (!isLockedDoor(level, center)) {
                    allInstalled = false;
                    continue;
                }
                Gate previous = B01_GATES[gate.zone == AccessZone.DARK ? 1 : 4];
                Set<AccessZone> keys = requiredZones.get(new BlockPos(previous.x, previous.y, previous.z));
                if (keys != null && keys.size() > 1) keys.remove(gate.zone);
            }
            separateZones = allInstalled;
            m_77762_();
        }
        if (!b01FloorLoot) {
            int installed = 0;
            for (int i = 0; i < B01_CARD_POINTS.length; i++) {
                BlockPos position = B01_CARD_POINTS[i];
                if (level.m_7702_(position) instanceof BarrelBlockEntity barrel
                        && "Карты доступа".equals(barrel.m_5446_().getString())) {
                    for (int slot = 0; slot < barrel.m_6643_(); slot++) {
                        if (isCard(barrel.m_8020_(slot))) barrel.m_6836_(slot, ItemStack.f_41583_);
                    }
                    if (barrel.m_7983_()) level.m_7471_(position, false);
                    else barrel.m_6596_();
                }
                if (moveCardToFloor(level, position, B01_CARD_ZONES[i])) {
                    legacyCaches.remove(position);
                    installed++;
                }
            }
            b01FloorLoot = true;
            m_77762_();
            System.getLogger("Lockdown").log(System.Logger.Level.INFO, "B-01: " + installed + " floor card spawns.");
        }
        if (!zoneLayout) {
            var points = FloorLootSpawns.get(level);
            int installed = 0;
            for (int i = 0; i < B01_CARD_POINTS.length; i++) {
                BlockPos position = B01_CARD_POINTS[i];
                if (points.upgradeCard(level, position, B01_CARD_ZONES[i], b01ZoneCards ? AccessZone.values()[i] : null)) installed++;
            }
            b01ZoneCards = true;
            zoneLayout = true;
            m_77762_();
            System.getLogger("Lockdown").log(System.Logger.Level.INFO, "B-01: " + installed + " zone keycards.");
        }
    }

    private boolean moveCardToFloor(ServerLevel level, BlockPos position) {
        return moveCardToFloor(level, position, null);
    }

    private boolean moveCardToFloor(ServerLevel level, BlockPos position, AccessZone zone) {
        var points = FloorLootSpawns.get(level);
        var card = zone == null ? new ItemStack(RoundItems.ACCESS_CARD.get()) : RoundItems.accessCard(zone);
        if (points.add(level, position, card)) return true;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (points.add(level, position.m_121945_(side), card)) return true;
        }
        return false;
    }

    static Direction smallDoorRight(BlockPos anchor, Direction facing) {
        return QuarterSection.BOTTOM_LEFT.getRelative(anchor, facing, QuarterSection.BOTTOM_RIGHT)
                .equals(anchor.m_121945_(facing.m_122427_())) ? facing.m_122427_() : facing.m_122428_();
    }

    static boolean placeSmall(ServerLevel level, BlockPos anchor, Direction facing) {
        Direction right = smallDoorRight(anchor, facing);
        for (int x = -1; x <= 2; x++) for (int y = 0; y < 2; y++) {
            BlockPos part = anchor.m_5484_(right, x).m_6630_(y);
            if (!level.m_46805_(part) || !level.m_8055_(part).m_60795_()) return false;
            BlockPos floor = part.m_7495_();
            if (y == 0 && x >= 0 && x <= 1 && !level.m_8055_(floor).m_60783_(level, floor, Direction.UP)) return false;
        }
        BlockState state = ChangedBlocks.LAB_DOOR.get().m_49966_()
                .m_61124_(HorizontalDirectionalBlock.f_54117_, facing).m_61124_(AbstractLabDoor.OPEN, false);
        for (var section : QuarterSection.values()) {
            var part = QuarterSection.BOTTOM_LEFT.getRelative(anchor, facing, section);
            level.m_7731_(part, state.m_61124_(AbstractLabDoor.SECTION, section), 2);
        }
        get(level).mode(anchor, DoorMode.MANUAL, null);
        return true;
    }

    DoorMode mode(BlockPos original) { return modes.get(original); }
    Set<AccessZone> keys(BlockPos original) { return requiredZones.getOrDefault(original, Set.of()); }
    Set<BlockPos> readers(BlockPos original) {
        var result = new LinkedHashSet<BlockPos>();
        readers.forEach((source, targets) -> { if (targets.contains(original)) result.add(source); });
        return result;
    }

    void mode(BlockPos anchor, DoorMode mode, AccessZone zone) {
        modes.put(anchor, mode);
        if (mode == DoorMode.CARD) requiredZones.put(anchor, new LinkedHashSet<>(Set.of(zone)));
        else requiredZones.remove(anchor);
        unlockedDoors.remove(anchor);
        m_77762_();
    }

    void checkDoors(ServerLevel level, List<MapLayout.Issue> problems, Set<AccessZone> available) {
        requiredZones.forEach((door, keys) -> {
            if (anchor(level.m_8055_(door), door) == null)
                problems.add(new MapLayout.Issue(door, "Настроенная дверь отсутствует."));
            else if (readers(door).isEmpty())
                problems.add(new MapLayout.Issue(door, "Дверь с ключ-картой без кейпада."));
            else if (keys.stream().noneMatch(available::contains))
                problems.add(new MapLayout.Issue(door, "На карте нет подходящей ключ-карты."));
        });
    }

    void transform(MapLayout.Box box, java.util.function.UnaryOperator<BlockPos> point,
                   java.util.function.UnaryOperator<BlockPos> anchors, boolean copy, boolean copyLinks) {
        MapTransform.move(modes, box, anchors, copy);
        MapTransform.move(requiredZones, box, anchors, copy);
        for (var positions : List.of(publicDoors, redstoneDoors)) {
            var moved = positions.stream().filter(box::contains).map(anchors).toList();
            if (!copy) positions.removeIf(box::contains);
            positions.addAll(moved);
        }
        unlockedDoors.removeIf(box::contains);
        var links = new LinkedHashMap<BlockPos, Set<BlockPos>>();
        readers.forEach((reader, doors) -> {
            for (var door : doors) {
                var from = box.contains(reader) ? point.apply(reader) : reader;
                var to = box.contains(door) ? anchors.apply(door) : door;
                if (!copy || copyLinks && (!from.equals(reader) || !to.equals(door))) {
                    links.computeIfAbsent(from, key -> new LinkedHashSet<>()).add(to);
                }
            }
        });
        if (!copy) readers.clear();
        links.forEach((reader, doors) -> readers.computeIfAbsent(reader, key -> new LinkedHashSet<>()).addAll(doors));
        readersByDoor = null;
        m_77762_();
    }

    static boolean placeDoor(ServerLevel level, BlockPos center, Direction facing) {
        for (NineSection section : NineSection.values()) {
            BlockPos part = NineSection.CENTER.getRelative(center, facing, section);
            if (!level.m_8055_(part).m_60795_()) return false;
            if (part.m_123342_() < center.m_123342_() && !level.m_8055_(part.m_7495_()).m_60783_(level, part.m_7495_(), Direction.UP)) return false;
        }
        BlockState door = ChangedBlocks.LARGE_LAB_DOOR.get().m_49966_()
                .m_61124_(HorizontalDirectionalBlock.f_54117_, facing);
        for (NineSection section : NineSection.values()) {
            BlockPos part = NineSection.CENTER.getRelative(center, facing, section);
            level.m_7731_(part, door.m_61124_(AbstractLargeLabDoor.SECTION, section), 2);
        }
        return true;
    }

    private void installGate(ServerLevel level, Gate gate) {
        readersByDoor = null;
        BlockPos center = new BlockPos(gate.x, gate.y, gate.z);
        BlockPos reader = new BlockPos(gate.readerX, gate.readerY, gate.readerZ);
        if (!level.m_8055_(reader).m_60783_(level, reader, gate.direction)) return;
        Direction face = gate.direction == Direction.EAST ? Direction.SOUTH : Direction.EAST;
        BlockPos near = reader.m_121945_(face);
        for (Direction side : new Direction[]{gate.direction, gate.direction.m_122424_()}) {
            if (!level.m_8055_(near.m_121945_(side)).m_60795_()) return;
        }
        if (!placeDoor(level, center, gate.direction)) return;
        if (gate.zone == AccessZone.DARK || gate.zone == AccessZone.SERVICE) {
            BlockState keypad = READER.get().m_49966_().m_61124_(HorizontalDirectionalBlock.f_54117_, face);
            for (Direction side : new Direction[]{gate.direction, gate.direction.m_122424_()}) {
                BlockPos position = near.m_121945_(side);
                level.m_7731_(position, keypad, 3);
                readers.computeIfAbsent(position, ignored -> new LinkedHashSet<>()).add(center);
            }
            requiredZones.computeIfAbsent(center, ignored -> new LinkedHashSet<>()).add(gate.zone);
            return;
        }
        level.m_7731_(reader, READER.get().m_49966_(), 2);
        readers.computeIfAbsent(reader, ignored -> new LinkedHashSet<>()).add(center);
        requiredZones.computeIfAbsent(center, ignored -> new LinkedHashSet<>()).add(gate.zone);
    }

    private void relocateB01Reader(ServerLevel level, Gate gate) {
        BlockPos old = new BlockPos(gate.readerX, gate.readerY, gate.readerZ);
        Set<BlockPos> doors = readers.get(old);
        if (doors == null || !level.m_8055_(old).m_60713_(READER.get())) return;
        Direction face = gate.direction == Direction.EAST ? Direction.SOUTH : Direction.EAST;
        BlockPos near = old.m_121945_(face);
        BlockPos first = near.m_121945_(gate.direction);
        BlockPos second = near.m_121945_(gate.direction.m_122424_());
        BlockState keypad = READER.get().m_49966_().m_61124_(HorizontalDirectionalBlock.f_54117_, face);
        if (!level.m_8055_(first).m_60795_() || !level.m_8055_(second).m_60795_()
                || !keypad.m_60710_(level, first) || !keypad.m_60710_(level, second)) return;
        level.m_7731_(first, keypad, 3);
        level.m_7731_(second, keypad, 3);
        readers.put(first, new LinkedHashSet<>(doors));
        readers.put(second, new LinkedHashSet<>(doors));
        readers.remove(old);
        readersByDoor = null;
        String material = gate.zone == AccessZone.DARK ? "black_concrete" : "gray_concrete";
        Block wall = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", material));
        level.m_7731_(old, wall.m_49966_(), 3);
    }

    String changeLink(ServerLevel level, BlockPos reader, BlockPos door, boolean add) {
        BlockPos anchor = anchor(level.m_8055_(door), door);
        if (!level.m_8055_(reader).m_60713_(READER.get())) return "Считыватель не найден.";
        if (anchor == null) return "Укажите дверь Changed.";
        Set<BlockPos> doors = readers.computeIfAbsent(reader.m_7949_(), ignored -> new LinkedHashSet<>());
        if (add) {
            if (doors.contains(anchor)) return "Эта дверь уже привязана.";
            doors.add(anchor);
            unlockedDoors.remove(anchor);
            setDoor(level, anchor, false);
        } else {
            if (!doors.remove(anchor)) {
                if (doors.isEmpty()) readers.remove(reader);
                return "Эта дверь не привязана.";
            }
            if (doors.isEmpty()) readers.remove(reader);
        }
        readersByDoor = null;
        m_77762_();
        return null;
    }

    String setZone(ServerLevel level, BlockPos position, AccessZone zone) {
        BlockPos door = anchor(level.m_8055_(position), position);
        if (door == null || !isLockedDoor(level, position)) return null;
        requiredZones.put(door, new LinkedHashSet<>(Set.of(zone)));
        unlockedDoors.remove(door);
        setDoor(level, door, false);
        m_77762_();
        return "Доступ к двери: " + zone.label + ".";
    }

    String placeOrLink(ServerPlayer player, ServerLevel level, BlockPos clicked, Direction face) {
        BlockState surface = level.m_8055_(clicked);
        if (surface.m_60713_(READER.get())) {
            selectedReaders.put(player.m_20148_(), clicked.m_7949_());
            return "Пульт выбран. ПКМ по двери Changed — привязать.";
        }
        if (anchor(surface, clicked) != null) {
            String result = editLink(player, level, clicked);
            return result == null ? "Сначала поставьте пульт или выберите его через ПКМ." : result;
        }
        if (face == Direction.DOWN) return "Выберите стену или верхнюю грань пола.";
        BlockPos at = clicked.m_121945_(face);
        if (!level.m_8055_(at).m_60795_()) return "Перед стеной нужен свободный блок.";
        Direction facing = face == Direction.UP ? player.m_6350_().m_122424_() : face;
        BlockState reader = READER.get().m_49966_().m_61124_(HorizontalDirectionalBlock.f_54117_, facing);
        if (!reader.m_60710_(level, at)) return "Нужна твёрдая опора под считывателем или за ним.";
        if (!level.m_7731_(at, reader, 3)) return "Не удалось поставить считыватель.";
        readers.remove(at);
        readersByDoor = null;
        m_77762_();
        selectedReaders.put(player.m_20148_(), at);
        return "Пульт установлен. ПКМ по двери Changed — привязать.";
    }

    String editLink(ServerPlayer player, ServerLevel level, BlockPos position) {
        UUID id = player.m_20148_();
        BlockState state = level.m_8055_(position);
        if (player.m_20161_() && state.m_60713_(READER.get())) {
            if (position.equals(selectedReaders.get(id))) {
                selectedReaders.remove(id);
                return "Настройка считывателя завершена.";
            }
            selectedReaders.put(id, position.m_7949_());
            return "Пульт выбран. ПКМ по двери пустой рукой добавляет или убирает её.";
        }
        BlockPos reader = selectedReaders.get(id);
        BlockPos door = anchor(state, position);
        if (reader == null || door == null) return null;
        if (!level.m_8055_(reader).m_60713_(READER.get())) {
            selectedReaders.remove(id);
            return "Выбранный считыватель убран.";
        }
        boolean add = !readers.getOrDefault(reader, Set.of()).contains(door);
        String error = changeLink(level, reader, door, add);
        if (error != null) return error;
        return (add ? "Дверь привязана." : "Дверь отвязана.") + " Дверей у пульта: "
                + readers.getOrDefault(reader, Set.of()).size() + ".";
    }

    static void clearSelection(ServerPlayer player) {
        for (ServerLevel level : player.m_20194_().m_129785_()) get(level).selectedReaders.remove(player.m_20148_());
    }

    Set<BlockPos> linkedDoors(BlockPos reader) { return Set.copyOf(readers.getOrDefault(reader, Set.of())); }

    private boolean publicDoor(BlockPos originalDoor) {
        DoorMode mode = modes.get(originalDoor);
        return mode == DoorMode.MANUAL || mode == null && publicDoors.contains(originalDoor) && !requiredZones.containsKey(originalDoor);
    }

    boolean publicReader(ArenaInstance arena, BlockPos reader) {
        return readers.getOrDefault(arena.original(reader), Set.of()).stream().anyMatch(this::publicDoor);
    }

    boolean publicDoor(ServerLevel level, BlockPos position) {
        BlockPos door = anchor(level.m_8055_(position), position);
        return door != null && publicDoor(Lockdown.arena(level, door).original(door));
    }

    boolean redstoneDoor(ServerLevel level, BlockPos anchor) {
        BlockPos original = Lockdown.arena(level, anchor).original(anchor);
        DoorMode mode = modes.get(original);
        return mode == null ? redstoneDoors.contains(original) : mode == DoorMode.REDSTONE;
    }

    static boolean redstonePowered(ServerLevel level, BlockPos anchor) {
        if (level.m_277185_(anchor.m_7495_(), Direction.DOWN) > 0) return true;
        var state = level.m_8055_(anchor);
        if (!(state.m_60734_() instanceof AbstractLabDoor)) return false;
        var facing = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
        var other = QuarterSection.BOTTOM_LEFT.getRelative(anchor, facing, QuarterSection.BOTTOM_RIGHT);
        return level.m_277185_(other.m_7495_(), Direction.DOWN) > 0;
    }

    boolean unlocked(BlockPos anchor) {
        return unlockedDoors.contains(anchor);
    }

    Set<AccessZone> linkedZones(ServerLevel level, ArenaInstance arena) {
        var zones = java.util.EnumSet.noneOf(AccessZone.class);
        readers.forEach((reader, doors) -> {
            if (!level.m_8055_(arena.at(reader)).m_60713_(READER.get())) return;
            for (var door : doors) {
                if (anchor(level.m_8055_(arena.at(door)), arena.at(door)) != null) {
                    zones.addAll(requiredZones.getOrDefault(door, Set.of()));
                }
            }
        });
        return zones;
    }

    boolean isLockedDoor(ServerLevel level, BlockPos part) {
        BlockPos anchor = anchor(level.m_8055_(part), part);
        if (anchor == null) return false;
        var arena = Lockdown.arena(level, anchor);
        var mode = modes.get(arena.original(anchor));
        if (mode != null) return mode == DoorMode.CARD;
        if (readersByDoor == null) {
            readersByDoor = new HashMap<>();
            readers.forEach((reader, doors) -> doors.forEach(door ->
                    readersByDoor.computeIfAbsent(door, ignored -> new LinkedHashSet<>()).add(reader)));
        }
        return readersByDoor.getOrDefault(arena.original(anchor), Set.of()).stream()
                .anyMatch(reader -> level.m_8055_(arena.at(reader)).m_60713_(READER.get()));
    }

    static void closeDoors(MinecraftServer server, ArenaInstance arena) {
        for (ServerLevel level : server.m_129785_()) {
            AccessControl access = get(level);
            Set<BlockPos> doors = new LinkedHashSet<>();
            access.readers.values().forEach(doors::addAll);
            doors.addAll(access.modes.keySet());
            for (BlockPos door : doors) {
                BlockPos anchor = arena.at(door);
                access.unlockedDoors.remove(anchor);
                setDoor(level, anchor, false);
            }
        }
    }

    static boolean isCard(ItemStack stack) {
        var item = stack.m_41720_();
        return item == RoundItems.ACCESS_CARD.get() || RoundItems.isLocationCard(stack)
                || new ResourceLocation("changed_addon", "keycard").equals(ForgeRegistries.ITEMS.getKey(item));
    }

    static BlockPos anchor(BlockState state, BlockPos part) {
        if (state.m_60734_() instanceof AbstractLargeLabDoor) {
            return state.m_61143_(AbstractLargeLabDoor.SECTION).getRelative(part,
                    state.m_61143_(HorizontalDirectionalBlock.f_54117_), NineSection.CENTER);
        }
        if (state.m_60734_() instanceof AbstractLabDoor) {
            return state.m_61143_(AbstractLabDoor.SECTION).getRelative(part,
                    state.m_61143_(HorizontalDirectionalBlock.f_54117_), QuarterSection.BOTTOM_LEFT);
        }
        return state.m_60734_() instanceof OpenableDoor ? part : null;
    }

    static boolean setDoor(ServerLevel level, BlockPos position, boolean open) {
        BlockState state = level.m_8055_(position);
        if (!(state.m_60734_() instanceof OpenableDoor door)) return false;
        if (open) {
            var access = get(level);
            if (access.isLockedDoor(level, position) && !access.unlocked(anchor(state, position))) return false;
        }
        if (door.isOpen(state, level, position) == open) return true;
        if (open) return door.openDoor(state, level, position);
        return door.closeDoor(state, level, position);
    }

    private record Gate(int x, int y, int z, Direction direction, int readerX, int readerY, int readerZ, AccessZone zone) {}

    private static final class Reader extends HorizontalDirectionalBlock {
        Reader() {
            super(BlockBehaviour.Properties.m_60926_(
                    ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", "iron_block"))).m_60955_());
        }

        @Override
        protected void m_7926_(StateDefinition.Builder<Block, BlockState> builder) {
            builder.m_61104_(f_54117_);
        }

        @Override
        public BlockState m_5573_(BlockPlaceContext context) {
            Direction face = context.m_43719_();
            if (face == Direction.DOWN) return null;
            if (face == Direction.UP) face = context.m_8125_().m_122424_();
            return m_49966_().m_61124_(f_54117_, face);
        }

        @Override
        public VoxelShape m_6079_(BlockState state, BlockGetter level, BlockPos position) {
            var keypad = ChangedBlocks.KEYPAD.get();
            return keypad.m_6079_(keypad.m_49966_().m_61124_(AbstractCustomShapeEntityBlock.FACING,
                    state.m_61143_(f_54117_)), level, position);
        }

        @Override
        public VoxelShape m_7952_(BlockState state, BlockGetter level, BlockPos position) {
            return m_6079_(state, level, position);
        }

        @Override
        public VoxelShape m_5939_(BlockState state, BlockGetter level, BlockPos position,
                net.minecraft.world.phys.shapes.CollisionContext context) {
            return m_6079_(state, level, position);
        }

        @Override
        public VoxelShape m_5940_(BlockState state, BlockGetter level, BlockPos position,
                net.minecraft.world.phys.shapes.CollisionContext context) {
            return m_6079_(state, level, position);
        }

        @Override
        public boolean m_7898_(BlockState state, LevelReader level, BlockPos position) {
            Direction face = state.m_61143_(f_54117_);
            BlockPos wall = position.m_121945_(face.m_122424_());
            BlockPos floor = position.m_7495_();
            return level.m_8055_(wall).m_60783_(level, wall, face)
                    || level.m_8055_(floor).m_60783_(level, floor, Direction.UP);
        }

        @Override
        public BlockState m_7417_(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                BlockPos position, BlockPos neighborPosition) {
            if ((direction == Direction.DOWN || direction == state.m_61143_(f_54117_).m_122424_())
                    && !m_7898_(state, level, position)) {
                return net.minecraft.world.level.block.Blocks.f_50016_.m_49966_();
            }
            return super.m_7417_(state, direction, neighbor, level, position, neighborPosition);
        }

        @Override
        public InteractionResult m_6227_(BlockState state, Level level, BlockPos position, Player player,
                InteractionHand hand, BlockHitResult hit) {
            if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
                var arena = Lockdown.arena(serverPlayer);
                var access = get(serverLevel);
                Set<BlockPos> doors = access.readers.getOrDefault(arena.original(position), Set.of());
                boolean publicReader = access.publicReader(arena, position);
                boolean canUseCard = Lockdown.canUseReader(serverPlayer);
                boolean canUsePublic = publicReader && (Lockdown.editing(serverPlayer) || Lockdown.activeVitals(serverPlayer) != null);
                boolean hasCard = isCard(player.m_21120_(hand));
                String message;
                if (doors.isEmpty()) message = "Считыватель не привязан к дверям.";
                else if (!Lockdown.round(serverPlayer).facility.grid(position)) message = "Считыватель обесточен.";
                else if (!canUseCard && !canUsePublic) message = "Считыватель доступен в раунде.";
                else if (!hasCard && !canUsePublic) message = "Возьмите карту доступа в руку.";
                else {
                    boolean open = !player.m_20161_();
                    AccessZone card = RoundItems.accessZone(player.m_21120_(hand));
                    Set<AccessZone> allowed = new LinkedHashSet<>();
                    int switched = 0;
                    int alreadyUnlocked = 0;
                    int switchedWithCard = 0;
                    int denied = 0;
                    for (BlockPos door : doors) {
                        BlockPos target = arena.at(door);
                        if (access.unlocked(target)) {
                            if (open && access.redstoneDoors.contains(door) && !redstonePowered(serverLevel, target)
                                    && Lockdown.round(serverPlayer).facility.doorPowered(target)) {
                                setDoor(serverLevel, target, true);
                            }
                            alreadyUnlocked++;
                            continue;
                        }
                        if (access.modes.get(door) == DoorMode.REDSTONE) continue;
                        boolean publicDoor = access.publicDoor(door);
                        if (publicDoor ? !canUsePublic : !canUseCard || !hasCard) continue;
                        Set<AccessZone> keys = access.requiredZones.getOrDefault(door, Set.of());
                        allowed.addAll(keys);
                        if (!keys.isEmpty() && (card == null || !keys.contains(card))) {
                            denied++;
                            continue;
                        }
                        if (!Lockdown.round(serverPlayer).facility.doorPowered(target)) continue;
                        if (open) access.unlockedDoors.add(target);
                        if (setDoor(serverLevel, target, open)) {
                            switched++;
                            if (!publicDoor) switchedWithCard++;
                        } else if (open) {
                            access.unlockedDoors.remove(target);
                        }
                    }
                    if (open && switchedWithCard > 0 && card != null) {
                        RoundExtras.event(serverPlayer, "card_door");
                        var round = Lockdown.round(serverPlayer);
                        var stats = round.report.player(serverPlayer.m_20148_());
                        if (stats != null && stats.activity.contains("card:" + card.name()))
                            RoundExtras.event(serverPlayer.m_20194_(), round, serverPlayer.m_20148_(), "zone_cards", card.name());
                    }
                    message = switched > 0
                            ? (open ? "Разблокировано дверей: " : "Закрыто дверей: ") + switched + "."
                            : denied > 0 ? "Нужна карта: " + String.join(", ", allowed.stream().map(zone -> zone.label).toList())
                            : alreadyUnlocked > 0 ? "Дверь уже разблокирована." : "Двери не переключились.";
                }
                serverPlayer.m_5661_(Component.m_237113_(message), true);
            }
            return InteractionResult.m_19078_(level.f_46443_);
        }
    }
}
