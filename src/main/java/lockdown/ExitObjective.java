package lockdown;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

final class ExitObjective {
    private final Map<UUID, List<ExitStatus>> sent = new HashMap<>();

    private static final class Lift {
        final LiftBoard.Repair board = new LiftBoard.Repair();
        boolean running;
        LiftBoard.Line fault;

        int arrival(int scheduled, RoundRules rules) {
            return scheduled + (fault == LiftBoard.Line.BRAKE ? fault.delay * rules.pace() : 0);
        }

    }

    private final Map<ExitSite, Lift> lifts = new HashMap<>();
    private final Map<ExitSite, Integer> departures = new HashMap<>();

    void reset() {
        sent.clear();
        departures.clear();
        lifts.clear();
    }

    boolean use(ServerPlayer player, BlockPos clicked, RoundRules rules, int elapsed) {
        boolean hunter = Lockdown.canSabotage(player);
        if (!Lockdown.canWorkObjective(player) && !hunter) return false;
        for (ExitSite site : Lockdown.arena(player).exits(ArenaSetup.get(player.m_20194_()))) {
            if (!lift(site.kind()) || !site.point().near(player, 3.5)) continue;
            var point = site.point();
            if (!clicked.equals(BlockPos.m_274561_(point.x(), point.y(), point.z()).m_7495_())) continue;
            if (!Lockdown.round(player).facility.liftPower(clicked)) return reply(player, "Лифт обесточен.");
            var lift = lifts.computeIfAbsent(site, ignored -> new Lift());
            if (rules.standard() && (elapsed >= lift.arrival(rules.opensAt(site.kind()), rules) + rules.serviceWindow() || departed(site.kind()))) {
                return reply(player, "Лифт уже ушёл.");
            }
            if (departures.getOrDefault(site, 0) >= site.kind().capacity) return reply(player, "Мест больше нет.");
            if (!hunter) {
                if (lift.running && lift.fault == null) return reply(player, "Привод исправен.");
                Lockdown.devices(player).repair(player, clicked, lift.board, worker -> {
                    if (!lift.running) {
                        Lockdown.objectiveCompleted(worker, RoundPoints.Task.LIFT);
                        Lockdown.round(worker).report.player(worker.m_20148_()).activity.add("lift:" + RoundExtras.site(worker, site));
                    }
                    lift.running = true;
                    lift.fault = null;
                    reply(worker, "Проверка пройдена · лифт запущен.");
                });
                return true;
            }
            if (lift.fault != null) return reply(player, "Повреждена линия · " + lift.fault.label);
            Lockdown.devices(player).sabotage(player, clicked, (worker, line) -> {
                lift.fault = line;
                lift.board.damage(line);
                Lockdown.objectiveCompleted(worker, RoundPoints.Task.CABLES);
                reply(worker, line.label + " · " + line.effect(rules));
            });
            return true;
        }
        return false;
    }

    private static boolean reply(ServerPlayer player, String text) {
        player.m_5661_(Component.m_237113_(text), true);
        return true;
    }

    boolean hasRoute(MinecraftServer server, RoundRules rules, int duration,
            int elapsed, StandardObjectives objectives, boolean liftCard, boolean reagent) {
        var setup = ArenaSetup.get(server);
        var sites = setup.exits();
        if (sites.isEmpty() && TestArena.get(server).ready()) {
            return rules.opensAt(ExitSite.Kind.PLAIN) < duration && objectives.hasPower(rules.generators());
        }
        var floor = FloorLootSpawns.get(server.m_129783_());
        for (var site : sites) {
            var kind = site.kind();
            int opens = rules.opensAt(kind);
            if (opens >= duration || departures.getOrDefault(site, 0) >= kind.capacity) continue;
            if (!rules.standard()) {
                if (kind == ExitSite.Kind.RUPTURE || !objectives.hasPower(kind.power)) continue;
                if (kind.card == null || objectives.hasBoxes() || floor.hasItem(RoundItems.ACCESS_CARDS.get(kind.card).get())) {
                    return true;
                }
                continue;
            }
            switch (kind) {
                case PLAIN, GATE -> {
                    if (objectives.hasPower(rules.generators())) return true;
                }
                case DECON -> {
                    if (objectives.hasWaterRoute()) return true;
                }
                case RUPTURE -> {
                    if (objectives.canUseRupture(elapsed, rules) && (reagent || objectives.ruptureReady(duration, rules))) return true;
                }
                case CARGO, EMERGENCY -> {
                    var lift = lifts.get(site);
                    int arrival = lift == null ? opens : lift.arrival(opens, rules);
                    if (elapsed < arrival + rules.serviceWindow() && !departed(kind)
                            && (liftCard || objectives.hasBoxes())) return true;
                }
            }
        }
        return false;
    }

