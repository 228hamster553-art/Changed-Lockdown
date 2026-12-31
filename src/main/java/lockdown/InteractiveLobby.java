package lockdown;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;

final class InteractiveLobby {
    static final List<String> ACTIONS = List.of("CLASS", "READY", "SHOP", "TRAINING", "MENU", "RESET", "RETURN");
    private static final Map<ServerPlayer, Lockdown.Round> VIEWERS = new WeakHashMap<>();

    private InteractiveLobby() {}

    static boolean inside(ServerPlayer player) {
        var round = Lockdown.round(player);
        return VIEWERS.get(player) == round && round.phase == Lockdown.Phase.LOBBY
                && round.room.contains(player.m_20148_());
    }

    static void enter(ServerPlayer player) {
        var round = Lockdown.round(player);
        if (!round.room.contains(player.m_20148_()) || round.phase != Lockdown.Phase.LOBBY || Lockdown.editing(player)) return;
        var level = player.m_20194_().m_129783_();
        var map = MapLayout.get(level);
        var point = map.lobbyEntry;
        if (point == null || map.lobby == null) {
            Lockdown.sendLobby(player, false, "Физическое лобби ещё не настроено.");
            return;
        }
        var safe = point.safeFor(player, candidate -> map.lobby.contains(candidate.block()));
        if (safe == null) {
            Lockdown.sendLobby(player, false, "Точка входа лобби занята.");
            return;
        }
        VIEWERS.put(player, round);
        safe.teleport(player);
        refresh(level, map.interactions.keySet());
        restoreNpcs(level, map);
        Lockdown.sendLobby(player, false, "");
        HealthSync.mapPanel(player, "CLOSE", -1);
    }

    static void keepInside(ServerPlayer player) {
        var level = player.m_20194_().m_129783_();
        if (!player.m_6084_() || player.m_9236_() != level || Lockdown.editing(player)) return;
        var round = Lockdown.round(player);
        var map = MapLayout.get(level);
        if (inside(player) && map.lobby != null && map.lobbyEntry != null && !map.lobby.contains(player.m_20183_())) {
            var safe = map.lobbyEntry.safeFor(player, at -> map.lobby.contains(at.block()));
            if (safe != null) safe.teleport(player);
        } else if (round.practice && round.practiceBounds != null && round.phase == Lockdown.Phase.RUNNING
                && !round.practiceBounds.contains(round.arena.original(player.m_20183_()))) {
            var entry = round.spawnPoints.get(player.m_20148_());
            if (entry != null) entry.teleport(player);
        }
    }

    static void leave(ServerPlayer player) { VIEWERS.remove(player); }

    static boolean block(ServerPlayer player, BlockPos pos) {
        var level = player.m_20194_().m_129783_();
        var round = Lockdown.round(player);
        if (player.m_9236_() != level || Lockdown.editing(player)) return false;
        var map = MapLayout.get(level);
        var object = map.interactions.get(round.arena.original(pos));
        return object != null && use(player, object);
    }

    static boolean entity(ServerPlayer player, Entity entity) {
        if (!inside(player) || player.m_9236_() != player.m_20194_().m_129783_()) return false;
        var object = MapLayout.get(player.m_20194_().m_129783_()).npcs.get(entity.m_20148_());
        return object != null && use(player, object);
    }

    private static boolean use(ServerPlayer player, MapLayout.Interactive object) {
        var round = Lockdown.round(player);
        if (round.practice) {
            if (object.action().equals("RESET")) Lockdown.practice(player, -2);
            else if (object.action().equals("RETURN") || object.action().equals("MENU")) Lockdown.practice(player, -1);
            else return false;
            return true;
        }
        if (!inside(player)) return false;
        switch (object.action()) {
            case "CLASS" -> HealthSync.mapPanel(player, "CLASS", object.role());
            case "SHOP" -> HealthSync.mapPanel(player, "SHOP", -1);
            case "MENU", "RETURN" -> menu(player);
            case "READY" -> round.room.toggleReady(player);
            case "TRAINING" -> Lockdown.practice(player, round.room.trainingRole(player).ordinal());
            default -> { return false; }
        }
        return true;
    }

