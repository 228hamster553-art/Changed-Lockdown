package lockdown;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

record ProfileExtras(Map<String, Integer> counts, Map<String, String> selections) {
    static final ProfileExtras EMPTY = new ProfileExtras(Map.of(), Map.of());
    static final long WEEK_SECONDS = 7 * 86400L;
    static final long MONDAY_OFFSET = 3 * 86400L;

    ProfileExtras {
        String legacy = selections.get("EMBLEM");
        if (legacy != null && legacy.startsWith("seal_")) {
            selections = new HashMap<>(selections);
            selections.remove("EMBLEM");
            selections.putIfAbsent("SEAL", legacy);
        }
        counts = Map.copyOf(counts);
        selections = Map.copyOf(selections);
    }

    int count(String key) { return counts.getOrDefault(key, 0); }
    boolean archived(String event) { return count("archive_unlocked:" + event) != 0 || count(event) > 0; }
    boolean owns(String id) { return count("owned:" + id) > 0; }
    String selected(String category) { return selections.getOrDefault(category, ""); }

    String title() {
        var item = ExtrasCatalog.find(selected("TITLE"));
        return item == null ? "" : item.name();
    }

    ProfileExtras buy(ExtrasCatalog.Item item) {
        var updated = new HashMap<>(counts);
        updated.put("owned:" + item.id(), 1);
        return new ProfileExtras(updated, selections);
    }

    ProfileExtras equip(String category, String item) {
        var updated = new HashMap<>(selections);
        if (item.isEmpty()) updated.remove(category);
        else updated.put(category, item);
        return new ProfileExtras(counts, updated);
    }

    static int week() { return (int) Math.floorDiv(Instant.now().getEpochSecond() + MONDAY_OFFSET, WEEK_SECONDS); }
    static long untilRefresh() { return (week() + 1L) * WEEK_SECONDS - MONDAY_OFFSET - Instant.now().getEpochSecond(); }

    List<Integer> operations() {
        if (count("week") != week()) return List.of();
        return List.of(count("op0"), count("op1"), count("op2"));
    }

    ProfileExtras rotate(int week, String rotation) {
        if (count("week") >= week) return this;
        var updated = new HashMap<>(counts);
        updated.keySet().removeIf(key -> key.startsWith("weekly:"));
        updated.put("week", week);
        String[] parts = rotation.split(" ");
        for (int i = 0; i < 3; i++) updated.put("op" + i, Integer.parseInt(parts[i]));
        updated.put("weekly:role", Integer.parseInt(parts[3]));
        return new ProfileExtras(updated, selections);
    }

    static String rotation(UUID id, LobbyProtocol.Stats stats, int supported) {
        var p = stats.extras();
        var roles = java.util.Arrays.stream(Lockdown.Role.values()).filter(stats::unlocked)
                .sorted(java.util.Comparator.comparingInt(role -> p.count("played:" + role.id()))).toList();
        var chosen = roles.get(0);
        List<Integer> choices = new ArrayList<>();
        for (int i = 1; i < ExtrasCatalog.OPERATIONS.size(); i++) if ((supported & (1 << i)) != 0) choices.add(i);
        Collections.shuffle(choices, new Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits() ^ week()));
        return "0 " + choices.get(0) + " " + choices.get(1) + " " + chosen.ordinal();
    }

    record Result(ProfileExtras profile, int reward) {}

    Result event(int week, int pace, String event, String detail) {
        var updated = new HashMap<>(counts);
        if (ExtrasCatalog.ARCHIVE.stream().anyMatch(entry -> entry.event().equals(event)))
            updated.put("archive_unlocked:" + event, 1);
        if (pace > 0) updated.merge(event, 1, (a, b) -> a == Integer.MAX_VALUE ? a : a + 1);
        if (event.startsWith("exit_") && !detail.isEmpty()) updated.put("archive:" + detail, 1);
        if (event.equals("exit") && updated.putIfAbsent("route:" + detail, 1) == null)
            updated.merge("doors", 1, Integer::sum);
        if (event.equals("hunter_win") && updated.putIfAbsent("won:" + detail, 1) == null)
            updated.merge("hunter_wins", 1, Integer::sum);
        int archive = (int) ExtrasCatalog.ARCHIVE.stream().filter(entry -> !entry.event().equals("archive_count")
                && (updated.getOrDefault(entry.event(), 0) > 0 || updated.containsKey("archive_unlocked:" + entry.event()))).count();
        updated.put("archive_count", archive);
        int reward = 0;
        if (pace > 0 && week == updated.getOrDefault("week", 0)) {
            if (event.equals("role_match") || event.equals("task_types") || event.equals("zone_cards") || event.equals("exit")) {
                String category = switch (event) { case "role_match" -> "both_roles"; case "exit" -> "doors"; default -> event; };
                if (updated.putIfAbsent("weekly:" + category + ":" + detail, 1) == null)
                    updated.merge("weekly:" + category, 1, Integer::sum);
            } else {
                updated.merge("weekly:" + event, 1, Integer::sum);
            }
            if (event.startsWith("played:") && detail.equals(Integer.toString(count("weekly:role"))))
                updated.merge("weekly:rare_role", 1, Integer::sum);
            for (int i = 0; i < 3; i++) {
                int index = updated.getOrDefault("op" + i, 0);
                var operation = ExtrasCatalog.OPERATIONS.get(index);
                if (updated.getOrDefault("weekly:" + operation.event(), 0) < operation.goal()
                        || updated.putIfAbsent("weekly:paid:" + index, 1) != null) continue;
                if (index >= 18) updated.put("owned:" + (index == 18 ? "seal_evac" : "seal_shift"), 1);
                else reward += pace == 2 ? Math.round(operation.reward() * 1.5f) : operation.reward();
            }
        }
        return new Result(new ProfileExtras(updated, selections), reward);
    }

    CompoundTag write() {
        var tag = new CompoundTag();
        var counters = new CompoundTag();
        counts.forEach(counters::m_128405_);
        tag.m_128365_("Counters", counters);
        var equipped = new CompoundTag();
        selections.forEach(equipped::m_128359_);
        tag.m_128365_("Equipped", equipped);
        return tag;
    }

    static ProfileExtras read(CompoundTag tag) {
        if (tag == null || tag.m_128456_()) return EMPTY;
        var counters = tag.m_128469_("Counters");
        var equipped = tag.m_128469_("Equipped");
        var counts = new HashMap<String, Integer>();
        var selections = new HashMap<String, String>();
        for (String key : counters.m_128431_()) counts.put(key, counters.m_128451_(key));
        for (String key : equipped.m_128431_()) selections.put(key, equipped.m_128461_(key));
        return new ProfileExtras(counts, selections);
    }
}
