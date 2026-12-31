package lockdown;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.lighting.LevelLightEngine;

public final class ArenaLights {
    // Each world has its own light engine, including both sides of an integrated server.
    private static final Map<LevelLightEngine, Set<Area>> DARK = new WeakHashMap<>();
    private static volatile boolean active;

    record Area(BlockPos min, BlockPos max, boolean facility) {
        Area(BlockPos min, BlockPos max) { this(min, max, false); }
        boolean contains(BlockPos pos) {
            return pos.m_123341_() >= min.m_123341_() && pos.m_123341_() <= max.m_123341_()
                    && pos.m_123342_() >= min.m_123342_() && pos.m_123342_() <= max.m_123342_()
                    && pos.m_123343_() >= min.m_123343_() && pos.m_123343_() <= max.m_123343_();
        }
    }

    record Change(Area area, boolean off) {
        void write(FriendlyByteBuf buffer) {
            buffer.m_130064_(area.min);
            buffer.m_130064_(area.max);
            buffer.writeBoolean(area.facility);
            buffer.writeBoolean(off);
        }

        static Change read(FriendlyByteBuf buffer) {
            return new Change(new Area(buffer.m_130135_(), buffer.m_130135_(), buffer.readBoolean()), buffer.readBoolean());
        }
    }

    public static boolean dark(LevelLightEngine engine, BlockPos pos) {
        if (!active) return false;
        Set<Area> areas;
        synchronized (DARK) {
            areas = DARK.get(engine);
        }
        if (areas == null) return false;
        for (Area area : areas) if (area.contains(pos)) return true;
        return false;
    }

    static void apply(Level level, Change change) {
        var engine = level.m_5518_();
        Area area = change.area;
        synchronized (DARK) {
            if (change.off) DARK.computeIfAbsent(engine, key -> ConcurrentHashMap.newKeySet()).add(area);
            else {
                var areas = DARK.get(engine);
                if (areas == null || !areas.remove(area)) return;
                if (areas.isEmpty()) DARK.remove(engine);
            }
            active = !DARK.isEmpty();
        }
        // Only visit loaded chunks. The chunk's light-source iterator skips non-emissive sections.
        for (int x = area.min.m_123341_() >> 4; x <= area.max.m_123341_() >> 4; x++) {
            for (int z = area.min.m_123343_() >> 4; z <= area.max.m_123343_() >> 4; z++) {
                if (!level.m_7232_(x, z)) continue;
                level.m_6325_(x, z).m_284254_((pos, state) -> {
                    if (area.contains(pos)) engine.m_7174_(pos.m_7949_());
                });
            }
        }
    }

    static void sync(ServerPlayer player) {
        var level = player.m_20194_().m_129783_();
        synchronized (DARK) {
            for (Area area : DARK.getOrDefault(level.m_5518_(), Set.of()))
                HealthSync.lighting(player, new Change(area, true));
        }
    }

    private static final int FLICKER_TICKS = 5;
    private static final int WARNING_TICKS = 12;
    private static final int BLACKOUT_TICKS = 200;

    private Area area;
    private int pace;
    private long started, blackoutAt, until;
    private boolean off;

    void start(ServerLevel level, ArenaInstance arena, long now, int pace) {
        this.pace = pace;
        if (area == null) {
            var bounds = ArenaSetup.get(level.m_7654_()).bounds(level);
            area = new Area(arena.at(bounds[0]), arena.at(bounds[1]));
            started = now;
            blackoutAt = now + WARNING_TICKS * pace;
            change(level, true);
            until = blackoutAt + BLACKOUT_TICKS * pace;
        } else {
            until = Math.max(until, now + BLACKOUT_TICKS * pace);
        }
    }

    boolean blackedOut(long now) { return area != null && now >= blackoutAt && now < until; }

    void tick(ServerLevel level, long now) {
        if (area == null) return;
        if (now >= until) {
            stop(level);
        } else {
            change(level, now < started + FLICKER_TICKS * pace || now >= blackoutAt);
        }
    }

    void stop(ServerLevel level) {
        if (area == null) return;
        change(level, false);
        area = null;
    }

    private void change(ServerLevel level, boolean off) {
        if (this.off == off) return;
        this.off = off;
        var change = new Change(area, off);
        apply(level, change);
        for (ServerPlayer viewer : Lockdown.online(level.m_7654_())) HealthSync.lighting(viewer, change);
    }
}
