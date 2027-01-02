package lockdown;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class MapLayout extends SavedData {
    static final String ID = "lockdown_layout";

    record Box(BlockPos min, BlockPos max) {
        static Box between(BlockPos a, BlockPos b) {
            return new Box(new BlockPos(Math.min(a.m_123341_(), b.m_123341_()), Math.min(a.m_123342_(), b.m_123342_()),
                    Math.min(a.m_123343_(), b.m_123343_())),
                    new BlockPos(Math.max(a.m_123341_(), b.m_123341_()), Math.max(a.m_123342_(), b.m_123342_()),
                            Math.max(a.m_123343_(), b.m_123343_())));
        }

        boolean contains(BlockPos p) {
            return p.m_123341_() >= min.m_123341_() && p.m_123341_() <= max.m_123341_()
                    && p.m_123342_() >= min.m_123342_() && p.m_123342_() <= max.m_123342_()
                    && p.m_123343_() >= min.m_123343_() && p.m_123343_() <= max.m_123343_();
        }

        boolean intersects(Box other) {
            return min.m_123341_() <= other.max.m_123341_() && max.m_123341_() >= other.min.m_123341_()
                    && min.m_123342_() <= other.max.m_123342_() && max.m_123342_() >= other.min.m_123342_()
                    && min.m_123343_() <= other.max.m_123343_() && max.m_123343_() >= other.min.m_123343_();
        }

        int width() { return max.m_123341_() - min.m_123341_() + 1; }
        int height() { return max.m_123342_() - min.m_123342_() + 1; }
        int depth() { return max.m_123343_() - min.m_123343_() + 1; }
        boolean playableSize() {
            return width() <= 1024 && height() <= 384 && depth() <= 1024 && (long) width() * height() * depth() <= 8_000_000;
        }
        String dimensions() { return width() + " × " + height() + " × " + depth(); }
        BlockPos[] limits() { return new BlockPos[]{min, max}; }
        CompoundTag write() {
            var tag = new CompoundTag();
            put(tag, "Min", min);
            put(tag, "Max", max);
            return tag;
        }
        static Box read(CompoundTag tag) { return between(pos(tag, "Min"), pos(tag, "Max")); }
    }

    record Zone(String name, String floor, int color, List<Box> boxes) {}
    record Interactive(String action, int role, String label, CompoundTag npc) {}
    enum LinkKind {
        READER("Считыватель → двери"), POWER("Щиток → генератор и два устройства"),
        TERMINAL("Терминал → задачи и выход"), EXIT("Выход → двери"),
        GRATE("Решётка → выход обхода"), ISOLATION("Изоляция → дверь"), SECTOR("Сектор → щиток"),
        OBJECT("Объект лобби / полигона"), INTERCOM("Микрофон → громкоговорители");
        final String label;
        LinkKind(String label) { this.label = label; }
    }

    record Link(String kind, BlockPos target) {}
    record ExitRule(int minutes, int generators) {}
    record Issue(BlockPos pos, String message) {}

    Box arena, lobby, training;
    ArenaSetup.Point lobbyEntry, trainingEntry, trainingReturn, dummy;
    final List<ArenaSetup.Point> targets = new ArrayList<>();
    final List<ArenaSetup.Point> traps = new ArrayList<>();
    final List<ArenaSetup.Point> infection = new ArrayList<>();
    final List<Zone> zones = new ArrayList<>();
    final Map<BlockPos, Interactive> interactions = new LinkedHashMap<>();
    final Map<UUID, Interactive> npcs = new LinkedHashMap<>();
    final Map<BlockPos, List<Link>> links = new LinkedHashMap<>();
    record Loot(net.minecraft.world.item.ItemStack stack, int chance, boolean refill, boolean spent) {
        Loot spent(boolean value) { return new Loot(stack, chance, refill, value); }
        CompoundTag write() {
            var tag = new CompoundTag();
            tag.m_128365_("Item", stack.m_41739_(new CompoundTag()));
            tag.m_128405_("Chance", chance);
            tag.m_128379_("Refill", refill);
            tag.m_128379_("Spent", spent);
            return tag;
        }
        static Loot read(CompoundTag tag) {
            return new Loot(net.minecraft.world.item.ItemStack.m_41712_(tag.m_128469_("Item")),
                    tag.m_128451_("Chance"), tag.m_128471_("Refill"), tag.m_128471_("Spent"));
        }
    }

    final Map<BlockPos, Loot> boxLoot = new LinkedHashMap<>();
    final Map<BlockPos, ExitRule> exitRules = new LinkedHashMap<>();
    final Map<String, Box> emergencies = new LinkedHashMap<>();

    private MapLayout() {}
    MapLayout(CompoundTag tag) { restore(tag); }

    static MapLayout get(ServerLevel level) {
        return level.m_8895_().m_164861_(MapLayout::new, MapLayout::new, ID);
    }

    void restore(CompoundTag tag) {
        arena = tag.m_128441_("Arena") ? Box.read(tag.m_128469_("Arena")) : null;
        lobby = tag.m_128441_("Lobby") ? Box.read(tag.m_128469_("Lobby")) : null;
        training = tag.m_128441_("Training") ? Box.read(tag.m_128469_("Training")) : null;
        lobbyEntry = point(tag, "LobbyEntry");
        trainingEntry = point(tag, "TrainingEntry");
        trainingReturn = point(tag, "TrainingReturn");
        dummy = point(tag, "Dummy");
        readPoints(tag, "Targets", targets);
        readPoints(tag, "Traps", traps);
        infection.clear();
        var points = tag.m_128437_("Infection", 10);
        for (int i = 0; i < points.size(); i++) infection.add(ArenaSetup.Point.read(points.m_128728_(i)));
        zones.clear();
        var savedZones = tag.m_128437_("Zones", 10);
        for (int i = 0; i < savedZones.size(); i++) {
            var entry = savedZones.m_128728_(i);
            var boxes = entry.m_128437_("Boxes", 10);
            var area = new ArrayList<Box>();
            for (int j = 0; j < boxes.size(); j++) area.add(Box.read(boxes.m_128728_(j)));
            zones.add(new Zone(entry.m_128461_("Name"), entry.m_128461_("Floor"), entry.m_128451_("Color"), List.copyOf(area)));
        }
        interactions.clear();
        npcs.clear();
        var objects = tag.m_128437_("Objects", 10);
        for (int i = 0; i < objects.size(); i++) {
            var entry = objects.m_128728_(i);
            var object = new Interactive(entry.m_128461_("Action"), entry.m_128451_("Role"),
                    entry.m_128461_("Label"), entry.m_128469_("Npc"));
            if (entry.m_128403_("UUID")) npcs.put(entry.m_128342_("UUID"), object);
            else interactions.put(pos(entry, "Pos"), object);
        }
        links.clear();
        var savedLinks = tag.m_128437_("Links", 10);
        for (int i = 0; i < savedLinks.size(); i++) {
            var entry = savedLinks.m_128728_(i);
            links.computeIfAbsent(pos(entry, "Source"), ignored -> new ArrayList<>())
                    .add(new Link(entry.m_128461_("Kind"), pos(entry, "Target")));
        }
        boxLoot.clear();
        var boxes = tag.m_128437_("BoxLoot", 10);
        for (int i = 0; i < boxes.size(); i++) {
            var row = boxes.m_128728_(i);
            boxLoot.put(pos(row, "Pos"), Loot.read(row));
        }
        exitRules.clear();
        var rules = tag.m_128437_("ExitRules", 10);
        for (int i = 0; i < rules.size(); i++) {
            var entry = rules.m_128728_(i);
            exitRules.put(pos(entry, "Pos"), new ExitRule(entry.m_128451_("Minutes"), entry.m_128451_("Generators")));
        }
        emergencies.clear();
        var events = tag.m_128469_("Emergencies");
        for (String key : events.m_128431_()) emergencies.put(key, Box.read(events.m_128469_(key)));
        m_77762_();
    }

    @Override public CompoundTag m_7176_(CompoundTag tag) {
        if (arena != null) tag.m_128365_("Arena", arena.write());
        if (lobby != null) tag.m_128365_("Lobby", lobby.write());
        if (training != null) tag.m_128365_("Training", training.write());
        save(tag, "LobbyEntry", lobbyEntry);
        save(tag, "TrainingEntry", trainingEntry);
        save(tag, "TrainingReturn", trainingReturn);
        save(tag, "Dummy", dummy);
        writePoints(tag, "Targets", targets);
        writePoints(tag, "Traps", traps);
        var points = new ListTag();
        infection.forEach(point -> points.add(point.write()));
        tag.m_128365_("Infection", points);
        var savedZones = new ListTag();
        for (var zone : zones) {
            var entry = new CompoundTag();
            entry.m_128359_("Name", zone.name());
            entry.m_128359_("Floor", zone.floor());
            entry.m_128405_("Color", zone.color());
            var boxes = new ListTag();
            zone.boxes().forEach(box -> boxes.add(box.write()));
            entry.m_128365_("Boxes", boxes);
            savedZones.add(entry);
        }
        tag.m_128365_("Zones", savedZones);
        var objects = new ListTag();
        interactions.forEach((pos, object) -> {
            var entry = write(object);
            put(entry, "Pos", pos);
            objects.add(entry);
        });
        npcs.forEach((id, object) -> {
            var entry = write(object);
            entry.m_128362_("UUID", id);
            objects.add(entry);
        });
        tag.m_128365_("Objects", objects);
        var savedLinks = new ListTag();
        links.forEach((source, targets) -> targets.forEach(link -> {
            var entry = new CompoundTag();
            put(entry, "Source", source);
            put(entry, "Target", link.target());
            entry.m_128359_("Kind", link.kind());
            savedLinks.add(entry);
        }));
        tag.m_128365_("Links", savedLinks);
        var loot = new ListTag();
        boxLoot.forEach((position, contents) -> {
            var row = contents.write();
            put(row, "Pos", position);
            loot.add(row);
        });
        tag.m_128365_("BoxLoot", loot);
        var rules = new ListTag();
        exitRules.forEach((pos, rule) -> {
            var entry = new CompoundTag();
            put(entry, "Pos", pos);
            entry.m_128405_("Minutes", rule.minutes());
            entry.m_128405_("Generators", rule.generators());
            rules.add(entry);
        });
        tag.m_128365_("ExitRules", rules);
        var events = new CompoundTag();
        emergencies.forEach((key, box) -> events.m_128365_(key, box.write()));
        tag.m_128365_("Emergencies", events);
        return tag;
    }

    private static CompoundTag write(Interactive object) {
        var tag = new CompoundTag();
        tag.m_128359_("Action", object.action());
        tag.m_128405_("Role", object.role());
        tag.m_128359_("Label", object.label());
        tag.m_128365_("Npc", object.npc().m_6426_());
        return tag;
    }

    static void put(CompoundTag tag, String key, BlockPos p) {
        tag.m_128356_(key, p.m_121878_());
    }

    static BlockPos pos(CompoundTag tag, String key) {
        return BlockPos.m_122022_(tag.m_128454_(key));
    }

    private static void readPoints(CompoundTag tag, String key, List<ArenaSetup.Point> points) {
        points.clear();
        var list = tag.m_128437_(key, 10);
        for (int i = 0; i < list.size(); i++) points.add(ArenaSetup.Point.read(list.m_128728_(i)));
    }

    private static void writePoints(CompoundTag tag, String key, List<ArenaSetup.Point> points) {
        var list = new ListTag();
        points.forEach(point -> list.add(point.write()));
        tag.m_128365_(key, list);
    }

    private static void save(CompoundTag tag, String key, ArenaSetup.Point point) {
        if (point != null) tag.m_128365_(key, point.write());
    }

    private static ArenaSetup.Point point(CompoundTag tag, String key) {
        return tag.m_128441_(key) ? ArenaSetup.Point.read(tag.m_128469_(key)) : null;
    }

    static ExitSite sourceExit(ServerLevel level, BlockPos p) {
        if (p == null) return null;
        return ArenaSetup.get(level.m_7654_()).exits().stream()
                .filter(exit -> exit.point().block().equals(p) || exit.point().block().m_7495_().equals(p)).findFirst().orElse(null);
    }

    boolean contains(BlockPos pos) {
        return arena != null && arena.contains(pos) || lobby != null && lobby.contains(pos) || training != null && training.contains(pos);
    }

    List<Box> exportAreas() {
        var boxes = new ArrayList<Box>(3);
        if (arena != null) boxes.add(arena);
        if (lobby != null) boxes.add(lobby);
        if (training != null) boxes.add(training);
        return boxes;
    }
}
