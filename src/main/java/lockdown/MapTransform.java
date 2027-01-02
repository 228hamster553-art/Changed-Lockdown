package lockdown;

import java.util.LinkedHashMap;
import net.ltxprogrammer.changed.block.AbstractLabDoor;
import net.ltxprogrammer.changed.block.AbstractLargeLabDoor;
import net.ltxprogrammer.changed.block.AbstractLargePanel;
import net.ltxprogrammer.changed.block.NineSection;
import net.ltxprogrammer.changed.block.QuarterSection;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

final class MapTransform {
    private record Part(BlockState state, CompoundTag entity) {}

    static MapLayout.Box apply(ServerLevel level, MapLayout.Box box, String operation, BlockPos here) {
        boolean copy = operation.startsWith("copy");
        boolean rotate = operation.equals("rotate");
        boolean mirror = operation.equals("mirror");
        if (!copy && !rotate && !mirror && !operation.equals("move")) return null;
        if ((long)box.width() * box.height() * box.depth() > 32768) return null;
        var origin = box.min();
        var target = rotate || mirror ? origin : here;
        var max = target.m_7918_((rotate ? box.depth() : box.width()) - 1, box.height() - 1,
                (rotate ? box.width() : box.depth()) - 1);
        var destination = MapLayout.Box.between(target, max);
        if (copy && box.intersects(destination)) return null;
        UnaryOperator<BlockPos> point = pos -> {
            int dx = pos.m_123341_() - origin.m_123341_();
            int dz = pos.m_123343_() - origin.m_123343_();
            return target.m_7918_(rotate ? box.depth() - 1 - dz : mirror ? box.width() - 1 - dx : dx,
                    pos.m_123342_() - origin.m_123342_(), rotate ? dx : dz);
        };
        var parts = new LinkedHashMap<BlockPos, Part>();
        var movedAnchors = new LinkedHashMap<BlockPos, BlockPos>();
        for (var cursor : BlockPos.m_121940_(origin, box.max())) {
            var pos = cursor.m_7949_();
            var out = point.apply(pos);
            if (!level.m_46805_(pos) || !level.m_46805_(out) || level.m_151570_(out)
                    || !level.m_6857_().m_61937_(out)) return null;
            var state = level.m_8055_(pos);
            if (!box.contains(out) && !level.m_8055_(out).m_60795_()) return null;
            var anchor = AccessControl.anchor(state, pos);
            if (anchor != null && !box.contains(anchor)) return null;
            if (state.m_60734_() instanceof AbstractLargeLabDoor || state.m_60734_() instanceof AbstractLargePanel) {
                var property = state.m_60734_() instanceof AbstractLargeLabDoor ? AbstractLargeLabDoor.SECTION : AbstractLargePanel.SECTION;
                var facing = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
                var center = state.m_61143_(property).getRelative(pos, facing, NineSection.CENTER);
                for (var section : NineSection.values()) {
                    var part = NineSection.CENTER.getRelative(center, facing, section);
                    if (!box.contains(part)) return null;
                    var actual = level.m_8055_(part);
                    if (actual.m_60734_() != state.m_60734_() || actual.m_61143_(property) != section
                            || actual.m_61143_(HorizontalDirectionalBlock.f_54117_) != facing) return null;
                }
            }
            if (state.m_60734_() instanceof AbstractLabDoor) {
                var facing = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
                for (var section : QuarterSection.values()) {
                    var part = QuarterSection.BOTTOM_LEFT.getRelative(anchor, facing, section);
                    if (!box.contains(part)) return null;
                    var actual = level.m_8055_(part);
                    if (actual.m_60734_() != state.m_60734_() || actual.m_61143_(AbstractLabDoor.SECTION) != section
                            || actual.m_61143_(HorizontalDirectionalBlock.f_54117_) != facing) return null;
                }
                if (mirror && anchor.equals(pos)) movedAnchors.put(anchor,
                        point.apply(QuarterSection.BOTTOM_LEFT.getRelative(anchor, facing, QuarterSection.BOTTOM_RIGHT)));
            }
            var entity = level.m_7702_(pos);
            if (StandardObjectives.box(state) && (rotate || mirror)) {
                int angle = state.m_61143_(StandardObjectives.ANGLE);
                state = state.m_61124_(StandardObjectives.ANGLE, Math.floorMod(rotate ? angle + 2 : -angle, 8));
            } else if (rotate) state = state.m_60717_(Rotation.CLOCKWISE_90);
            else if (mirror) state = mirror(state, pos, point);
            parts.put(pos, new Part(state, entity == null ? null : entity.m_187480_()));
        }
        if (!copy) parts.keySet().forEach(pos -> level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 2 | 16 | 32));
        parts.forEach((pos, part) -> {
            var out = point.apply(pos);
            level.m_7731_(out, part.state(), 2 | 16 | 32);
            if (part.entity() != null) {
                var nbt = part.entity().m_6426_();
                nbt.m_128405_("x", out.m_123341_());
                nbt.m_128405_("y", out.m_123342_());
                nbt.m_128405_("z", out.m_123343_());
                var entity = BlockEntity.m_155241_(out, part.state(), nbt);
                if (entity != null) level.m_151523_(entity);
            }
        });
        var map = MapLayout.get(level);
        move(map.boxLoot, box, point, copy);
        move(map.exitRules, box, point, copy);
        MapTransform.move(map.interactions, box, point, copy);
        UnaryOperator<BlockPos> linksPoint = pos -> movedAnchors.getOrDefault(pos, point.apply(pos));
        boolean copyLinks = operation.equals("copy_links");
        MapTransform.links(map.links, box, linksPoint, copy, copyLinks);
        FacilityWiring.get(level).transform(box, linksPoint, copy, copyLinks);
        Intercom.wiring(level).transform(box, point, copy, copyLinks);
        FloorLootSpawns.get(level).transform(level, box, point, copy);
        VentNetwork.get(level).transform(box, point, copy);
        ArenaSetup.get(level.m_7654_()).transform(box, point, copy, rotate, mirror);
        transformPoints(map.infection, box, point, copy, rotate, mirror);
        transformPoints(map.targets, box, point, copy, rotate, mirror);
        transformPoints(map.traps, box, point, copy, rotate, mirror);
        if (!copy) {
            map.dummy = transformPoint(map.dummy, box, point, rotate, mirror);
            map.lobbyEntry = transformPoint(map.lobbyEntry, box, point, rotate, mirror);
            map.trainingEntry = transformPoint(map.trainingEntry, box, point, rotate, mirror);
            map.trainingReturn = transformPoint(map.trainingReturn, box, point, rotate, mirror);
        }
        AccessControl.get(level).transform(box, point, linksPoint, copy, copyLinks);
        map.m_77762_();
        return destination;
    }

    private static BlockState mirror(BlockState state, BlockPos pos, UnaryOperator<BlockPos> point) {
        var block = state.m_60734_();
        if (block instanceof AbstractLabDoor) {
            var facing = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
            return state.m_61124_(HorizontalDirectionalBlock.f_54117_, Mirror.FRONT_BACK.m_54848_(facing))
                    .m_61124_(AbstractLabDoor.SECTION, flip(state.m_61143_(AbstractLabDoor.SECTION)));
        }
        if (block instanceof AbstractLargeLabDoor || block instanceof AbstractLargePanel) {
            var property = block instanceof AbstractLargeLabDoor ? AbstractLargeLabDoor.SECTION : AbstractLargePanel.SECTION;
            var facing = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
            var center = point.apply(state.m_61143_(property).getRelative(pos, facing, NineSection.CENTER));
            var mirrored = Mirror.FRONT_BACK.m_54848_(facing);
            return state.m_61124_(HorizontalDirectionalBlock.f_54117_, mirrored)
                    .m_61124_(property, sectionAt(center, mirrored, point.apply(pos)));
        }
        return state.m_60715_(Mirror.FRONT_BACK);
    }

    static NineSection sectionAt(BlockPos center, net.minecraft.core.Direction facing, BlockPos pos) {
        for (var section : NineSection.values()) {
            if (NineSection.CENTER.getRelative(center, facing, section).equals(pos)) return section;
        }
        throw new IllegalStateException("Invalid mirrored Changed section");
    }

    static QuarterSection flip(QuarterSection section) {
        return switch (section) {
            case BOTTOM_LEFT -> QuarterSection.BOTTOM_RIGHT;
            case BOTTOM_RIGHT -> QuarterSection.BOTTOM_LEFT;
            case TOP_LEFT -> QuarterSection.TOP_RIGHT;
            case TOP_RIGHT -> QuarterSection.TOP_LEFT;
        };
    }

    static <T> void move(Map<BlockPos, T> positions, MapLayout.Box box, UnaryOperator<BlockPos> point, boolean copy) {
        var changed = new LinkedHashMap<BlockPos, T>();
        positions.forEach((pos, value) -> { if (box.contains(pos)) changed.put(point.apply(pos), value); });
        if (!copy) positions.keySet().removeIf(box::contains);
        positions.putAll(changed);
    }

    private static void links(Map<BlockPos, java.util.List<MapLayout.Link>> data, MapLayout.Box box,
                              UnaryOperator<BlockPos> point, boolean copy, boolean copyLinks) {
        var changed = new LinkedHashMap<BlockPos, java.util.List<MapLayout.Link>>();
        data.forEach((source, links) -> {
            boolean moved = box.contains(source);
            var from = moved ? point.apply(source) : source;
            for (var link : links) {
                boolean movedTarget = box.contains(link.target());
                if (copy && (!copyLinks || !moved && !movedTarget)) continue;
                var target = movedTarget ? point.apply(link.target()) : link.target();
                changed.computeIfAbsent(from, id -> new java.util.ArrayList<>()).add(new MapLayout.Link(link.kind(), target));
            }
        });
        if (!copy) data.clear();
        changed.forEach((source, links) -> data.computeIfAbsent(source, id -> new java.util.ArrayList<>()).addAll(links));
    }

    static ArenaSetup.Point transformPoint(ArenaSetup.Point old, MapLayout.Box box, UnaryOperator<BlockPos> point,
                                          boolean rotate, boolean mirror) {
        if (old == null || !box.contains(old.block())) return old;
        var block = old.block();
        var out = point.apply(block);
        double x = old.x() - block.m_123341_() - .5;
        double z = old.z() - block.m_123343_() - .5;
        return new ArenaSetup.Point(old.dimension(), out.m_123341_() + .5 + (rotate ? -z : mirror ? -x : x),
                out.m_123342_() + old.y() - block.m_123342_(),
                out.m_123343_() + .5 + (rotate ? x : z), rotate ? old.yaw() + 90 : mirror ? -old.yaw() : old.yaw(), old.pitch());
    }

    static void transformPoints(java.util.List<ArenaSetup.Point> list, MapLayout.Box box, UnaryOperator<BlockPos> point,
                                boolean copy, boolean rotate, boolean mirror) {
        int count = list.size();
        for (int i = 0; i < count; i++) {
            var old = list.get(i);
            var next = transformPoint(old, box, point, rotate, mirror);
            if (!next.equals(old)) { if (copy) list.add(next); else list.set(i, next); }
        }
    }

    private MapTransform() {}
}
