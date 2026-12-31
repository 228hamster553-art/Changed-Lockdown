package lockdown;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

record ExitStatus(String name, List<Requirement> requirements, boolean near,
                  int opensIn, int closesIn, String unavailable) {
    record Requirement(boolean done, String label) {
        boolean damaged() { return label.startsWith("Повреждение · "); }
        String text() { return (damaged() ? "! " : done ? "✓ " : "· ") + label; }
    }

    record Progress(int generators, int pumps, int panels, boolean poured, boolean repaired,
                    boolean hasCard, LiftBoard.Line fault, boolean departed, int places) {}


    static ExitStatus evaluate(ExitSite.Kind kind, String name, RoundRules rules, int elapsed,
                               int duration, boolean near, Progress progress) {
        return evaluate(kind, name, rules, elapsed, duration, near, progress, null);
    }

    static ExitStatus evaluate(ExitSite.Kind kind, String name, RoundRules rules, int elapsed,
                               int duration, boolean near, Progress progress, MapLayout.ExitRule configured) {
        int opens = opensAt(kind, rules, configured, duration);
        boolean lift = kind == ExitSite.Kind.CARGO || kind == ExitSite.Kind.EMERGENCY;
        boolean timedLift = lift && rules.standard();
        var fault = progress.fault();
        if (fault == LiftBoard.Line.BRAKE) opens += fault.delay * rules.pace();
        int closes = timedLift ? opens + rules.serviceWindow() : duration;
        if (fault == LiftBoard.Line.DOORS) opens += fault.delay * rules.pace();
        String unavailable = "";
        if (fault == LiftBoard.Line.POWER) unavailable = "Питание · вызов заблокирован";
        else if (timedLift && progress.departed()) unavailable = "Лифт уже ушёл";
        else if (timedLift && elapsed >= closes) unavailable = "Лифт уехал";
        else if (progress.places() <= 0) unavailable = "Мест нет";
        else if (opens >= duration) unavailable = "Не откроется до конца раунда";
        else if (kind == ExitSite.Kind.RUPTURE && !progress.poured() && elapsed > rules.pouringDeadline()) {
            unavailable = "Срок заливки истёк";
        }

        var requirements = new ArrayList<Requirement>();
        if (lift) {
            if (fault == null) {
                add(requirements, progress.repaired(), progress.repaired() ? "Привод восстановлен" : "Привод · ПКМ по полу в центре");
            } else {
                add(requirements, progress.repaired() && fault != LiftBoard.Line.POWER, "Повреждение · " + fault.label);
            }
            String card = timedLift ? "Карта служебного лифта" : "Карта · " + kind.card.label;
            add(requirements, progress.hasCard(), card);
        }
        if (rules.standard()) {
            switch (kind) {
                case PLAIN, GATE -> {
                    if (configured == null) count(requirements, "Генераторы", progress.generators(), rules.generators());
                }
                case DECON -> {
                    count(requirements, "Насосы", progress.pumps(), 2);
                    count(requirements, "Щитки", progress.panels(), 2);
                }
                case RUPTURE -> add(requirements, progress.poured(), progress.poured() ? "Реагент залит" : "Залить реагент до " + time(seconds(rules.pouringDeadline())));
                case CARGO, EMERGENCY -> { }
            }
        } else {
            if (kind.power > 0 && configured == null) count(requirements, "Генераторы", progress.generators(), kind.power);
            if (!lift && kind.card != null) add(requirements, progress.hasCard(), "Карта · " + kind.card.label);
        }
        if (configured != null && configured.generators() > 0) count(requirements, "Генераторы", progress.generators(), configured.generators());
        if (kind.capacity != Integer.MAX_VALUE) {
            int places = timedLift ? (progress.departed() ? 0 : 1) : progress.places();
            add(requirements, places > 0, "Свободных мест · " + places);
        }
        return new ExitStatus(name, List.copyOf(requirements), near, seconds(opens - elapsed),
                timedLift ? seconds(closes - elapsed) : -1, unavailable);
    }

    static int opensAt(ExitSite.Kind kind, RoundRules rules, MapLayout.ExitRule configured, int duration) {
        if (configured == null) return rules.opensAt(kind);
        int target = configured.minutes() * RoundRules.MINUTE * rules.pace();
        return rules.pace() > 1 ? Math.min(target, Math.max(0, duration - 2 * RoundRules.MINUTE)) : target;
    }

    private static void add(List<Requirement> requirements, boolean done, String label) {
        requirements.add(new Requirement(done, label));
    }

    private static void count(List<Requirement> requirements, String label, int current, int needed) {
        add(requirements, current >= needed, label + " " + Math.min(current, needed) + "/" + needed);
    }

    private static int seconds(int ticks) {
        return Math.max(0, (ticks + 19) / 20);
    }

    private static String time(int seconds) {
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    boolean ready() {
        return unavailable.isEmpty() && requirements.stream().allMatch(Requirement::done);
    }

    boolean open() {
        return ready() && opensIn == 0;
    }

    String state() {
        if (!unavailable.isEmpty()) return unavailable;
        if (!ready()) return "Не все условия выполнены";
        if (opensIn > 0) return "Откроется через " + time(opensIn);
        return closesIn < 0 ? "Открыт" : "Открыт · до отъезда " + time(closesIn);
    }
}
