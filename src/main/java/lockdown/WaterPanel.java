package lockdown;

import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;

final class WaterPanel {
    static final int COUNT = 3, CAPACITY = 2, SAFE = 25, TRIP_TICKS = 40;
    static final int OFF = 0, NORMAL = 1, BOOST = 2;
    static final int CELLS = COUNT * 2;
    private static final int SCALE = 100;
    private final int[] levels = new int[COUNT];
    private final int[] inflow = new int[COUNT];
    private final int[] modes = new int[COUNT];
    static final int LIMIT = 15 * 20;
    private static final int PHASE = 90, SWITCH = 12;
    private int remaining = LIMIT;
    private int overload;
    private boolean tripped;

    WaterPanel() {
        var random = ThreadLocalRandom.current();
        do {
            for (int i = 0; i < COUNT; i++) {
                levels[i] = random.nextInt(44, 66) * SCALE;
                inflow[i] = random.nextInt(9, 17);
            }
        } while (!solvable());
    }

    private boolean solvable() {
        // Try each order of the idle pumps, allowing time for three switches and the breaker.
        for (int first = 0; first < COUNT; first++) {
            for (int direction : new int[]{1, 2}) {
                int[] trial = levels.clone();
                for (int phase = 0; phase < COUNT; phase++) {
                    int idle = (first + phase * direction) % COUNT;
                    for (int i = 0; i < COUNT; i++) {
                        trial[i] = adjust(trial[i], inflow[i], OFF, SWITCH);
                        trial[i] = adjust(trial[i], inflow[i], i == idle ? OFF : NORMAL, PHASE - SWITCH);
                    }
                }
                if (safe(trial)) return true;
            }
        }
        return false;
    }

    private static int adjust(int level, int rate, int mode, int ticks) {
        int change = switch (mode) {
            case NORMAL -> -34;
            case BOOST -> -60;
            default -> rate;
        };
        return Math.max(0, Math.min(100 * SCALE, level + change * ticks));
    }

    private static boolean safe(int[] levels) {
        for (int level : levels) if (level >= SAFE * SCALE) return false;
        return true;
    }

    int remaining() {
        return remaining;
    }

    boolean ready() {
        return remaining > 0 && !tripped && load() <= CAPACITY && safe(levels);
    }

    int load() {
        return modes[0] + modes[1] + modes[2];
    }

    int overload() {
        return tripped ? -1 : overload;
    }

    void tick() {
        if (remaining == 0) return;
        remaining--;
        overload = load() > CAPACITY ? overload + 1 : 0;
        if (overload > TRIP_TICKS) {
            tripped = true;
            Arrays.fill(modes, OFF);
        }
        for (int i = 0; i < COUNT; i++) levels[i] = adjust(levels[i], inflow[i], modes[i], 1);
    }

    boolean input(int action) {
        if (remaining == 0) return false;
        if (action == DeviceGame.CONFIRM) {
            if (tripped) {
                tripped = false;
                overload = 0;
                return false;
            }
            return ready();
        }
        int index = action - DeviceGame.CELL;
        if (!tripped && index >= 0 && index < COUNT * 3) modes[index / 3] = index % 3;
        return false;
    }

    int[] snapshot() {
        int[] cells = new int[CELLS];
        for (int i = 0; i < COUNT; i++) {
            cells[i] = levels[i] / SCALE;
            cells[i + COUNT] = modes[i];
        }
        return cells;
    }
}
