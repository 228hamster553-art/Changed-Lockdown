package lockdown;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.ltxprogrammer.changed.block.AbstractLargeLabDoor;
import net.ltxprogrammer.changed.block.entity.OpenableDoor;
import net.ltxprogrammer.changed.block.NineSection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;

final class FacilitySystems {
    enum Emergency {
        ISOLATION("Аварийная изоляция", 75, LobbyProtocol.Modifier.ISOLATION),
        SECTOR("Отключение сектора", 60, LobbyProtocol.Modifier.SECTOR_OUTAGE),
        BLACKOUT("Полный блэкаут", 25, LobbyProtocol.Modifier.BLACKOUT);

        final String label;
        final int seconds;
        final LobbyProtocol.Modifier modifier;

        Emergency(String label, int seconds, LobbyProtocol.Modifier modifier) {
            this.label = label;
            this.seconds = seconds;
            this.modifier = modifier;
        }
    }

    enum Signal {
        HUNTER("Охотник здесь"), MEDIC("Нужен медик"), TASK("Нужна помощь с задачей"), EXIT("Выход готов");

        final String label;
        Signal(String label) { this.label = label; }
    }

    record Marker(BlockPos pos, String label) {}
    record Hud(String event, String work, List<Marker> markers) {
        static final Hud EMPTY = new Hud("", "", List.of());

        void write(FriendlyByteBuf buffer) {
            buffer.m_130070_(event);
            buffer.m_130070_(work);
            buffer.m_130130_(markers.size());
            for (var marker : markers) {
                buffer.m_130064_(marker.pos());
                buffer.m_130070_(marker.label());
            }
        }

        static Hud read(FriendlyByteBuf buffer) {
            String event = buffer.m_130136_(160);
            String work = buffer.m_130136_(160);
            int size = LobbyProtocol.index(buffer, 17);
            var markers = new ArrayList<Marker>(size);
            for (int i = 0; i < size; i++) markers.add(new Marker(buffer.m_130135_(), buffer.m_130136_(120)));
            return new Hud(event, work, List.copyOf(markers));
        }
    }

    record Menu(int token, boolean radio, String heading, List<String> options) {
        void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(token);
            buffer.writeBoolean(radio);
            buffer.m_130070_(heading);
            buffer.m_130130_(options.size());
            options.forEach(buffer::m_130070_);
        }