    void tick(MinecraftServer server, RoundRules rules, int elapsed, int duration, int generators,
              StandardObjectives objectives) {
        var setup = ArenaSetup.get(server);
        boolean fallback = setup.exits().isEmpty() && TestArena.get(server).ready();
        for (ServerPlayer player : Lockdown.online(server)) {
            if (!Lockdown.inGame(player, this) || !Lockdown.tracksExits(player)) continue;
            boolean canLeave = Lockdown.canWorkObjective(player) && !Lockdown.devices(player).active(player);
            var statuses = new ArrayList<ExitStatus>();
            var sites = Lockdown.arena(player).exits(setup);
            var numbers = new EnumMap<ExitSite.Kind, Integer>(ExitSite.Kind.class);
            boolean evacuated = false;
            for (ExitSite site : sites) {
                var kind = site.kind();
                if (kind == ExitSite.Kind.RUPTURE && !rules.standard()) continue;
                String name = label(kind, rules.standard());
                int number = numbers.merge(kind, 1, Integer::sum);
                if (number > 1) name += " · " + number;
                boolean near = site.point().near(player, Math.max(site.radius(), 4));
                var progress = progress(player, site, rules, generators, objectives);
                var status = ExitStatus.evaluate(kind, name, rules, elapsed, duration, near, progress);
                if (lift(kind) && !Lockdown.round(player).facility.liftPower(site.point().block().m_7495_())) {
                    status = noPower(status);
                }
                statuses.add(status);
                if (canLeave && status.open() && site.contains(player)) {
                    departures.merge(site, 1, Integer::sum);
                    Lockdown.evacuate(player, kind, RoundExtras.site(player, site));
                    evacuated = true;
                    break;
                }
            }
            if (evacuated) continue;

            if (fallback) {
                boolean near = TestArena.atExit(player, Lockdown.arena(player));
                var progress = new ExitStatus.Progress(generators, 0, 0, false, false, false, null, false, 1);
                var status = ExitStatus.evaluate(ExitSite.Kind.PLAIN, "Выход", rules, elapsed, duration, near, progress);
                if (canLeave && near && status.open()) {
                    Lockdown.evacuate(player, ExitSite.Kind.PLAIN, "plain:training");
                    continue;
                }
                statuses.add(status);
            }
            UUID id = player.m_20148_();
            if (!statuses.equals(sent.get(id))) {
                var snapshot = List.copyOf(statuses);
                sent.put(id, snapshot);
                HealthSync.exits(player, snapshot);
            }
        }
    }

    boolean signalReady(ServerPlayer player, BlockPos pos, Lockdown.Round round, int elapsed) {
        for (var site : round.arena.exits(ArenaSetup.get(player.m_20194_()))) {
            if (!site.point().block().m_7495_().equals(pos)) continue;
            if (lift(site.kind()) && !round.facility.liftPower(pos)) return false;
            var progress = progress(player, site, round.rules, round.generators.activeCount(), round.objectives);
            return ExitStatus.evaluate(site.kind(), label(site.kind(), round.rules.standard()), round.rules,
                    elapsed, round.duration, false, progress).open();
        }
        return false;
    }

    private static ExitStatus noPower(ExitStatus status) {
        return new ExitStatus(status.name(), status.requirements(), status.near(),
                status.opensIn(), status.closesIn(), "Нет питания");
    }

    private ExitStatus.Progress progress(ServerPlayer player, ExitSite site, RoundRules rules, int generators,
                                         StandardObjectives objectives) {
        var kind = site.kind();
        var lift = lifts.get(site);
        boolean card = rules.standard() && lift(kind)
                ? StandardObjectives.find(player, RoundItems.LIFT_CARD.get()) >= 0
                    || player.m_21206_().m_41720_() == RoundItems.LIFT_CARD.get()
                : hasCard(player, kind.card);
        return new ExitStatus.Progress(generators, objectives.repairedPumps(), objectives.repairedPanels(),
                objectives.reagentPoured(), lift != null && lift.running, card, lift == null ? null : lift.fault,
                departed(kind), kind.capacity - departures.getOrDefault(site, 0));
    }

    private boolean departed(ExitSite.Kind kind) {
        return departures.keySet().stream().anyMatch(site -> site.kind() == kind);
    }

    static boolean lift(ExitSite.Kind kind) {
        return kind == ExitSite.Kind.CARGO || kind == ExitSite.Kind.EMERGENCY;
    }

    static String label(ExitSite.Kind kind, boolean standard) {
        return standard && lift(kind) ? "Служебный лифт " + (kind == ExitSite.Kind.CARGO ? 1 : 2) : kind.label;
    }

    private static boolean hasCard(ServerPlayer player, AccessZone zone) {
        if (zone == null) return true;
        for (int i = 0; i < Lockdown.HOTBAR_SLOTS; i++) {
            if (RoundItems.accessZone(player.m_150109_().m_8020_(i)) == zone) return true;
        }
        return RoundItems.accessZone(player.m_21206_()) == zone;
    }
}
