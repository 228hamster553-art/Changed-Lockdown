package lockdown;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class MimicSilence {
    static final int SECONDS = 60;
    private static final ConcurrentHashMap<UUID, Long> DEADLINES = new ConcurrentHashMap<>();

    private MimicSilence() {}

    static void apply(UUID player) {
        DEADLINES.put(player, System.nanoTime() + SECONDS * 1_000_000_000L);
    }

    static boolean active(UUID player) {
        Long deadline = DEADLINES.get(player);
        if (deadline == null) return false;
        if (deadline - System.nanoTime() > 0) return true;
        DEADLINES.remove(player, deadline);
        return false;
    }

    static void clear(UUID player) {
        DEADLINES.remove(player);
    }
}
