package lockdown;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

final class FacilityWiring extends SavedData {
    record Circuit(BlockPos panel, BlockPos generator, BlockPos first, BlockPos second) {}
    private final Map<BlockPos, BlockState> temporary = new LinkedHashMap<>();
    private final Map<BlockPos, Circuit> circuits = new LinkedHashMap<>();
    private final Map<UUID, List<BlockPos>> edits = new HashMap<>();

    private FacilityWiring() {}

    FacilityWiring(CompoundTag tag) {
        ListTag previous = tag.m_128437_("Temporary", 10);
        for (int i = 0; i < previous.size(); i++) {
            var entry = previous.m_128728_(i);
            temporary.put(read(entry, "Pos"), NbtUtils.m_247651_(BuiltInRegistries.f_256975_.m_255303_(), entry.m_128469_("State")));
        }
        ListTag list = tag.m_128437_("Circuits", 10);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.m_128728_(i);
            var circuit = new Circuit(read(entry, "Panel"), read(entry, "Generator"), read(entry, "First"), read(entry, "Second"));
            circuits.put(circuit.panel(), circuit);
        }
    }

    private static BlockPos read(CompoundTag tag, String key) {
        int[] point = tag.m_128465_(key);
        return point.length == 3 ? new BlockPos(point[0], point[1], point[2]) : BlockPos.f_121853_;
    }

    static FacilityWiring get(ServerLevel level) {
        return level.m_8895_().m_164861_(FacilityWiring::new, FacilityWiring::new, "lockdown_facility_wiring");
    }

    List<Circuit> circuits() { return List.copyOf(circuits.values()); }

    Circuit circuit(BlockPos panel) { return circuits.get(panel); }

    void unlink(BlockPos panel) {
        if (circuits.remove(panel) != null) m_77762_();
    }

    void transform(MapLayout.Box box, java.util.function.UnaryOperator<BlockPos> point, boolean copy, boolean copyLinks) {
        if (copy && !copyLinks) return;
        var moved = new LinkedHashMap<BlockPos, Circuit>();
        circuits.forEach((pos, circuit) -> {
            boolean inside = box.contains(pos);
            if (copy && !inside) return;
            var panel = inside ? point.apply(pos) : pos;
            var generator = box.contains(circuit.generator()) ? point.apply(circuit.generator()) : circuit.generator();
            var first = box.contains(circuit.first()) ? point.apply(circuit.first()) : circuit.first();
            var second = box.contains(circuit.second()) ? point.apply(circuit.second()) : circuit.second();
            moved.put(panel, new Circuit(panel, generator, first, second));
        });
        if (!copy) circuits.clear();
        circuits.putAll(moved);
        m_77762_();
    }
    Map<BlockPos, BlockState> arenaSnapshot() { return Map.copyOf(temporary); }

    void remember(ServerLevel level, Map<BlockPos, BlockState> states) {
        if (states.isEmpty()) return;
        temporary.putAll(states);
        m_77762_();
        level.m_8895_().m_78151_();
    }

    void recover(ServerLevel level) {
        if (temporary.isEmpty()) return;
        temporary.forEach((pos, state) -> level.m_7731_(pos, state, 3));
        clearTemporary();
    }

    void clearTemporary() {
        if (temporary.isEmpty()) return;
        temporary.clear();
        m_77762_();
    }

    @Override public CompoundTag m_7176_(CompoundTag tag) {
        var previous = new ListTag();
        temporary.forEach((pos, state) -> {
            var entry = new CompoundTag();
            write(entry, "Pos", pos);
            entry.m_128365_("State", NbtUtils.m_129202_(state));
            previous.add(entry);
        });
        tag.m_128365_("Temporary", previous);
        var list = new ListTag();
        for (var circuit : circuits.values()) {
            var entry = new CompoundTag();
            write(entry, "Panel", circuit.panel());
            write(entry, "Generator", circuit.generator());
            write(entry, "First", circuit.first());
            write(entry, "Second", circuit.second());
            list.add(entry);
        }
        tag.m_128365_("Circuits", list);
        return tag;
    }

    private static void write(CompoundTag tag, String key, BlockPos pos) {
        tag.m_128385_(key, new int[]{pos.m_123341_(), pos.m_123342_(), pos.m_123343_()});
    }

    String edit(ServerPlayer player, ServerLevel level, BlockPos pos) {
        UUID id = player.m_20148_();
        if (player.m_20161_()) {
            edits.remove(id);
            if (circuits.remove(pos) != null) {
                m_77762_();
                return "Цепь щитка удалена.";
            }
            return "Настройка цепи сброшена.";
        }
        var steps = edits.computeIfAbsent(id, ignored -> new ArrayList<>());
        if (steps.isEmpty()) {
            if (circuits.size() >= 32 && !circuits.containsKey(pos)) return "На карте уже 32 щитка.";
            if (GeneratorObjective.center(level, pos) != null || FacilitySystems.consumer(level, pos) != null) {
                return "Сначала укажите отдельный блок щитка.";
            }
            steps.add(pos);
            return "Щиток выбран · ПКМ по генератору.";
        }
        if (steps.size() == 1) {
            BlockPos generator = GeneratorObjective.center(level, pos);
            if (generator == null) return "Нужен генератор Changed.";
            if (circuits.values().stream().anyMatch(circuit -> circuit.generator().equals(generator)
                    && !circuit.panel().equals(steps.get(0))) || FacilitySystems.reservedGenerator(level, generator, steps.get(0))) {
                return "У генератора уже есть щиток.";
            }
            steps.add(generator);
            return "Генератор выбран · ПКМ по двери или полу лифта.";
        }
        BlockPos target = FacilitySystems.consumer(level, pos);
        if (target == null) return "Нужна дверь Changed или пол в центре лифта.";
        if (steps.contains(target) || circuits.values().stream().anyMatch(circuit -> !circuit.panel().equals(steps.get(0))
                && (target.equals(circuit.first()) || target.equals(circuit.second())))) {
            return "Выберите свободного потребителя.";
        }
        steps.add(target);
        if (steps.size() == 3) return "Первый потребитель выбран · укажите второй.";
        circuits.put(steps.get(0), new Circuit(steps.get(0), steps.get(1), steps.get(2), steps.get(3)));
        edits.remove(id);
        m_77762_();
        return "Цепь настроена. После запуска генератора питание поступит первому потребителю.";
    }
}
