package lockdown;

import java.util.Arrays;

record RoundRules(boolean standard, int hunterDelay, int cargoAt, int serviceAt, int mainTwoAt, int mainOneAt) {
    static final int MINUTE = 1200;
    static final RoundRules FREE = new RoundRules(false, 0, 5, 10, 15, 20);
    static final RoundRules STANDARD = new RoundRules(true, 30, 5, 10, 15, 20);

    int generators() { return standard ? 8 : 3; }
    int seats() { return standard ? 6 : 20; }

    int opensAt(ExitSite.Kind kind) {
        return switch (kind) {
            case CARGO -> (standard ? 16 : cargoAt) * MINUTE;
            case EMERGENCY -> (standard ? 17 : serviceAt) * MINUTE;
            case PLAIN -> standard ? 15 * MINUTE : 0;
            case DECON -> standard ? 17 * MINUTE + 600 : mainTwoAt * MINUTE;
            case GATE -> (standard ? 15 : mainOneAt) * MINUTE;
            case RUPTURE -> 20 * MINUTE;
        };
    }

    RoundRules withTimes(String text) {
        if (standard) return this;
        String[] parts = text.split(" ", -1);
        if (parts.length != 5) throw new IllegalArgumentException();
        int[] values = Arrays.stream(parts).mapToInt(Integer::parseInt).toArray();
        if (values[0] < 0 || values[0] > 600) throw new IllegalArgumentException();
        for (int i = 1; i < values.length; i++) {
            if (values[i] < 0 || values[i] > 60) throw new IllegalArgumentException();
        }
        return new RoundRules(false, values[0], values[1], values[2], values[3], values[4]);
    }

    String times() {
        return hunterDelay + " " + cargoAt + " " + serviceAt + " " + mainTwoAt + " " + mainOneAt;
    }
}
