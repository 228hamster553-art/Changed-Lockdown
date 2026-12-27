package lockdown;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.registries.ForgeRegistries;

final class ExitObjective {
    private final Map<UUID, List<ExitStatus>> sent = new HashMap<>();

    private static final class Cables {
        int readyAt;
        boolean broken;
    }

    private final java.util.Set<ExitSite> repaired = new java.util.HashSet<>();

    private final Map<ExitSite, Integer> departures = new HashMap<>();
    private final Map<ExitSite.Kind, Cables> cables = new EnumMap<>(ExitSite.Kind.class);

    void reset() {
        sent.clear();
        departures.clear();
        repaired.clear();
        cables.clear();
    }

    boolean use(ServerPlayer player, BlockPos clicked, RoundRules rules, int elapsed) {
        boolean hunter = Lockdown.canSabotage(player);
        if (!Lockdown.canWorkObjective(player) && !(hunter && rules.standard())) return false;
        for (ExitSite site : Lockdown.arena(player).exits(ArenaSetup.get(player.m_20194_()))) {
            if (!lift(site.kind()) || !site.point().near(player, 3.5)) continue;
            var point = site.point();
            if (!clicked.equals(BlockPos.m_274561_(point.x(), point.y(), point.z()).m_7495_())) continue;
            if (rules.standard() && (elapsed >= rules.opensAt(site.kind()) + ExitStatus.SERVICE_WINDOW || departed(site.kind()))) {
                return reply(player, "Лифт уже ушёл.");
            }
            if (departures.getOrDefault(site, 0) >= site.kind().capacity) return reply(player, "Мест больше нет.");
            var action = cables.get(site.kind());
            if (action != null && action.broken) return reply(player, "Лифт сломан.");
            if (!hunter) {
                if (repaired.contains(site)) return reply(player, "Привод исправен.");
                Lockdown.devices(player).start(player, DeviceGame.Kind.LIFT, clicked, worker -> {
                    if (repaired.add(site)) Lockdown.objectiveCompleted(worker, RoundPoints.Task.LIFT);
                    reply(worker, "Привод лифта восстановлен.");
                });
                return true;
            }
            if (action == null) {
                Lockdown.devices(player).start(player, DeviceGame.Kind.CABLES, clicked, worker -> {
                    var cut = new Cables();
                    cut.readyAt = Lockdown.elapsed(worker) + 600;
                    if (cables.putIfAbsent(site.kind(), cut) != null) return;
                    Lockdown.objectiveCompleted(worker, RoundPoints.Task.CABLES);
                    reply(worker, "Провода перерезаны · вернитесь к люку через 30 с.");
                });
                return true;
            }
            if (elapsed < action.readyAt) {
                return reply(player, "Провода перерезаны · " + ((action.readyAt - elapsed + 19) / 20) + " с до поломки");
            }
            action.broken = true;
            var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("minecraft", "entity.generic.explode"));
            for (ServerPlayer listener : Lockdown.online(player.m_20194_())) {
                if (!Lockdown.sameGame(player, listener) || !Lockdown.canWorkObjective(listener)) continue;
                listener.m_9236_().m_5594_(null, listener.m_20183_(), sound, SoundSource.BLOCKS, 4, 0.6F);
                reply(listener, label(site.kind(), true) + " сорвался.");
            }
            return reply(player, "Лифт сломан.");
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
                    if (objectives.canUseRupture(elapsed) && (reagent || objectives.ruptureReady(duration))) return true;
                }
                case CARGO, EMERGENCY -> {
                    var action = cables.get(kind);
                    if (elapsed < opens + ExitStatus.SERVICE_WINDOW && !departed(kind) && (action == null || !action.broken)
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
                statuses.add(status);
                if (canLeave && status.open() && site.contains(player)) {
                    departures.merge(site, 1, Integer::sum);
                    Lockdown.evacuate(player, kind);
                    evacuated = true;
                    break;
                }
            }
            if (evacuated) continue;

            if (fallback) {
                boolean near = TestArena.atExit(player, Lockdown.arena(player));
                var progress = new ExitStatus.Progress(generators, 0, 0, false, false, false, false, false, 1);
                var status = ExitStatus.evaluate(ExitSite.Kind.PLAIN, "Выход", rules, elapsed, duration, near, progress);
                if (canLeave && near && status.open()) {
                    Lockdown.evacuate(player, ExitSite.Kind.PLAIN);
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

    private ExitStatus.Progress progress(ServerPlayer player, ExitSite site, RoundRules rules, int generators,
                                         StandardObjectives objectives) {
        var kind = site.kind();
        var action = cables.get(kind);
        boolean card = rules.standard() && lift(kind)
                ? StandardObjectives.find(player, RoundItems.LIFT_CARD.get()) >= 0
                    || player.m_21206_().m_41720_() == RoundItems.LIFT_CARD.get()
                : hasCard(player, kind.card);
        return new ExitStatus.Progress(generators, objectives.repairedPumps(), objectives.repairedPanels(),
                objectives.reagentPoured(), repaired.contains(site), card, action != null && action.broken,
                departed(kind), kind.capacity - departures.getOrDefault(site, 0));
    }

    private boolean departed(ExitSite.Kind kind) {
        return departures.keySet().stream().anyMatch(site -> site.kind() == kind);
    }

    private static boolean lift(ExitSite.Kind kind) {
        return kind == ExitSite.Kind.CARGO || kind == ExitSite.Kind.EMERGENCY;
    }

    private static String label(ExitSite.Kind kind, boolean standard) {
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
