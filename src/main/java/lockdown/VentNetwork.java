package lockdown;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.ltxprogrammer.changed.block.DuctBlock;
import net.ltxprogrammer.changed.init.ChangedBlocks;
import net.ltxprogrammer.changed.init.ChangedTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.registries.MissingMappingsEvent;

public final class VentNetwork extends SavedData {
    static final int LIMIT = 128;
    static final int NAME_LENGTH = 40;
    record Hatch(String zone, String name) {}
    record Entrance(BlockPos hatch, BlockPos duct, Hatch label) {}
    private final Map<BlockPos, Hatch> labels = new LinkedHashMap<>();
    private boolean installed, trainingExpansion;

    static VentNetwork get(ServerLevel level) {
        return level.m_8895_().m_164861_(VentNetwork::new, VentNetwork::new, "lockdown_vents");
    }

    private VentNetwork() {}

    void transform(MapLayout.Box box, java.util.function.UnaryOperator<BlockPos> point, boolean copy) {
        MapTransform.move(labels, box, point, copy);
        m_77762_();
    }

    VentNetwork(CompoundTag tag) {
        // The old layout stored custom solid blocks rather than labels on Changed hatches.
        if (!tag.m_128471_("NativeDucts")) return;
        installed = tag.m_128471_("Installed");
        trainingExpansion = tag.m_128471_("TrainingExpansion");
        var list = tag.m_128437_("Hatches", 10);
        for (int i = 0; i < Math.min(LIMIT, list.size()); i++) {
            var entry = list.m_128728_(i);
            String zone = entry.m_128461_("Zone");
            String name = entry.m_128461_("Name");
            if (!zone.isBlank() && zone.length() <= 64 && !name.isBlank() && name.length() <= NAME_LENGTH) {
                labels.put(BlockPos.m_122022_(entry.m_128454_("Position")), new Hatch(zone, name));
            }
        }
    }

    @Override public CompoundTag m_7176_(CompoundTag tag) {
        tag.m_128379_("NativeDucts", true);
        tag.m_128379_("Installed", installed);
        tag.m_128379_("TrainingExpansion", trainingExpansion);
        var list = new ListTag();
        labels.forEach((pos, hatch) -> {
            var entry = new CompoundTag();
            entry.m_128356_("Position", pos.m_121878_());
            entry.m_128359_("Zone", hatch.zone);
            entry.m_128359_("Name", hatch.name);
            list.add(entry);
        });
        tag.m_128365_("Hatches", list);
        return tag;
    }

    static void removeLegacyBlock(MissingMappingsEvent event) {
        for (var mapping : event.getMappings(Registries.f_256747_, "lockdown")) {
            if (mapping.getKey().m_135815_().equals("vent_hatch")) mapping.ignore();
        }
    }

    Set<BlockPos> positions() { return labels.keySet(); }

