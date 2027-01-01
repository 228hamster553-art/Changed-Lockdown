package lockdown;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

final class RoundExtras {
    static int supported(MinecraftServer server, LobbyProtocol.Stats stats) {
        var setup = ArenaSetup.get(server);
        var exits = setup.exits();
        boolean training = setup.training();
        int flags = (1 << 1) | (1 << 2) | (1 << 16) | (1 << 17) | (1 << 18);
        if (AccessControl.get(server.m_129783_()).isB01()) flags |= 1 << 3;
        if (training || setup.complete(server)) flags |= (1 << 4) | (1 << 5) | (1 << 19);
        if (training || AccessControl.get(server.m_129783_()).isB01()) flags |= (1 << 6) | (1 << 7) | (1 << 11);
        if (exits.stream().anyMatch(exit -> exit.kind() == ExitSite.Kind.CARGO || exit.kind() == ExitSite.Kind.EMERGENCY))
            flags |= (1 << 8) | (1 << 9) | (1 << 14);
        if (exits.size() >= 2) flags |= 1 << 10;
        if (stats.unlocked(Lockdown.Role.MEDIC)) flags |= 1 << 12;
        if (stats.unlocked(Lockdown.Role.TRAPPER)) flags |= 1 << 13;
        if (!VentNetwork.get(server.m_129783_()).entrances(server.m_129783_(), ArenaInstance.BASE).isEmpty()) flags |= 1 << 15;
        return flags;
    }

    static void event(ServerPlayer player, String event) {
        event(player.m_20194_(), Lockdown.round(player), player.m_20148_(), event, "");
    }

    static void event(MinecraftServer server, Lockdown.Round round, UUID id, String event, String detail) {
        var result = round.report.player(id);
        if (round.practice || !round.rules.standard() || result == null) return;
        if (round.onlineHost != null && result.shopEvents.size() < 36) {
            String key = switch (event) {
                case "exit" -> "doors:" + Integer.toUnsignedString(detail.hashCode(), 36);
                case "hunter_win" -> "hunter_wins:" + detail;
                default -> event;
            };
            if (key.matches("[a-z0-9_:.-]{1,70}")) result.shopEvents.add(key);
        }
        var store = WorldStats.get(server);
        store.operations(id);
        int points = store.event(id, round.rules.pace(), event, detail);
        if (points > 0) {
            round.report.award(id, points);
            var player = Lockdown.find(server, id);
            if (player != null) HealthSync.points(player, points, "Операция недели");
        }
    }

    static void task(MinecraftServer server, Lockdown.Round round, UUID id, RoundPoints.Task task) {
        var result = round.report.player(id);
        if (result == null || round.practice) return;
        String key = task.name().toLowerCase(Locale.ROOT);
        result.activity.add("task_" + key);
        event(server, round, id, "task_" + key, "");
        if (!result.role.hunter) event(server, round, id, "task_types", key);
    }

    static String site(ServerPlayer player, ExitSite exit) {
        var point = exit.point();
        var original = Lockdown.arena(player).original(net.minecraft.core.BlockPos.m_274561_(point.x(), point.y(), point.z()));
        return exit.kind().name().toLowerCase(Locale.ROOT) + ":" + point.dimension() + ":" + original.m_121878_();
    }

    static void escaped(ServerPlayer player, ExitSite.Kind exit, String key) {
        var round = Lockdown.round(player);
        var id = player.m_20148_();
        var server = player.m_20194_();
        var vitals = round.vitals.get(id);
        var stats = round.report.player(id);
        if (vitals == null || stats == null) return;
        event(server, round, id, "exit", key);
        String kind = exit == ExitSite.Kind.PLAIN ? "gate" : exit.name().toLowerCase(Locale.ROOT);
        event(server, round, id, "exit_" + kind, key);
        if (exit == ExitSite.Kind.CARGO || exit == ExitSite.Kind.EMERGENCY) {
            event(player, "service");
            if (stats.activity.contains("lift:" + key)) event(player, "lift_escape");
        }
        if (vitals.current == 1 && vitals.combat.shield == 0 && !vitals.combat.temporaryHealth(player.m_9236_().m_46467_())) event(player, "thin");
        if (round.ticks <= 200) event(player, "last_second");
        if (round.roles.entrySet().stream().noneMatch(entry -> !entry.getKey().equals(id)
                && !entry.getValue().hunter && Lockdown.active(round, entry.getKey()))) event(player, "last_survivor");
        if (stats.role == Lockdown.Role.CURSED && vitals.hunt.usedChance) event(player, "chance_escape");
        if (stats.activity.contains("task_generator") && stats.activity.stream().filter(s -> s.startsWith("task_")).count() >= 2)
            event(player, "emergency_duty");
    }

    static void finish(MinecraftServer server, Lockdown.Round round, UUID id, Lockdown.Role role, boolean won) {
        if (round.abandoned.contains(id)) return;
        event(server, round, id, "match", "");
        event(server, round, id, "role_match", role.hunter ? "hunter" : "survivor");
        event(server, round, id, "played:" + role.id(), Integer.toString(role.ordinal()));
        if (AccessControl.get(server.m_129783_()).isB01()) event(server, round, id, "b01", "");
        if (round.rules.infection()) event(server, round, id, "match_infection", "");
        if (round.rules.mode() == RoundRules.Mode.PLUS) event(server, round, id, "match_plus", "");
        if (round.escaped.contains(id) && round.escaped.size() >= 2) event(server, round, id, "group_escape", "");
        if (!won) return;
        event(server, round, id, role.hunter ? "win_hunter" : "win_survivor", "");
        if (role.hunter && round.escaped.isEmpty()) event(server, round, id, "clean_win", "");
        if (role.hunter && !round.rules.infection()) event(server, round, id, "hunter_win", role.id());
    }

    static void hit(ServerPlayer attacker, ServerPlayer victim, Lockdown.Round round, boolean segment) {
        var rank = round.report.player(attacker.m_20148_());
        var v = round.vitals.get(attacker.m_20148_());
        if (rank == null || !rank.role.hunter || v == null) return;
        long now = attacker.m_9236_().m_46467_();
        if (v.leftVent > 0 && now - v.leftVent <= 100) {
            event(attacker, "vent_hit");
        }
        if (segment && rank.damaged.add(victim.m_20148_()) && rank.damaged.size() == 3)
            event(attacker, "three_targets");
    }

    private RoundExtras() {}
}