    static void menu(ServerPlayer player) {
        leave(player);
        Lockdown.sendLobby(player, true, "");
    }

    static void name(Entity entity, String label) {
        if (entity == null) return;
        entity.m_6593_(label.isEmpty() ? null : Component.m_237113_(label));
        entity.m_20340_(!label.isEmpty());
    }

    static void captureNpcs(ServerLevel level, MapLayout layout) {
        layout.npcs.replaceAll((id, configured) -> {
            var entity = level.m_8791_(id);
            if (entity == null) return configured;
            var data = new CompoundTag();
            if (!entity.m_20086_(data)) return configured;
            data.m_128473_("Passengers");
            data.m_128473_("Leash");
            // Keep the original label when action metadata is removed later.
            if (configured.npc().m_128441_("CustomName")) data.m_128365_("CustomName", configured.npc().m_128423_("CustomName"));
            else data.m_128473_("CustomName");
            data.m_128379_("CustomNameVisible", configured.npc().m_128471_("CustomNameVisible"));
            return new MapLayout.Interactive(configured.action(), configured.role(), configured.label(), data);
        });
    }

    static void restoreNpcs(ServerLevel level, MapLayout layout) {
        layout.npcs.forEach((id, object) -> {
            var pos = object.npc().m_128437_("Pos", 6);
            if (pos.size() != 3 || layout.lobby == null) return;
            var block = BlockPos.m_274561_(pos.m_128772_(0), pos.m_128772_(1), pos.m_128772_(2));
            if (!layout.lobby.contains(block)) return;
            level.m_46745_(block);
            var current = level.m_8791_(id);
            if (current == null) {
                EntityType.m_20642_(object.npc(), level).ifPresent(npc -> {
                    npc.m_6842_(true);
                    if (npc instanceof net.minecraft.world.entity.Mob mob) mob.m_21557_(true);
                    name(npc, object.label());
                    level.m_7967_(npc);
                });
            } else name(current, object.label());
        });
    }

    static void restoreNpcLabels(ServerLevel level, Map<UUID, MapLayout.Interactive> previous) {
        var map = MapLayout.get(level);
        previous.forEach((id, old) -> {
            if (!map.npcs.containsKey(id)) restoreNpcLabel(level, id, old);
        });
        map.npcs.forEach((id, object) -> name(level.m_8791_(id), object.label()));
    }

    static void restoreNpcLabel(ServerLevel level, UUID id, MapLayout.Interactive old) {
        var entity = level.m_8791_(id);
        if (entity == null) return;
        var data = old.npc();
        entity.m_6593_(data.m_128441_("CustomName") ? Component.Serializer.m_130701_(data.m_128461_("CustomName")) : null);
        entity.m_20340_(data.m_128471_("CustomNameVisible"));
    }

    static void refresh(ServerLevel level, Collection<BlockPos> positions) {
        var layout = MapLayout.get(level);
        Set<BlockPos> all = new java.util.LinkedHashSet<>(positions);
        all.addAll(layout.interactions.keySet());
        for (var pos : all) {
            if (layout.lobby == null || !layout.lobby.contains(pos)) continue;
            level.m_46745_(pos);
            UUID id = UUID.nameUUIDFromBytes(("lockdown:map-label:" + pos.m_121878_()).getBytes(StandardCharsets.UTF_8));
            var existing = level.m_8791_(id);
            var object = layout.interactions.get(pos);
            if (object == null || object.label().isEmpty()) {
                if (existing != null) existing.m_146870_();
            } else if (existing != null) {
                name(existing, object.label());
            } else {
                var stand = new ArmorStand(level, pos.m_123341_() + .5, pos.m_123342_() + 1.2, pos.m_123343_() + .5);
                stand.m_20084_(id);
                var tag = stand.m_20240_(new CompoundTag());
                tag.m_128379_("Marker", true);
                tag.m_128379_("Invisible", true);
                tag.m_128379_("NoGravity", true);
                tag.m_128379_("Invulnerable", true);
                stand.m_20258_(tag);
                name(stand, object.label());
                level.m_7967_(stand);
            }
        }
    }
}