        static Menu read(FriendlyByteBuf buffer) {
            int token = buffer.m_130242_();
            boolean radio = buffer.readBoolean();
            String heading = buffer.m_130136_(160);
            int count = LobbyProtocol.index(buffer, 5);
            var options = new ArrayList<String>(count);
            for (int i = 0; i < count; i++) options.add(buffer.m_130136_(160));
            return new Menu(token, radio, heading, List.copyOf(options));
        }
    }

    private static final BlockPos ISOLATION = new BlockPos(82, 102, 54);
    private static final BlockPos PANEL = new BlockPos(53, 102, 46);
    private static final BlockPos GENERATOR = new BlockPos(106, 93, 42);
    static final BlockPos LIFT = new BlockPos(18, 91, 48);
    private static final BlockPos CONNECTOR = new BlockPos(54, 101, 44);
    private static final BlockPos GRATE = new BlockPos(54, 101, 48);
    private static final BlockPos SECTOR_MIN = new BlockPos(0, 91, 0);
    private static final BlockPos SECTOR_MAX = new BlockPos(111, 107, 92);
    private static final String SECTOR_NAME = "Погрузка и склады";
    private static final DustParticleOptions ALERT = new DustParticleOptions(new Vector3f(1, .17f, .08f), 1.1f);
    private static final DustParticleOptions GUIDE = new DustParticleOptions(new Vector3f(.55f, .72f, .58f), .55f);
    private static final List<BlockPos> GUIDES = List.of(new BlockPos(35, 101, 44), new BlockPos(46, 101, 44),
            new BlockPos(60, 101, 44), new BlockPos(80, 101, 54), new BlockPos(85, 101, 54),
            new BlockPos(18, 92, 48), new BlockPos(166, 83, 145), new BlockPos(22, 74, 134));
    private record Terminal(String zone, List<BlockPos> tasks, List<BlockPos> exits) {}
    private record RadioKey(String zone, Signal signal) {}
    private record RadioSignal(Marker marker, int expires) {}
    private record Selection(int token, BlockPos pos, int expires) {}
    private static final class Work {
        final BlockPos pos;
        final int ends;
        final int target;
        int held;

        Work(BlockPos pos, int ends, int target, int now) {
            this.pos = pos;
            this.ends = ends;
            this.target = target;
            held = now;
        }
    }

    private static final class Circuit {
        final BlockPos generator;
        final List<BlockPos> consumers;
        int selection;
        int lockedUntil;
        UUID worker;

        Circuit(BlockPos generator, BlockPos first, BlockPos second) {
            this.generator = generator;
            consumers = List.of(first, second);
        }
    }

    static boolean supported(RoundRules rules) {
        return rules.mode() == RoundRules.Mode.STANDARD || rules.mode() == RoundRules.Mode.PLUS;
    }

    private final Map<BlockPos, BlockState> original = new LinkedHashMap<>();
    private final Map<BlockPos, BlockState> fixtures = new LinkedHashMap<>();
    private final Map<BlockPos, Boolean> doorStates = new LinkedHashMap<>();
    private final Map<BlockPos, Terminal> terminals = new LinkedHashMap<>();
    private final Map<BlockPos, Circuit> circuits = new LinkedHashMap<>();
    private final Map<UUID, Selection> selections = new HashMap<>();
    private final Map<UUID, Work> workers = new HashMap<>();
    private final Map<UUID, Integer> radioCooldowns = new HashMap<>();
    private final Map<RadioKey, RadioSignal> signals = new LinkedHashMap<>();
    private final Map<UUID, Hud> sent = new HashMap<>();
    private final List<BlockPos> connector = new ArrayList<>();
    private static final class Grate {
        final BlockPos entry, exit;
        final double dx, dz;
        final java.util.Set<UUID> crossed = new java.util.HashSet<>();
        boolean open, spent;

        Grate(BlockPos entry, BlockPos exit) {
            this.entry = entry;
            this.exit = exit;
            double x = exit.m_123341_() - entry.m_123341_(), z = exit.m_123343_() - entry.m_123343_();
            double length = Math.max(1, Math.hypot(x, z));
            dx = x / length;
            dz = z / length;
        }

        double side(ServerPlayer player) {
            return (player.m_20185_() - entry.m_123341_() - .5) * dx
                    + (player.m_20189_() - entry.m_123343_() - .5) * dz;
        }
    }

    private final Map<BlockPos, Grate> grates = new LinkedHashMap<>();
    private String sectorName = SECTOR_NAME, isolationName = "Складской коридор";
    private ServerLevel level;
    private Lockdown.Round round;
    private ArenaLights.Area sector, whole, dark;
    private BlockPos isolation, panel;
    private boolean isolationClosed, isolationWasOpen;
    private Emergency emergency;
    private int warningAt = -1;
    private int starts = -1;
    private int ends;
    private int now;
    private int pace;
    private int nextToken;

    void start(ServerLevel level, Lockdown.Round round) {
        if (!supported(round.rules) || round.practice) return;
        this.level = level;
        this.round = round;
        this.pace = round.rules.pace();
        now = 0;
        starts = -1;
        var arena = round.arena;
        var wiring = FacilityWiring.get(level).circuits();
        if (AccessControl.get(level).isB01() && MapLayout.get(level).arena == null) {
            sector = new ArenaLights.Area(arena.at(SECTOR_MIN), arena.at(SECTOR_MAX), true);
            var bounds = ArenaSetup.get(level.m_7654_()).bounds(level);
            whole = new ArenaLights.Area(arena.at(bounds[0]), arena.at(bounds[1]), true);
            if (isDoor(level, arena.at(ISOLATION))) isolation = arena.at(ISOLATION);

            BlockPos local = arena.at(PANEL);
            BlockPos shortcut = arena.at(CONNECTOR);
            BlockPos generator = arena.at(GENERATOR);
            BlockPos lift = arena.at(LIFT);
            if (installTerminal(local, Direction.WEST)) {
                panel = local;
                if (wiring.stream().noneMatch(entry -> entry.panel().equals(PANEL))
                        && solidWall(shortcut) && validGenerator(generator) && liftAt(level, lift, arena) != null) {
                    connector.add(shortcut);
                    connector.add(shortcut.m_7494_());
                    for (BlockPos pos : connector) original.put(pos, level.m_8055_(pos));
                    circuits.put(local, new Circuit(generator, lift, shortcut));
                }
            }

            var opening = arena.at(GRATE);
            if (solidWall(opening)) {
                grates.put(opening, new Grate(opening, opening.m_7918_(1, 0, 0)));
                fixture(opening, block("iron_bars"));
            }
            terminal(arena.at(new BlockPos(53, 102, 50)), Direction.WEST, "Склады", generator, lift);
            terminal(arena.at(new BlockPos(111, 93, 44)), Direction.WEST, "Исследовательское крыло", generator, lift);
            terminal(arena.at(new BlockPos(164, 84, 139)), Direction.EAST, "Отгрузка",
                    arena.at(new BlockPos(90, 84, 48)), arena.at(new BlockPos(166, 82, 150)));
        }
        applyLayout(MapLayout.get(level), arena);
        if (arena == ArenaInstance.BASE) FacilityWiring.get(level).remember(level, original);
        fixtures.forEach((pos, state) -> level.m_7731_(pos, state, 3));
        fixtures.clear();
        for (var entry : wiring) {
            var device = arena.at(entry.panel());
            var generator = arena.at(entry.generator());
            var first = arena.at(entry.first());
            var second = arena.at(entry.second());
            if (!level.m_8055_(device).m_60795_() && validGenerator(generator)
                    && consumer(level, first, arena) != null && consumer(level, second, arena) != null) {
                circuits.put(device, new Circuit(generator, first, second));
            }
        }
        for (var circuit : circuits.values()) {
            for (var pos : circuit.consumers) {
                var state = level.m_8055_(pos);
                if (state.m_60734_() instanceof OpenableDoor door && !AccessControl.get(level).redstoneDoor(level, pos)) {
                    doorStates.put(pos, door.isOpen(state, level, pos));
                }
            }
        }
        warningAt = -1;
        if (whole != null && !eligible().isEmpty()) {
            int earliest = round.duration / 3;
            int latest = Math.min(round.duration * 2 / 3, round.duration - 105 * 20 * pace);
            if (latest >= earliest) warningAt = ThreadLocalRandom.current().nextInt(earliest, latest + 1);
        }
    }

    private List<Emergency> eligible() {
        var available = new ArrayList<Emergency>();
        if (isolation != null && isDoor(level, isolation)) available.add(Emergency.ISOLATION);
        if (sector != null && panel != null && !level.m_8055_(panel).m_60795_()) available.add(Emergency.SECTOR);
        if (terminals.keySet().stream().anyMatch(pos -> !level.m_8055_(pos).m_60795_())) available.add(Emergency.BLACKOUT);
        available.removeIf(event -> !round.modifiers.contains(event.modifier));
        return available;
    }

    private boolean solidWall(BlockPos block) {
        return solid(block) && solid(block.m_7494_())
                && clearSide(block.m_121945_(Direction.EAST)) && clearSide(block.m_121945_(Direction.WEST));
    }

    private boolean solid(BlockPos pos) {
        return level.m_7702_(pos) == null && level.m_8055_(pos).m_60783_(level, pos, Direction.UP);
    }

    private boolean clearSide(BlockPos pos) {
        return level.m_8055_(pos).m_60795_() && level.m_8055_(pos.m_7494_()).m_60795_() && solid(pos.m_7495_());
    }

    private boolean installTerminal(BlockPos pos, Direction facing) {
        if (!level.m_8055_(pos).m_60795_()) return false;
        BlockPos support = pos.m_121945_(facing.m_122424_());
        if (!level.m_8055_(support).m_60783_(level, support, facing)) return false;
        fixture(pos, Intercom.MICROPHONE.get().m_49966_().m_61124_(HorizontalDirectionalBlock.f_54117_, facing));
        return true;
    }

    private void terminal(BlockPos pos, Direction facing, String zone, BlockPos task, BlockPos exit) {
        if (installTerminal(pos, facing)) terminals.put(pos, new Terminal(zone, List.of(task), List.of(exit)));
    }

    private void applyLayout(MapLayout layout, ArenaInstance arena) {
        if (layout.arena == null) return;
        var black = layout.emergencies.getOrDefault("BLACKOUT", layout.arena);
        whole = area(arena, black);
        var sectorBox = layout.emergencies.get("SECTOR");
        if (sectorBox != null) {
            sector = area(arena, sectorBox);
            sectorName = zoneName(layout, sectorBox.min(), "Выбранный сектор");
        }
        var isolationBox = layout.emergencies.get("ISOLATION");
        if (isolationBox != null) isolationName = zoneName(layout, isolationBox.min(), "Коридор изоляции");

        layout.links.forEach((source, links) -> {
            if (!layout.arena.contains(source)) return;
            var at = arena.at(source);
            var targets = new java.util.EnumMap<MapLayout.LinkKind, List<BlockPos>>(MapLayout.LinkKind.class);
            for (var link : links) {
                try {
                    var kind = MapLayout.LinkKind.valueOf(link.kind());
                    targets.computeIfAbsent(kind, key -> new ArrayList<>()).add(arena.at(link.target()));
                } catch (IllegalArgumentException ignored) { }
            }
            var wire = targets.getOrDefault(MapLayout.LinkKind.POWER, List.of());
            if (wire.size() == 3 && validGenerator(wire.get(0)) && consumer(level, wire.get(1), arena) != null
                    && consumer(level, wire.get(2), arena) != null && !level.m_8055_(at).m_60795_()
                    && circuits.values().stream().noneMatch(circuit -> circuit.generator.equals(wire.get(0)))) {
                circuits.put(at, new Circuit(wire.get(0), wire.get(1), wire.get(2)));
            }
            var radio = targets.get(MapLayout.LinkKind.TERMINAL);
            if (radio != null && !level.m_8055_(at).m_60795_()) {
                var tasks = radio.stream().filter(this::isTask).toList();
                var exits = radio.stream().filter(p -> MapLayout.sourceExit(level, arena.original(p)) != null).toList();
                terminals.put(at, new Terminal(zoneName(layout, source, shortPos(source)), tasks, exits));
            }
            var bypass = targets.get(MapLayout.LinkKind.GRATE);
            if (bypass != null && !bypass.isEmpty() && !level.m_8055_(at).m_60795_()
                    && level.m_7702_(at) == null && !at.equals(bypass.get(0))) {
                original.putIfAbsent(at, level.m_8055_(at));
                grates.put(at, new Grate(at, bypass.get(0)));
            }
            for (var door : targets.getOrDefault(MapLayout.LinkKind.ISOLATION, List.of())) {
                if (isDoor(level, door) && (isolationBox == null || isolationBox.contains(arena.original(door)))) {
                    isolation = door;
                    break;
                }
            }
            if (sectorBox != null) {
                for (var candidate : targets.getOrDefault(MapLayout.LinkKind.SECTOR, List.of())) {
                    if (sector.contains(candidate) && !level.m_8055_(candidate).m_60795_()) {
                        panel = candidate;
                        break;
                    }
                }
            }
        });
    }

    private boolean isTask(BlockPos pos) {
        var state = level.m_8055_(pos);
        return validGenerator(pos) || state.m_60713_(StandardObjectives.PUMP.get()) || state.m_60713_(StandardObjectives.PANEL.get());
    }

    private static ArenaLights.Area area(ArenaInstance arena, MapLayout.Box box) {
        return new ArenaLights.Area(arena.at(box.min()), arena.at(box.max()), true);
    }

    private static String zoneName(MapLayout layout, BlockPos pos, String fallback) {
        return layout.zones.stream().filter(zone -> zone.boxes().stream().anyMatch(box -> box.contains(pos)))
                .map(MapLayout.Zone::name).findFirst().orElse(fallback);
    }

    private static String shortPos(BlockPos pos) {
        return pos.m_123341_() + "/" + pos.m_123342_() + "/" + pos.m_123343_();
    }

    private void fixture(BlockPos pos, BlockState state) {
        original.putIfAbsent(pos, level.m_8055_(pos));
        fixtures.put(pos, state);
    }

    static boolean reservedGenerator(ServerLevel level, BlockPos generator, BlockPos panel) {
        return AccessControl.get(level).isB01() && GENERATOR.equals(generator) && !PANEL.equals(panel);
    }

    static BlockPos consumer(ServerLevel level, BlockPos pos) { return consumer(level, pos, ArenaInstance.BASE); }

    private static BlockPos consumer(ServerLevel level, BlockPos pos, ArenaInstance arena) {
        if (liftAt(level, pos, arena) != null) return pos;
        return AccessControl.anchor(level.m_8055_(pos), pos);
    }

    static ExitSite liftAt(ServerLevel level, BlockPos pos, ArenaInstance arena) {
        for (var site : arena.exits(ArenaSetup.get(level.m_7654_()))) {
            if (ExitObjective.lift(site.kind()) && site.point().block().m_7495_().equals(pos)) return site;
        }
        return null;
    }

    private boolean validGenerator(BlockPos pos) {
        return pos.equals(GeneratorObjective.center(level, pos)) && GeneratorObjective.valid(level, pos);
    }

    private static boolean isDoor(ServerLevel level, BlockPos pos) {
        return level.m_8055_(pos).m_60734_() instanceof OpenableDoor;
    }

    private boolean powered(Circuit circuit) {
        return validGenerator(circuit.generator) && GeneratorObjective.running(level, circuit.generator)
                && grid(circuit.generator);
    }

    boolean grid(BlockPos pos) { return dark == null || !dark.contains(pos); }

    boolean liftPower(BlockPos pos) { return grid(pos) && consumerPower(pos); }

    private boolean consumerPower(BlockPos pos) {
        for (var entry : circuits.entrySet()) {
            var circuit = entry.getValue();
            if (circuit.consumers.contains(pos)) {
                return grid(entry.getKey()) && powered(circuit) && circuit.consumers.get(circuit.selection).equals(pos);
            }
        }
        return true;
    }

    boolean doorAllowed(BlockPos pos) {
        return !Objects.equals(pos, isolation) || !isolationClosed;
    }

    boolean doorPowered(BlockPos anchor) {
        return doorAllowed(anchor) && grid(anchor) && consumerPower(anchor);
    }

    private static boolean near(ServerPlayer player, BlockPos pos) {
        return player.m_20238_(Vec3.m_82512_(pos)) <= 16;
    }

    private boolean valid(ServerPlayer player, BlockPos pos) {
        return level != null && player.m_9236_() == level && Lockdown.round(player) == round
                && Lockdown.canWorkObjective(player) && near(player, pos);
    }

    boolean use(ServerPlayer player, BlockPos pos) {
        if (level == null || player.m_9236_() != level) return false;
        var circuit = circuits.get(pos);
        var grate = grates.get(pos);
        if (grate == null && !pos.equals(panel) && circuit == null && !terminals.containsKey(pos)) return false;
        if (!valid(player, pos)) return true;
        if (grate != null) {
            if (grate.spent) tell(player, "Заслонка закрыта до конца раунда.");
            else if (!grate.open && grate.side(player) < 0) {
                workers.putIfAbsent(player.m_20148_(), new Work(grate.entry, now + 30 * pace, -1, now));
            }
            return true;
        }
        if (pos.equals(panel) && emergency == Emergency.SECTOR && dark != null) {
            beginWork(player, pos, 3 * 20 * pace, -2);
            return true;
        }
        if (!grid(pos)) {
            tell(player, "Устройство обесточено.");
            return true;
        }
        int token = ++nextToken;
        selections.put(player.m_20148_(), new Selection(token, pos, now + 20 * 20));
        if (circuit == null && !terminals.containsKey(pos)) {
            tell(player, "Щиток аварийного восстановления питания.");
        } else if (circuit != null) {
            String current = powered(circuit) ? name(circuit.consumers.get(circuit.selection)) : "нет питания";
            var options = circuit.consumers.stream().map(p -> name(p) + " · " + effect(p)).toList();
            HealthSync.facilityMenu(player, new Menu(token, false, "Питание: " + current, options));
        } else {
            HealthSync.facilityMenu(player, new Menu(token, true, terminals.get(pos).zone(),
                    java.util.Arrays.stream(Signal.values()).map(signal -> signal.label).toList()));
        }
        return true;
    }

    private String name(BlockPos pos) {
        var site = liftAt(level, pos, round.arena);
        if (site != null) return ExitObjective.label(site.kind(), true);
        return connector.contains(pos) ? "Складская перемычка" : "Электродверь " + round.arena.original(pos).m_123341_()
                + "/" + pos.m_123342_() + "/" + pos.m_123343_();
    }

    private String effect(BlockPos pos) {
        return liftAt(level, pos, round.arena) != null ? "ремонт и вызов" : "открыть проход";
    }

    void input(ServerPlayer player, int action, String token) {
        UUID id = player.m_20148_();
        if (action == -2) {
            var work = workers.get(id);
            if (work != null && work.target == -1) workers.remove(id);
            return;
        }
        if (action == -1) {
            var work = workers.get(id);
            if (work != null && work.target == -1 && valid(player, work.pos)) work.held = now;
            return;
        }
        var selection = selections.remove(id);
        if (selection == null || !token.equals(Integer.toString(selection.token())) || now > selection.expires()
                || !valid(player, selection.pos()) || !grid(selection.pos())) return;
        BlockPos pos = selection.pos();
        var circuit = circuits.get(pos);
        if (circuit != null) {
            if (action < 0 || action > 1 || action == circuit.selection) return;
            if (now < circuit.lockedUntil) tell(player, "Щиток заблокирован · " + seconds(circuit.lockedUntil - now) + " с");
            else if (!powered(circuit)) tell(player, "Запустите привязанный генератор.");
            else if (circuit.worker != null) tell(player, "Щиток уже переключают.");
            else if (beginWork(player, pos, 60 * pace, action)) circuit.worker = id;
        } else if (action >= 0 && action < Signal.values().length && terminals.containsKey(pos)) {
            signal(player, pos, terminals.get(pos), Signal.values()[action]);
        }
    }

    private boolean beginWork(ServerPlayer player, BlockPos pos, int length, int target) {
        return workers.putIfAbsent(player.m_20148_(), new Work(pos, now + length, target, now)) == null;
    }

    private void signal(ServerPlayer player, BlockPos pos, Terminal terminal, Signal signal) {
        UUID id = player.m_20148_();
        int remaining = radioCooldowns.getOrDefault(id, 0) - now;
        if (remaining > 0) {
            tell(player, "Связь · откат " + seconds(remaining) + " с");
            return;
        }
        var task = closest(pos, terminal.tasks().stream().filter(this::isTask).toList());
        var exit = closest(pos, terminal.exits().stream().filter(p -> round.exits.signalReady(player, p, round, now)).toList());
        if (signal == Signal.TASK && task == null) {
            tell(player, "К терминалу не привязана действующая задача.");
            return;
        }
        if (signal == Signal.EXIT && exit == null) {
            tell(player, "Привязанный выход пока недоступен.");
            return;
        }
        BlockPos target = switch (signal) {
            case HUNTER, MEDIC -> pos;
            case TASK -> task;
            case EXIT -> exit.m_7494_();
        };
        String label = signal.label + (signal == Signal.MEDIC ? " · " + player.m_7755_().getString() : "");
        signals.put(new RadioKey(terminal.zone(), signal), new RadioSignal(new Marker(target, label), now + 8 * 20 * pace));
        radioCooldowns.put(id, now + 15 * 20);
        sound(pos, "block.note_block.hat", .75f);
    }

    private static BlockPos closest(BlockPos origin, List<BlockPos> targets) {
        return targets.stream().min(java.util.Comparator.comparingDouble(pos ->
                Vec3.m_82512_(pos).m_82557_(Vec3.m_82512_(origin)))).orElse(null);
    }

    void tick(int elapsed) {
        if (level == null) return;
        now = elapsed;
        tickEmergency();
        tickWork();
        if (now % 4 == 0) {
            tickCircuitDoors();
            sync();
        }
        grates.values().forEach(this::tickGrate);
    }

    private void tickEmergency() {
        if (now == warningAt) {
            var available = eligible();
            if (!available.isEmpty()) {
                emergency = available.get(ThreadLocalRandom.current().nextInt(available.size()));
                starts = now + 30 * 20 * pace;
                ends = starts + emergency.seconds * 20 * pace;
            }
        }
        if (emergency == null) return;
        int warning = starts - 30 * 20 * pace;
        if (now == warning) announce(emergency.label + " · " + zone() + " · через " + seconds(starts - now) + " с");
        if (now >= warning && now < starts && emergency == Emergency.ISOLATION && now % 10 == 0) {
            particles(ALERT, isolation.m_7494_(), 5);
        }
        if (now == starts) {
            announce(emergency.label + " · " + zone());
            if (emergency != Emergency.ISOLATION) {
                dark = emergency == Emergency.SECTOR ? sector : whole;
                lighting(dark, true);
            }
        }
        if (now >= starts && now < ends) {
            if (emergency == Emergency.ISOLATION && !isolationClosed) {
                var state = level.m_8055_(isolation);
                if (state.m_60734_() instanceof OpenableDoor door && clearDoor(isolation)) {
                    isolationWasOpen = door.isOpen(state, level, isolation);
                    isolationClosed = AccessControl.setDoor(level, isolation, false);
                }
            }
            if (emergency == Emergency.BLACKOUT && now % 10 == 0) {
                for (BlockPos guide : GUIDES) particles(GUIDE, round.arena.at(guide), 2);
            }
        }
        if (now >= ends) endEmergency();
    }

    private void endEmergency() {
        if (isolationClosed && isolationWasOpen && !AccessControl.get(level).redstoneDoor(level, isolation)) {
            AccessControl.setDoor(level, isolation, true);
        }
        isolationClosed = false;
        if (dark != null) lighting(dark, false);
        dark = null;
        emergency = null;
    }

    private String zone() {
        return switch (emergency) {
            case ISOLATION -> isolationName;
            case SECTOR -> sectorName;
            case BLACKOUT -> "Весь комплекс";
        };
    }

    private void lighting(ArenaLights.Area area, boolean off) {
        var change = new ArenaLights.Change(area, off);
        ArenaLights.apply(level, change);
        for (var player : Lockdown.online(level.m_7654_())) HealthSync.lighting(player, change);
    }

    private void announce(String announcement) {
        for (var player : Lockdown.online(level.m_7654_())) {
            if (Lockdown.round(player) == round && Lockdown.active(round, player.m_20148_())) {
                HealthSync.facilityAnnouncement(player, "Интерком · " + announcement);
            }
        }
    }

    private void tickWork() {
        var iterator = workers.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var player = Lockdown.find(level.m_7654_(), entry.getKey());
            var work = entry.getValue();
            var circuit = circuits.get(work.pos);
            var grate = grates.get(work.pos);
            boolean usable = player != null && valid(player, work.pos) && switch (work.target) {
                case -1 -> grate != null && !grate.open && now - work.held <= 12 && grate.side(player) < 0;
                case -2 -> emergency == Emergency.SECTOR && dark != null;
                default -> circuit != null && powered(circuit) && grid(work.pos);
            };
            if (usable && now < work.ends) continue;
            iterator.remove();
            if (work.target >= 0 && circuit != null) circuit.worker = null;
            if (!usable) continue;
            switch (work.target) {
                case -1 -> {
                    level.m_7731_(grate.entry, Blocks.f_50016_.m_49966_(), 3);
                    grate.open = true;
                    sound(grate.entry, "block.metal.break", 1.5f);
                }
                case -2 -> {
                    endEmergency();
                    announce("Питание сектора восстановлено");
                }
                default -> {
                    circuit.selection = work.target;
                    circuit.lockedUntil = now + 30 * 20;
                    tickCircuitDoors();
                    tell(player, "Питание направлено: " + name(circuit.consumers.get(circuit.selection)));
                }
            }
        }
    }

    private void tickGrate(Grate grate) {
        if (!grate.open) return;
        AABB passage = new AABB(grate.entry);
        var occupants = level.m_6443_(LivingEntity.class, passage, LivingEntity::m_6084_);
        if (!grate.spent) {
            for (var entity : occupants) {
                if (entity instanceof ServerPlayer player && Lockdown.round(player) == round
                        && Lockdown.canWorkObjective(player) && Lockdown.crawling(player) && grate.side(player) < 0) {
                    grate.crossed.add(player.m_20148_());
                }
            }
            for (UUID id : List.copyOf(grate.crossed)) {
                var player = Lockdown.find(level.m_7654_(), id);
                if (player == null || !Lockdown.canWorkObjective(player) || grate.side(player) < -1.5) grate.crossed.remove(id);
                else if (grate.side(player) > .65 && near(player, grate.exit) && !occupants.contains(player)) grate.spent = true;
            }
        }
        if (grate.spent && occupants.isEmpty()) {
            level.m_7731_(grate.entry, block("iron_block"), 3);
            grate.open = false;
            grate.crossed.clear();
            sound(grate.entry, "block.iron_trapdoor.close", .8f);
        }
    }

    private static BlockState block(String id) {
        return Objects.requireNonNull(ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", id))).m_49966_();
    }

    private boolean clearDoor(BlockPos pos) {
        var state = level.m_8055_(pos);
        if (!(state.m_60734_() instanceof AbstractLargeLabDoor)) {
            return level.m_6443_(LivingEntity.class, new AABB(pos).m_82377_(0, 1, 0), LivingEntity::m_6084_).isEmpty();
        }
        Direction facing = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
        for (var section : NineSection.values()) {
            BlockPos part = NineSection.CENTER.getRelative(pos, facing, section);
            if (!level.m_6443_(LivingEntity.class, new AABB(part), LivingEntity::m_6084_).isEmpty()) return false;
        }
        return true;
    }

    private void tickCircuitDoors() {
        for (var entry : circuits.entrySet()) {
            for (var door : entry.getValue().consumers) {
                if (!grid(entry.getKey()) || !grid(door)) continue;
                boolean open = doorPowered(door);
                if (connector.contains(door)) {
                    if (open || level.m_6443_(LivingEntity.class, new AABB(door).m_82377_(0, 1, 0), LivingEntity::m_6084_).isEmpty()) {
                        for (var pos : connector) {
                            var state = open ? Blocks.f_50016_.m_49966_() : original.get(pos);
                            if (level.m_8055_(pos) != state) level.m_7731_(pos, state, 3);
                        }
                    }
                } else if (isDoor(level, door) && !AccessControl.get(level).redstoneDoor(level, door)
                        && (open || clearDoor(door))) {
                    AccessControl.setDoor(level, door, open);
                }
            }
        }
    }

    private void sync() {
        signals.values().removeIf(signal -> signal.expires() <= now);
        String event = emergency == null || now < starts - 30 * 20 * pace ? ""
                : emergency.label + " · " + zone() + " · " + (now < starts ? "через " : "ещё ")
                        + seconds((now < starts ? starts : ends) - now) + " с";
        sent.keySet().removeIf(id -> Lockdown.find(level.m_7654_(), id) == null);
        var markers = signals.values().stream().map(RadioSignal::marker).limit(16).toList();
        for (var player : Lockdown.online(level.m_7654_())) {
            if (Lockdown.round(player) != round) continue;
            UUID id = player.m_20148_();
            boolean active = Lockdown.active(round, id);
            var work = workers.get(id);
            String progress = work == null ? "" : (work.target == -1 ? "Снять решётку" : "Переключение питания")
                    + " · " + seconds(work.ends - now) + " с";
            var hud = active ? new Hud(event, progress, !round.roles.get(id).hunter ? markers : List.of()) : Hud.EMPTY;
            if (!hud.equals(sent.getOrDefault(id, Hud.EMPTY))) {
                sent.put(id, hud);
                HealthSync.facilityHud(player, hud);
            }
        }
    }

    void stop() {
        if (level == null) return;
        endEmergency();
        for (var player : Lockdown.online(level.m_7654_())) {
            if (Lockdown.round(player) == round) HealthSync.facilityHud(player, Hud.EMPTY);
        }
        doorStates.forEach((pos, open) -> AccessControl.setDoor(level, pos, open));
        doorStates.clear();
        original.forEach((pos, state) -> level.m_7731_(pos, state, 3));
        if (round.arena == ArenaInstance.BASE) FacilityWiring.get(level).clearTemporary();
        original.clear();
        circuits.clear();
        terminals.clear();
        selections.clear();
        workers.clear();
        signals.clear();
        radioCooldowns.clear();
        sent.clear();
        connector.clear();
        grates.clear();
        isolation = panel = null;
        whole = sector = null;
        sectorName = SECTOR_NAME;
        isolationName = "Складской коридор";
        level = null;
        round = null;
    }

    private void particles(DustParticleOptions dust, BlockPos pos, int count) {
        level.m_8767_(dust, pos.m_123341_() + .5, pos.m_123342_() + .05, pos.m_123343_() + .5,
                count, .27, .03, .27, 0);
    }

    private void sound(BlockPos pos, String id, float volume) {
        var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("minecraft", id));
        if (sound != null) level.m_5594_(null, pos, sound, SoundSource.BLOCKS, volume, 1);
    }

    private static int seconds(int ticks) { return (ticks + 19) / 20; }
    private static void tell(ServerPlayer player, String text) { player.m_5661_(Component.m_237113_(text), true); }
}
