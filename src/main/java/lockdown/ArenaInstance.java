package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.ltxprogrammer.changed.block.Generator;
import net.ltxprogrammer.changed.init.ChangedBlocks;

/** The first game uses the original arena. Additional games occupy disjoint, temporary regions. */
final class ArenaInstance {
    static final ArenaInstance BASE = new ArenaInstance(0, List.of());
    private static final int SPACING = 2048;
    private record Part(BlockPos pos, BlockState state, net.minecraft.nbt.CompoundTag entity) {}
    private final int offset;
    private final List<Part> parts;
    private MapLayout.Box selection;

    private ArenaInstance(int offset, List<Part> parts) {
        this.offset = offset;
        this.parts = parts;
    }

    static ArenaInstance copy(ServerLevel level, int slot) {
        var setup = ArenaSetup.get(level.m_7654_());
        return copy(level, slot, setup.bounds(level));
    }

    static ArenaInstance copy(ServerLevel level, int slot, BlockPos[] bounds) {
        var min = bounds[0];
        var max = bounds[1];
        long width = (long)max.m_123341_() - min.m_123341_() + 1;
        long depth = (long)max.m_123343_() - min.m_123343_() + 1;
        long height = (long)max.m_123342_() - min.m_123342_() + 1;
        if (width > 1024 || depth > 1024 || height > 384 || width * depth * height > 8000000) return null;
        int offset = slot * SPACING;
        var parts = new ArrayList<Part>();
        var snapshot = FacilityWiring.get(level).arenaSnapshot();
        for (BlockPos source : BlockPos.m_121940_(min, max)) {
            var state = snapshot.get(source);
            if (state == null) state = level.m_8055_(source);
            if (state.m_60795_()) continue;
            var target = source.m_7918_(offset, 0, 0);
            if (!level.m_6857_().m_61937_(target) || !level.m_8055_(target).m_60795_()) return null;
            if (state.m_60713_(StandardObjectives.OPEN_BOX.get())) state = StandardObjectives.boxState(state, false);
            if (state.m_60713_(ChangedBlocks.GENERATOR.get())) state = state.m_61124_(Generator.POWERED, false);
            var entity = level.m_7702_(source);
            parts.add(new Part(target, state, entity == null ? null : entity.m_187480_()));
        }
        var instance = new ArenaInstance(offset, parts);
        instance.selection = MapLayout.Box.between(min, max);
        int placed = 0;
        try {
            for (var part : parts) {
                if (!level.m_7731_(part.pos(), part.state(), 18)) return null;
                placed++;
                if (part.entity() != null) {
                    var tag = part.entity();
                    tag.m_128405_("x", part.pos().m_123341_());
                    tag.m_128405_("y", part.pos().m_123342_());
                    tag.m_128405_("z", part.pos().m_123343_());
                    var entity = net.minecraft.world.level.block.entity.BlockEntity.m_155241_(part.pos(), part.state(), tag);
                    if (entity != null) level.m_151523_(entity);
                }
            }
            return instance;
        } finally {
            if (placed < parts.size()) instance.clear(level, placed);
        }
    }

    private void clear(ServerLevel level, int count) {
        for (int i = count - 1; i >= 0; i--) level.m_46961_(parts.get(i).pos(), false);
    }

    void release(ServerLevel level) {
        clear(level, parts.size());
    }

    int slot() { return offset / SPACING; }

    BlockPos at(BlockPos pos) { return pos.m_7918_(offset, 0, 0); }
    BlockPos original(BlockPos pos) { return pos.m_7918_(-offset, 0, 0); }

    ArenaSetup.Point at(ArenaSetup.Point point) {
        return new ArenaSetup.Point(point.dimension(), point.x() + offset, point.y(), point.z(), point.yaw(), point.pitch());
    }

    List<ExitSite> exits(ArenaSetup setup) {
        return setup.exits().stream().filter(site -> selection == null || selection.contains(site.point().block())).map(site -> new ExitSite(at(site.point()), site.radius(), site.kind())).toList();
    }

    boolean contains(BlockPos pos) {
        return offset != 0 && selection != null && selection.contains(original(pos));
    }
}
