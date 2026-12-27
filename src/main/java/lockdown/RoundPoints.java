package lockdown;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class RoundPoints {
    enum Task {
        PANEL("Электрощиток", 5),
        VALVE("Вентиль", 10),
        LIFT("Ремонт лифта", 15),
        GENERATOR("Генератор", 25),
        CABLES("Саботаж лифта", 15),
        REAGENT("Реагент", 20);

        final String label;
        final int points;

        Task(String label, int points) {
            this.label = label;
            this.points = points;
        }
    }

    private RoundPoints() {}

    static String format(long points) {
        return String.format(Locale.ROOT, "%,d ОА", points).replace(',', ' ');
    }

    static int kill(boolean hunter) {
        return hunter ? 10 : 20;
    }

    static int escape(ExitSite.Kind exit, boolean standard, int duration, int remaining) {
        int base = switch (exit) {
            case PLAIN, GATE -> standard ? 20 : 15;
            case DECON -> standard ? 25 : 20;
            case CARGO, EMERGENCY -> standard ? 30 : 20;
            case RUPTURE -> 35;
        };
        int elapsed = duration - Math.max(0, Math.min(remaining, duration));
        return base + Math.round(base * (elapsed / (float) duration));
    }

    // Round cumulative shares so the group always receives exactly one generator reward.
    static Map<UUID, Integer> generatorShares(Map<UUID, Integer> work) {
        long total = work.values().stream().mapToLong(Integer::longValue).sum();
        if (total == 0) return Map.of();
        var shares = new LinkedHashMap<UUID, Integer>();
        long progress = 0;
        int awarded = 0;
        for (var entry : work.entrySet()) {
            progress += entry.getValue();
            int target = (int) ((progress * Task.GENERATOR.points + total / 2) / total);
            if (target > awarded) shares.put(entry.getKey(), target - awarded);
            awarded = target;
        }
        return shares;
    }
}