    Map<BlockPos, Entrance> entrances(ServerLevel level, ArenaInstance arena) {
        var result = new LinkedHashMap<BlockPos, Entrance>();
        var bounds = ArenaSetup.get(level.m_7654_()).bounds(level);
        var min = bounds[0];
        var max = bounds[1];
        int x0 = min.m_123341_() >> 4, z0 = min.m_123343_() >> 4;
        int x1 = max.m_123341_() >> 4, z1 = max.m_123343_() >> 4;
        if ((long) (x1 - x0 + 1) * (z1 - z0 + 1) > 1024) return result;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                level.m_6325_(x, z).m_284478_(state -> state.m_204336_(ChangedTags.Blocks.DUCT_EXIT), (pos, state) -> {
                    if (result.size() >= LIMIT || pos.m_123341_() < min.m_123341_() || pos.m_123341_() > max.m_123341_()
                            || pos.m_123342_() < min.m_123342_() || pos.m_123342_() > max.m_123342_()
                            || pos.m_123343_() < min.m_123343_() || pos.m_123343_() > max.m_123343_()) return;
                    var hatch = arena.at(pos);
                    var duct = connectedDuct(level, hatch);
                    if (duct == null) return;
                    var label = labels.getOrDefault(pos, new Hatch("Этаж · Y " + pos.m_123342_(),
                            "Люк " + pos.m_123341_() + " / " + pos.m_123343_()));
                    result.put(hatch, new Entrance(hatch, duct, label));
                });
            }
        }
        return result;
    }

    static Map<BlockPos, Integer> nearbyDucts(ServerLevel level, BlockPos start, int range) {
        var distances = new java.util.HashMap<BlockPos, Integer>();
        var pending = new java.util.ArrayDeque<BlockPos>();
        distances.put(start, 0);
        pending.add(start);
        while (!pending.isEmpty()) {
            var pos = pending.remove();
            int distance = distances.get(pos);
            if (distance == range) continue;
            var state = level.m_8055_(pos);
            for (var direction : Direction.values()) {
                if (!state.m_61143_(DuctBlock.BY_DIRECTION.get(direction))) continue;
                var next = pos.m_121945_(direction);
                if (distances.containsKey(next) || !level.m_46805_(next)) continue;
                var neighbor = level.m_8055_(next);
                if (!neighbor.m_60713_(ChangedBlocks.DUCT.get())
                        || !neighbor.m_61143_(DuctBlock.BY_DIRECTION.get(direction.m_122424_()))) continue;
                distances.put(next, distance + 1);
                pending.add(next);
            }
        }
        return distances;
    }

    public static BlockPos connectedDuct(net.minecraft.world.level.BlockGetter level, BlockPos hatch) {
        if (!level.m_8055_(hatch).m_204336_(ChangedTags.Blocks.DUCT_EXIT)) return null;
        for (var direction : Direction.values()) {
            var duct = hatch.m_121945_(direction);
            var state = level.m_8055_(duct);
            if (state.m_60713_(ChangedBlocks.DUCT.get())
                    && state.m_61143_(DuctBlock.BY_DIRECTION.get(direction.m_122424_()))) return duct;
        }
        return null;
    }

    Hatch configured(BlockPos pos) { return labels.get(pos); }

    String label(ServerLevel level, BlockPos pos, AccessZone zone, String name) {
        if (!level.m_8055_(pos).m_204336_(ChangedTags.Blocks.DUCT_EXIT)) return "Здесь нет вентиляционного люка.";
        if (zone == null) {
            labels.remove(pos);
            m_77762_();
            return "Восстановлено автоматическое название.";
        }
        name = name.strip();
        if (name.isBlank() || name.length() > NAME_LENGTH || name.chars().anyMatch(Character::isISOControl))
            return "Укажите название люка.";
        if (!labels.containsKey(pos) && labels.size() >= LIMIT) return "Достигнут лимит названий.";
        labels.put(pos, new Hatch(zone.label, name));
        m_77762_();
        return zone.label + " · " + name;
    }

    String edit(ServerPlayer player, ServerLevel level, BlockPos clicked) {
        if (player.m_20161_()) {
            if (labels.remove(clicked) == null) return "У этого люка автоматическое название.";
            m_77762_();
            return "Название снято · люк снова определяется автоматически.";
        }
        if (connectedDuct(level, clicked) == null) return "Нажмите ПКМ по люку Changed, соединённому с воздуховодом.";
        if (!labels.containsKey(clicked) && labels.size() >= LIMIT) return "Достигнут лимит названий.";
        var tag = player.m_21205_().m_41784_();
        var zone = AccessZone.byId(tag.m_128461_("VentZone"));
        String name = tag.m_128461_("VentName");
        if (zone == null || name.isBlank()) return "Выберите локацию и название в инструменте строителя.";
        labels.put(clicked, new Hatch(zone.label, name));
        m_77762_();
        return zone.label + " · " + name;
    }

    static void install(ServerLevel level) {
        var network = get(level);
        if (!network.trainingExpansion && ArenaSetup.get(level.m_7654_()).newTrainingLayout()) {
            network.addEntrance(level, new BlockPos(12, 65, 6), AccessZone.WAREHOUSE, "Склад");
            network.addEntrance(level, new BlockPos(66, 65, 10), AccessZone.SAMPLES, "Газовый сектор");
            network.addEntrance(level, new BlockPos(12, 65, 44), AccessZone.FLOODED, "Насосная");
            network.addEntrance(level, new BlockPos(8, 65, 24), AccessZone.HOUSING, "Жилой блок");
            network.addEntrance(level, new BlockPos(63, 65, 26), AccessZone.DEEP, "Сектор образцов");
            network.addEntrance(level, new BlockPos(42, 65, 44), AccessZone.SERVICE, "Служебное крыло");
            network.trainingExpansion = true;
            network.m_77762_();
        }
        if (network.installed) return;
        if (AccessControl.get(level).isB01()) {
            network.addEntrance(level, new BlockPos(50,101,59), AccessZone.WAREHOUSE, "Западный зал");
            network.addEntrance(level, new BlockPos(137,101,51), AccessZone.LABORATORY, "Белый корпус");
            network.addEntrance(level, new BlockPos(147,92,54), AccessZone.SAMPLES, "Газовый сектор");
            network.addEntrance(level, new BlockPos(52,83,100), AccessZone.HOUSING, "Жилой блок");
            network.addEntrance(level, new BlockPos(126,74,40), AccessZone.FLOODED, "Насосная");
            network.addEntrance(level, new BlockPos(163,65,72), AccessZone.DEEP, "Нижний корпус");
            network.addEntrance(level, new BlockPos(89,65,58), AccessZone.DARK, "Тёмный зал");
            network.addEntrance(level, new BlockPos(113,83,79), AccessZone.SERVICE, "Транспортный узел");
        } else if (ArenaSetup.get(level.m_7654_()).newTrainingLayout()) {
            var first = new BlockPos(31,65,24);
            if (connectedDuct(level, first) == null) network.addEntrance(level, first, AccessZone.LABORATORY, "Центр");
            else network.labels.put(first, new Hatch(AccessZone.LABORATORY.label, "Центр"));
            network.addEntrance(level, new BlockPos(61,65,41), AccessZone.DARK, "Южное крыло");
        }
        network.installed = true;
        network.m_77762_();
    }

    private void addEntrance(ServerLevel level, BlockPos hatch, AccessZone zone, String name) {
        var duct = hatch.m_121945_(Direction.WEST);
        var end = duct.m_121945_(Direction.WEST);
        for (var pos : new BlockPos[]{hatch, duct, end}) {
            if (!FloorLootSpawns.hasSpace(level, pos) || !level.m_8055_(pos.m_7494_()).m_60795_()
                    || FloorLootSpawns.get(level).contains(pos)) return;
        }
        var state = ChangedBlocks.VENT_HATCH.get().m_49966_()
                .m_61124_(TrapDoorBlock.f_57514_, false).m_61124_(TrapDoorBlock.f_57515_, Half.TOP)
                .m_61124_(TrapDoorBlock.f_54117_, Direction.EAST);
        var pipe = ChangedBlocks.DUCT.get().m_49966_();
        level.m_7731_(end, pipe.m_61124_(DuctBlock.EAST, true), 3);
        level.m_7731_(duct, pipe.m_61124_(DuctBlock.EAST, true).m_61124_(DuctBlock.WEST, true), 3);
        level.m_7731_(hatch, state, 3);
        labels.put(hatch, new Hatch(zone.label, name));
    }
}
