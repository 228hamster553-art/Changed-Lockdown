package lockdown;

final class GeneratorCheck {
    static final int RADIUS = 30;
    static final int PERIMETER = RADIUS * 8;
    static final int TICKS = 36;
    static final int GOOD_TICKS = 7;
    private static final int PERFECT_TICKS = 2;
    private static final int ZONE_WIDTH = 3;

    private GeneratorCheck() {}

    static int cursor(float elapsed) {
        return Math.round(Math.max(0, Math.min(TICKS, elapsed)) * PERIMETER / TICKS);
    }

    // Both directions use the same logical step. Only the renderer mirrors it.
    static int zone(int step, int target) {
        return zone(step, target, false);
    }

    static int zone(int step, int target, boolean engineer) {
        int offset = step * TICKS - target * PERIMETER;
        if (offset < 0 || offset >= GOOD_TICKS * PERIMETER * (engineer ? 1.3 : 1)) return -1;
        return offset < PERFECT_TICKS * PERIMETER ? 2 : 1;
    }

    static int grace(int pingMillis) {
        return 3 + Math.min(5, Math.max(0, pingMillis) / 50);
    }

    static int grade(int step, int target, int serverTicks, int pingMillis) {
        return grade(step, target, serverTicks, pingMillis, false);
    }

    static int grade(int step, int target, int serverTicks, int pingMillis, boolean engineer) {
        if (step < 0 || step > PERIMETER) return -1;
        // Reject positions outside the time the client could reasonably have seen.
        int travel = serverTicks * PERIMETER - step * TICKS;
        if (travel < -PERIMETER || travel > grace(pingMillis) * PERIMETER) return -1;
        int result = zone(step, target, engineer);
        if (result > 0) return result;
        // The colored track extends three pixels beyond its first and last center.
        return zone(step + ZONE_WIDTH, target, engineer) > 0 || zone(step - ZONE_WIDTH, target, engineer) > 0 ? 1 : -1;
    }
}
