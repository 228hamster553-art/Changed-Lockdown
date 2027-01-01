package lockdown;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

final class RoundReport {
    static final int ENTRY_MS = 400, HOLD_MS = 1000, RECOIL_MS = 150, SHUT_MS = 150;
    static final int CLOSE_MS = ENTRY_MS + HOLD_MS + RECOIL_MS + SHUT_MS;
    static final int DEATH_MS = 5000, RESULT_MS = 3000, SUMMARY_MS = 10000;
    static final int END_TICKS = (CLOSE_MS + RESULT_MS + SUMMARY_MS) / 50;
    private static final String NONE = "—";

    record Row(String label, Component value) {
        Row(String label, String value) {
            this(label, Component.m_237113_(value));
        }
    }

    record Portrait(String name, Lockdown.Role role, ProfileCard card, String form, boolean posed) {
        void write(FriendlyByteBuf buffer) {
            buffer.m_130070_(name);
            buffer.m_130068_(role);
            card.write(buffer);
            buffer.m_130070_(form);
            buffer.writeBoolean(posed);
        }

        static Portrait read(FriendlyByteBuf buffer) {
            return new Portrait(buffer.m_130136_(32), buffer.m_130066_(Lockdown.Role.class),
                    ProfileCard.read(buffer), buffer.m_130136_(120), buffer.readBoolean());
        }
    }

    record Scene(boolean death, String heading, List<Row> rows, List<Portrait> mvp) {
        Scene(boolean death, String heading, List<Row> rows) { this(death, heading, rows, List.of()); }
        void write(FriendlyByteBuf buffer) {
            buffer.writeBoolean(death);
            buffer.m_130072_(heading, 80);
            buffer.m_130130_(rows.size());
            for (Row row : rows) {
                buffer.m_130072_(row.label, 80);
                buffer.m_130083_(row.value);
            }
            buffer.m_236828_(mvp, (out, portrait) -> portrait.write(out));
        }

        static Scene read(FriendlyByteBuf buffer) {
            boolean death = buffer.readBoolean();
            String heading = buffer.m_130136_(80);
            int count = buffer.m_130242_();
            if (count < 0 || count > 6) throw new IllegalArgumentException("Invalid round summary");
            var rows = new ArrayList<Row>(count);
            for (int i = 0; i < count; i++) rows.add(new Row(buffer.m_130136_(80), buffer.m_130238_()));
            return new Scene(death, heading, List.copyOf(rows), buffer.m_236845_(Portrait::read));
        }
    }

    static final class PlayerStats {
        final String name;
        final Lockdown.Role role;
        final Portrait portrait;
        final Map<RoundPoints.Task, Integer> tasks = new EnumMap<>(RoundPoints.Task.class);
        final java.util.Set<String> activity = new java.util.HashSet<>();
        final java.util.List<String> shopEvents = new java.util.ArrayList<>();
        final java.util.Set<UUID> damaged = new java.util.HashSet<>();
        int kills, damage, points;
        boolean escaped, died;

        PlayerStats(String name, Lockdown.Role role, Portrait portrait) {
            this.portrait = portrait;
            this.name = name;
            this.role = role;
        }

        String tasksLabel() {
            int count = completed();
            int last = count % 10;
            if (count % 100 >= 11 && count % 100 <= 14) return count + " задач";
            return count + (last == 1 ? " задача" : last >= 2 && last <= 4 ? " задачи" : " задач");
        }

        int completed() {
            return tasks.values().stream().mapToInt(Integer::intValue).sum();
        }

        String taskList() {
            if (tasks.isEmpty()) return "Нет выполненных задач";
            return tasks.entrySet().stream().map(e -> e.getKey().label + (e.getValue() > 1 ? " ×" + e.getValue() : ""))
                    .collect(Collectors.joining(" · "));
        }
    }

    private final Map<UUID, PlayerStats> players = new LinkedHashMap<>();
    private String firstDeath = NONE, firstKill = NONE;

    boolean hasKill() { return !firstKill.equals(NONE); }

    void register(UUID id, String name, Lockdown.Role role, ProfileExtras extras, String form) {
        var card = ProfileCard.of(extras);
        players.put(id, new PlayerStats(name, role, new Portrait(name, role, card, form,
                !extras.selected("POSE:" + role.id()).isEmpty())));
    }

    List<Portrait> mvp(boolean scored) {
        if (!scored) return List.of();
        int highest = players.values().stream().mapToInt(p -> p.points).max().orElse(0);
        return players.values().stream().filter(p -> p.points == highest).map(p -> p.portrait).toList();
    }

    PlayerStats player(UUID id) {
        return players.get(id);
    }

    void task(UUID id, RoundPoints.Task task) {
        players.get(id).tasks.merge(task, 1, Integer::sum);
    }

    void damage(UUID id, int segments) {
        var attacker = players.get(id);
        if (attacker != null && attacker.role.hunter) attacker.damage += segments;
    }

    void award(UUID id, int points) {
        var player = players.get(id);
        if (player != null) player.points += points;
    }

    Scene death(UUID id, UUID killer, Component cause, int elapsed) {
        var victim = players.get(id);
        victim.died = true;
        var attacker = players.get(killer);
        String time = String.format(Locale.ROOT, "%02d:%02d", elapsed / 1200, elapsed / 20 % 60);
        if (firstDeath.equals(NONE)) firstDeath = victim.name + " · " + time;
        Row reason;
        if (attacker != null && attacker.role.hunter != victim.role.hunter) {
            attacker.kills++;
            if (firstKill.equals(NONE)) firstKill = attacker.name + " → " + victim.name;
            String team = attacker.role.hunter ? "Образец" : "Выживший";
            reason = new Row("Убийца", attacker.portrait.card.labeled(attacker.name + " · " + team + " · " + attacker.role.label));
        } else {
            reason = new Row("Причина смерти", cause);
        }
        return new Scene(true, "Вы погибли", List.of(reason, new Row("Время в раунде", time),
                new Row("Выполненные задачи", victim.taskList())));
    }

    List<Row> summary(boolean scored) {
        var survivors = leaders(p -> !p.role.hunter, Comparator.comparingInt(PlayerStats::completed),
                p -> p.portrait.card.labeled(p.name + " · " + p.tasksLabel()));
        var hunters = leaders(p -> p.role.hunter, Comparator.comparingInt((PlayerStats p) -> p.kills)
                .thenComparingInt(p -> p.damage), p -> p.portrait.card.labeled(p.name + " · " + p.kills + " уб. · " + p.damage + " ХП"));
        var mvp = scored ? leaders(p -> true, Comparator.comparingInt(p -> p.points),
                p -> p.portrait.card.labeled(p.name + " · " + p.role.label + " · " + RoundPoints.format(p.points))) : NONE;
        String escaped = players.values().stream().filter(p -> p.escaped).map(p -> p.name).collect(Collectors.joining(", "));
        return List.of(new Row("Самый полезный выживший", survivors), new Row("Самый полезный охотник", hunters),
                new Row("Первая смерть", firstDeath), new Row("Первое убийство", firstKill),
                new Row("Сбежавшие", escaped.isEmpty() ? NONE : escaped), new Row("MVP матча", mvp));
    }

    private String leaders(Predicate<PlayerStats> filter, Comparator<PlayerStats> ranking, Function<PlayerStats, String> display) {
        var best = players.values().stream().filter(filter).max(ranking).orElse(null);
        if (best == null) return NONE;
        return players.values().stream().filter(filter).filter(p -> ranking.compare(p, best) == 0)
                .map(display).collect(Collectors.joining("  /  "));
    }
}
