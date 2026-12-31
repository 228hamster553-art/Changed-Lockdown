package lockdown;

import java.util.Arrays;

record RoundRules(Mode mode, int hunterDelay, int cargoAt, int serviceAt, int mainTwoAt, int mainOneAt) {
    static final int MINUTE = 1200;
    enum Mode {
        STANDARD("Стандартная игра"), PLUS("Игра+"), INFECTION("Инфекция"), FREE("Свободная игра");
        final String label;
        Mode(String label) { this.label = label; }
        RoundRules rules() {
            return switch (this) {
                case FREE -> RoundRules.FREE;
                case STANDARD -> RoundRules.STANDARD;
                case PLUS -> RoundRules.PLUS;
                case INFECTION -> RoundRules.INFECTION;
            };
        }
    }

    static final RoundRules FREE = new RoundRules(Mode.FREE, 0, 5, 10, 15, 20);
    static final RoundRules STANDARD = new RoundRules(Mode.STANDARD, 30, 5, 10, 15, 20);
    static final RoundRules PLUS = new RoundRules(Mode.PLUS, 60, 5, 10, 15, 20);
    static final RoundRules INFECTION = new RoundRules(Mode.INFECTION, 0, 5, 10, 15, 20);

    int pace() { return mode == Mode.PLUS ? 2 : 1; }
    int minutes() { return mode == Mode.PLUS ? 40 : 25; }
    int reward(int points) {
        if (!standard()) return 0;
        return mode == Mode.PLUS ? (int) Math.round(points * 1.5) : points;
    }
    int serviceWindow() { return 2 * MINUTE * pace(); }
    int reactionTime() { return 10 * MINUTE * pace(); }
    int pouringDeadline() { return opensAt(ExitSite.Kind.RUPTURE) - reactionTime(); }

    boolean standard() { return mode != Mode.FREE; }
    boolean infection() { return mode == Mode.INFECTION; }
    boolean allows(Lockdown.Role role) {
        if (!role.hunter) return true;
        if (infection()) return role == Lockdown.Role.MIMIC;
        return role != Lockdown.Role.MIMIC;
    }

    int generators() { return standard() ? 8 : 3; }
    int seats() { return standard() ? 6 : 20; }

    int opensAt(ExitSite.Kind kind) {
        int scheduled = switch (kind) {
            case CARGO -> (standard() ? 16 : cargoAt) * MINUTE;
            case EMERGENCY -> (standard() ? 17 : serviceAt) * MINUTE;
            case PLAIN -> standard() ? 15 * MINUTE : 0;
            case DECON -> standard() ? 17 * MINUTE + 600 : mainTwoAt * MINUTE;
            case GATE -> (standard() ? 15 : mainOneAt) * MINUTE;
            case RUPTURE -> 20 * MINUTE;
        };
        return mode == Mode.PLUS ? Math.min(scheduled * 2, 38 * MINUTE) : scheduled;
    }

    RoundRules withTimes(String text) {
        if (standard()) return this;
        String[] parts = text.split(" ", -1);
        if (parts.length != 5) throw new IllegalArgumentException();
        int[] values = Arrays.stream(parts).mapToInt(Integer::parseInt).toArray();
        if (values[0] < 0 || values[0] > 600) throw new IllegalArgumentException();
        for (int i = 1; i < values.length; i++) {
            if (values[i] < 0 || values[i] > 60) throw new IllegalArgumentException();
        }
        return new RoundRules(Mode.FREE, values[0], values[1], values[2], values[3], values[4]);
    }

    String times() {
        return hunterDelay + " " + cargoAt + " " + serviceAt + " " + mainTwoAt + " " + mainOneAt;
    }
}
