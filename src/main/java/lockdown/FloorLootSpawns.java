package lockdown;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

final class FloorLootSpawns extends SavedData {
    private final Map<BlockPos, ItemStack> points = new LinkedHashMap<>();
    private final Set<BlockPos> legacyRandomPoints = new LinkedHashSet<>();

    private FloorLootSpawns() {}

    FloorLootSpawns(CompoundTag tag) {
        ListTag list = tag.m_128437_("Points", 10);
        for (long packed : tag.m_128467_("RandomPoints")) legacyRandomPoints.add(BlockPos.m_122022_(packed));
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.m_128728_(i);
            ItemStack stack = ItemStack.m_41712_(entry.m_128469_("Stack"));
            if (!stack.m_41619_()) points.put(BlockPos.m_122022_(entry.m_128454_("Position")), stack);
        }
    }

    static FloorLootSpawns get(ServerLevel level) {
        return level.m_8895_().m_164861_(FloorLootSpawns::new, FloorLootSpawns::new, "lockdown_floor_loot");
    }

    @Override
    public CompoundTag m_7176_(CompoundTag tag) {
        var list = new ListTag();
        points.forEach((position, stack) -> {
            var entry = new CompoundTag();
            entry.m_128356_("Position", position.m_121878_());
            entry.m_128365_("Stack", stack.m_41739_(new CompoundTag()));
            list.add(entry);
        });
        tag.m_128365_("Points", list);
        tag.m_128388_("RandomPoints", legacyRandomPoints.stream().mapToLong(BlockPos::m_121878_).toArray());
        return tag;
    }

    void transform(ServerLevel level, MapLayout.Box box, java.util.function.UnaryOperator<BlockPos> rotate, boolean copy) {
        var old = new java.util.ArrayList<>(points.keySet());
        MapTransform.move(points, box, rotate, copy);
        if (!copy) for (var pos : old) if (box.contains(pos)) refresh(level, pos, ItemStack.f_41583_, false);
        points.forEach((pos, stack) -> refresh(level, pos, stack, true));
        m_77762_();
    }

    boolean add(ServerLevel level, BlockPos position, ItemStack stack) {
        if (stack.m_41619_() || legacyRandomPoints.contains(position) || !hasSpace(level, position)) return false;
        points.put(position.m_7949_(), stack.m_41777_());
        m_77762_();
        return true;
    }

    boolean hasItem(net.minecraft.world.item.Item item) {
        return points.values().stream().anyMatch(stack -> stack.m_41720_() == item);
    }

    ItemStack item(BlockPos position) { return points.getOrDefault(position, ItemStack.f_41583_); }

    boolean contains(BlockPos position) {
        return points.containsKey(position) || legacyRandomPoints.contains(position);
    }

    boolean upgradeCard(ServerLevel level, BlockPos position, AccessZone zone, AccessZone previous) {
        ItemStack existing = points.get(position);
        if (existing != null && (!AccessControl.isCard(existing) || RoundItems.accessZone(existing) != previous)) return false;
        if (existing == null && previous != null) return false;
        return add(level, position, RoundItems.accessCard(zone));
    }

    boolean remove(ServerLevel level, BlockPos position) {
        if (points.remove(position) == null && !legacyRandomPoints.remove(position)) return false;
        refresh(level, position, ItemStack.f_41583_, false);
        m_77762_();
        return true;
    }

    static boolean hasSpace(ServerLevel level, BlockPos position) {
        BlockPos floor = position.m_7495_();
        return level.m_8055_(position).m_60795_() && level.m_6425_(position).m_76178_()
                && level.m_8055_(floor).m_60783_(level, floor, Direction.UP);
    }

    static void reset(MinecraftServer server, boolean restock, ArenaInstance arena) {
        for (ServerLevel level : server.m_129785_()) {
            var spawns = get(level);
            spawns.points.forEach((position, stack) -> refresh(level, arena.at(position), stack, restock));
            if (arena != ArenaInstance.BASE) continue;
            for (BlockPos position : spawns.legacyRandomPoints) {
                refresh(level, position, ItemStack.f_41583_, false);
                if (hasSpace(level, position)) level.m_7731_(position, StandardObjectives.BOX.get().m_49966_(), 3);
            }
            if (!spawns.legacyRandomPoints.isEmpty()) {
                spawns.legacyRandomPoints.clear();
                spawns.m_77762_();
            }
        }
    }

    static void refresh(ServerLevel level, BlockPos position, ItemStack stack, boolean restock) {
        level.m_46745_(position);
        boolean place = restock && hasSpace(level, position);
        for (FloorLoot existing : level.m_6443_(FloorLoot.class, new AABB(position), loot -> true)) {
            if (place) {
                existing.m_32045_(stack.m_41777_());
                place = false;
            } else existing.m_146870_();
        }
        if (place) FloorLoot.spawn(level, position, stack);
    }
}
