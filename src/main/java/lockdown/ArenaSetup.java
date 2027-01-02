package lockdown;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

final class ArenaSetup extends SavedData {
    private long[] oldMedics = new long[0];
    private long[] oldScanners = new long[0];
    private boolean training;
    private boolean newTrainingLayout;
    private boolean standardInstalled;
    private Point infectionSpawn;
    private static final int MAX_POINTS = 32;
    static final int PLAYERS_PER_SPAWN = 3;
    static final double EXIT_RADIUS = 1.5;
    static final double WIDE_EXIT_RADIUS = 4;
    private final List<Point> survivors = new ArrayList<>();
    private final List<Point> hunters = new ArrayList<>();
    private Point lobby;
    private final List<ExitSite> exits = new ArrayList<>();
    private boolean exitsInstalled;
    private boolean legacyTrainingExitsChecked;
    private boolean b01Crates;

    private ArenaSetup() {}

    ArenaSetup(CompoundTag tag) {
        b01Crates = tag.m_128471_("B01Crates");
        training = tag.m_128471_("Training");
        newTrainingLayout = tag.m_128471_("NewTrainingLayout");
        standardInstalled = tag.m_128471_("StandardInstalled");
        if (tag.m_128441_("InfectionSpawn")) infectionSpawn = Point.read(tag.m_128469_("InfectionSpawn"));
        exitsInstalled = tag.m_128471_("ExitsInstalled");
        legacyTrainingExitsChecked = tag.m_128471_("LegacyTrainingExitsChecked");
        oldMedics = tag.m_128467_("MEDIC");
        oldScanners = tag.m_128467_("SCANNER");
        readSpawns(tag, "Survivor", "SurvivorSpawns", survivors);
        readSpawns(tag, "Hunter", "HunterSpawns", hunters);
        if (tag.m_128441_("Lobby")) lobby = Point.read(tag.m_128469_("Lobby"));
        ListTag list = tag.m_128437_("Exits", 10);
        for (int i = 0; i < list.size(); i++) {
            var entry = list.m_128728_(i);
            double radius = entry.m_128459_("Radius") == WIDE_EXIT_RADIUS ? WIDE_EXIT_RADIUS : EXIT_RADIUS;
            var kind = ExitSite.Kind.read(entry.m_128461_("Kind"));
            exits.add(new ExitSite(Point.read(entry), kind == ExitSite.Kind.PLAIN ? radius : 2, kind));
        }
    }

    private static void readSpawns(CompoundTag tag, String legacy, String key, List<Point> points) {
        if (tag.m_128425_(key, 9)) {
            var list = tag.m_128437_(key, 10);
            for (int i = 0; i < Math.min(list.size(), MAX_POINTS); i++) points.add(Point.read(list.m_128728_(i)));
        } else if (tag.m_128425_(legacy, 10)) {
            points.add(Point.read(tag.m_128469_(legacy)));
        }
    }

    void transform(MapLayout.Box box, java.util.function.UnaryOperator<BlockPos> point,
                   boolean copy, boolean rotate, boolean mirror) {
        MapTransform.transformPoints(survivors, box, point, copy, rotate, mirror);
        MapTransform.transformPoints(hunters, box, point, copy, rotate, mirror);
        int count = exits.size();
        for (int i = 0; i < count; i++) {
            var exit = exits.get(i);
            var next = MapTransform.transformPoint(exit.point(), box, point, rotate, mirror);
            if (next.equals(exit.point())) continue;
            var moved = new ExitSite(next, exit.radius(), exit.kind());
            if (copy) exits.add(moved); else exits.set(i, moved);
        }
        if (!copy) {
            lobby = MapTransform.transformPoint(lobby, box, point, rotate, mirror);
            infectionSpawn = MapTransform.transformPoint(infectionSpawn, box, point, rotate, mirror);
        }
        m_77762_();
    }

    private static ListTag writeSpawns(List<Point> points) {
        var list = new ListTag();
        for (Point point : points) list.add(point.write());
        return list;
    }

    static ArenaSetup get(MinecraftServer server) {
        return server.m_129783_().m_8895_().m_164861_(ArenaSetup::new, ArenaSetup::new, "lockdown_arena");
    }

    @Override
    public CompoundTag m_7176_(CompoundTag tag) {
        tag.m_128379_("B01Crates", b01Crates);
        tag.m_128379_("Training", training);
        tag.m_128379_("NewTrainingLayout", newTrainingLayout);
        tag.m_128379_("StandardInstalled", standardInstalled);
        if (infectionSpawn != null) tag.m_128365_("InfectionSpawn", infectionSpawn.write());
        tag.m_128379_("ExitsInstalled", exitsInstalled);
        tag.m_128379_("LegacyTrainingExitsChecked", legacyTrainingExitsChecked);
        if (oldMedics.length > 0) tag.m_128388_("MEDIC", oldMedics);
        if (oldScanners.length > 0) tag.m_128388_("SCANNER", oldScanners);
        tag.m_128365_("SurvivorSpawns", writeSpawns(survivors));
        tag.m_128365_("HunterSpawns", writeSpawns(hunters));
        if (lobby != null) tag.m_128365_("Lobby", lobby.write());
        ListTag list = new ListTag();
        for (var exit : exits) {
            var entry = exit.point().write();
            entry.m_128347_("Radius", exit.radius());
            entry.m_128359_("Kind", exit.kind().name());
            list.add(entry);
        }
        tag.m_128365_("Exits", list);
        return tag;
    }

    boolean training() {
        return training;
    }

    boolean newTrainingLayout() {
        return newTrainingLayout;
    }

    void configureTraining(ServerLevel level) {
        training = true;
        newTrainingLayout = true;
        var dimension = level.m_46472_().m_135782_();
        lobby = new Point(dimension, 6.5, 65, -9.5, 0, 0);
        survivors.add(new Point(dimension, 32.5, 65, 22.5, 0, 0));
        survivors.add(new Point(dimension, 40.5, 65, 22.5, 0, 0));
        survivors.add(new Point(dimension, 36.5, 65, 32.5, 180, 0));
        hunters.add(new Point(dimension, 60.5, 65, 23.5, 90, 0));
        hunters.add(new Point(dimension, 60.5, 65, 29.5, 90, 0));
        infectionSpawn = new Point(dimension, 36.5, 65, 26.5, 0, 0);
        placeExit(level, new Point(dimension, 36.5, 65, 3.5, 180, 0), ExitSite.Kind.GATE);
        placeExit(level, new Point(dimension, 11.5, 65, 48.5, 180, 0), ExitSite.Kind.DECON);
        placeExit(level, new Point(dimension, 4.5, 65, 26.5, -90, 0), ExitSite.Kind.CARGO);
        placeExit(level, new Point(dimension, 66.5, 65, 45.5, 90, 0), ExitSite.Kind.EMERGENCY);
        placeExit(level, new Point(dimension, 68.5, 65, 26.5, 90, 0), ExitSite.Kind.RUPTURE);
        if (exits.size() != 5) throw new IllegalStateException("Не удалось разместить выходы полигона");
        level.m_7731_(new BlockPos(68, 64, 26), StandardObjectives.FISSURE.get().m_49966_(), 3);
        exitsInstalled = true;
        standardInstalled = true;
        m_77762_();
    }

    void installTrainingExits(ServerLevel level) {
        if (!training) return;
        if (exitsInstalled) {
            removeLegacyTrainingExits();
            return;
        }
        var dimension = level.m_46472_().m_135782_();
        placeExit(level, new Point(dimension, 29.5, 65, 2.5, 180, 0), ExitSite.Kind.GATE);
        placeExit(level, new Point(dimension, 29.5, 65, 37.5, 0, 0), ExitSite.Kind.DECON);
        placeExit(level, new Point(dimension, 5.5, 65, 35.5, 0, 0), ExitSite.Kind.CARGO);
        placeExit(level, new Point(dimension, 53.5, 65, 35.5, 0, 0), ExitSite.Kind.EMERGENCY);
        exitsInstalled = true;
        removeLegacyTrainingExits();
        m_77762_();
    }

    private void removeLegacyTrainingExits() {
        if (legacyTrainingExitsChecked) return;
        var kinds = java.util.EnumSet.noneOf(ExitSite.Kind.class);
        for (var site : exits) kinds.add(site.kind());
        if (kinds.containsAll(java.util.EnumSet.of(ExitSite.Kind.GATE, ExitSite.Kind.DECON,
                ExitSite.Kind.CARGO, ExitSite.Kind.EMERGENCY))) {
            exits.removeIf(site -> site.kind() == ExitSite.Kind.PLAIN);
            legacyTrainingExitsChecked = true;
            m_77762_();
        }
    }

    void installInfectionTraining(ServerLevel level) {
        if (!training || infectionSpawn != null) return;
        infectionSpawn = TrainingMap.installInfectionRange(level);
        if (infectionSpawn != null) m_77762_();
    }

    Point infectionSpawn() {
        return infectionSpawn;
    }

    void installStandardTraining(ServerLevel level) {
        if (!training || standardInstalled) return;
        TrainingMap.installStandardFixtures(level);
        var dimension = level.m_46472_().m_135782_();
        var point = new Point(dimension, 55.5, 65, 20.5, 0, 0);
        placeExit(level, point, ExitSite.Kind.RUPTURE);
        if (exits.stream().anyMatch(exit -> exit.kind() == ExitSite.Kind.RUPTURE && exit.point().sameBlock(point))) {
            level.m_7731_(new BlockPos(55, 64, 20), StandardObjectives.FISSURE.get().m_49966_(), 3);
        }
        standardInstalled = true;
        m_77762_();
    }

    BlockPos[] bounds(ServerLevel level) {
        var mapped = MapLayout.get(level).arena;
        if (mapped != null) return mapped.limits();
        if (newTrainingLayout) return new BlockPos[]{new BlockPos(0, 64, 0), TrainingMap.MAX};
        if (training) return new BlockPos[]{new BlockPos(0, 64, 0), new BlockPos(58, 70, 40)};
        if (AccessControl.get(level).isB01()) return new BlockPos[]{new BlockPos(0, 60, 0), new BlockPos(220, 110, 150)};
        if (TestArena.get(level.m_7654_()).ready() && survivors.isEmpty()) {
            return new BlockPos[]{new BlockPos(256, 100, 28), new BlockPos(292, 105, 76)};
        }
        var positions = new ArrayList<BlockPos>();
        survivors.forEach(p -> positions.add(p.block()));
        hunters.forEach(p -> positions.add(p.block()));
        exits.forEach(site -> positions.add(site.point().block()));
        positions.addAll(VentNetwork.get(level).positions());
        for (var circuit : FacilityWiring.get(level).circuits()) {
            positions.addAll(List.of(circuit.panel(), circuit.generator(), circuit.first(), circuit.second()));
        }
        if (positions.isEmpty()) return new BlockPos[]{BlockPos.f_121853_, BlockPos.f_121853_};
        int minX = Integer.MAX_VALUE, minY = minX, minZ = minX;
        int maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;
        for (var pos : positions) {
            minX = Math.min(minX, pos.m_123341_());
            minY = Math.min(minY, pos.m_123342_());
            minZ = Math.min(minZ, pos.m_123343_());
            maxX = Math.max(maxX, pos.m_123341_());
            maxY = Math.max(maxY, pos.m_123342_());
            maxZ = Math.max(maxZ, pos.m_123343_());
        }
        return new BlockPos[]{new BlockPos(minX - 16, minY - 8, minZ - 16),
                new BlockPos(maxX + 16, maxY + 12, maxZ + 16)};
    }

    void installB01ServiceLift(ServerLevel level) {
        if (!AccessControl.get(level).isB01() || MapLayout.get(level).arena != null) return;
        if (!b01Crates) {
            for (var pos : List.of(new BlockPos(52, 101, 47), new BlockPos(101, 92, 44),
                    new BlockPos(164, 83, 140), new BlockPos(20, 92, 49), new BlockPos(148, 74, 45),
                    new BlockPos(21, 74, 130))) {
                if (level.m_8055_(pos).m_60795_() && level.m_8055_(pos.m_7495_()).m_60783_(level, pos.m_7495_(), net.minecraft.core.Direction.UP)) {
                    level.m_7731_(pos, StandardObjectives.BOX.get().m_49966_(), 3);
                }
            }
            b01Crates = true;
            m_77762_();
        }
        if (exits.stream().anyMatch(site -> ExitObjective.lift(site.kind()))) return;
        for (int i = 0; i < exits.size(); i++) {
            var site = exits.get(i);
            if (site.kind() == ExitSite.Kind.PLAIN && site.point().block().m_7495_().equals(FacilitySystems.LIFT)
                    && exits.stream().filter(exit -> exit.kind() == ExitSite.Kind.PLAIN).count() > 1) {
                exits.set(i, new ExitSite(site.point(), 2, ExitSite.Kind.CARGO));
                m_77762_();
                return;
            }
        }
    }

    Point lobbyPoint() { return lobby; }
    boolean hasSpawn(BlockPos pos, boolean hunter) { return teamSpawns(hunter).stream().anyMatch(point -> point.block().equals(pos)); }

    boolean editPoint(Point point, String kind, boolean remove) {
        var tool = switch (kind) {
            case "Выжившие" -> MapTools.Tool.SURVIVOR;
            case "Охотники" -> MapTools.Tool.HUNTER;
            case "Спавн лобби" -> MapTools.Tool.LOBBY;
            default -> null;
        };
        if (tool == null) return false;
        if (remove) removePoint(tool, point);
        else markPoint(tool, point, false);
        return true;
    }

    boolean editExit(BlockPos pos, double radius, boolean remove) {
        for (int i = 0; i < exits.size(); i++) {
            var exit = exits.get(i);
            if (!exit.point().block().equals(pos)) continue;
            if (remove) exits.remove(i);
            else exits.set(i, new ExitSite(exit.point(), radius, exit.kind()));
            m_77762_();
            return true;
        }
        return false;
    }

    List<ExitSite> exits() {
        return List.copyOf(exits);
    }

    String placeExit(ServerLevel level, Point point, ExitSite.Kind kind) {
        var existing = exits.stream().filter(exit -> exit.point().sameBlock(point)).findFirst().orElse(null);
        if (existing != null && existing.kind() != ExitSite.Kind.PLAIN) return "Здесь уже есть выход.";
        if (existing == null && exits.size() >= MAX_POINTS) return "Лимит выходов: " + MAX_POINTS + ".";
        var site = new ExitSite(point, 2, kind);
        if (!FloorLootSpawns.hasSpace(level, BlockPos.m_274561_(point.x(), point.y(), point.z()))) {
            return "Для зоны нужен свободный блок над твёрдым полом.";
        }
        exits.remove(existing);
        exits.add(site);
        m_77762_();
        return kind.label + " · " + summary();
    }

    String markPoint(MapTools.Tool tool, Point point, boolean remove) {
        if (remove) return removePoint(tool, point) ? "Точка удалена · " + summary() : "Здесь нет такой точки.";
        return switch (tool) {
            case LOBBY -> {
                lobby = point;
                m_77762_();
                yield summary();
            }
            case SURVIVOR, HUNTER -> changeSpawn(point, tool == MapTools.Tool.HUNTER);
            case EXIT, EXIT_WIDE -> changeExit(point, tool == MapTools.Tool.EXIT_WIDE ? WIDE_EXIT_RADIUS : EXIT_RADIUS);
            default -> throw new IllegalArgumentException(tool.name());
        };
    }

    boolean removePoint(MapTools.Tool tool, Point point) {
        boolean removed = switch (tool) {
            case LOBBY -> {
                if (lobby == null || !lobby.sameBlock(point)) yield false;
                lobby = null;
                yield true;
            }
            case SURVIVOR, HUNTER -> teamSpawns(tool == MapTools.Tool.HUNTER).removeIf(point::sameBlock);
            case EXIT, EXIT_WIDE -> exits.removeIf(exit -> exit.point().sameBlock(point));
            default -> false;
        };
        if (removed) m_77762_();
        return removed;
    }

    private String changeSpawn(Point point, boolean hunter) {
        List<Point> points = teamSpawns(hunter);
        int index = indexOf(points, point);
        if (index >= 0) {
            points.set(index, point);
        } else if (points.size() < MAX_POINTS) {
            points.add(point);
        } else {
            return "Лимит точек появления для стороны: " + MAX_POINTS + ".";
        }
        m_77762_();
        return summary();
    }

    private static int indexOf(List<Point> points, Point target) {
        for (int i = 0; i < points.size(); i++) if (points.get(i).sameBlock(target)) return i;
        return -1;
    }

    private String changeExit(Point point, double radius) {
        for (int i = 0; i < exits.size(); i++) {
            if (!exits.get(i).point().sameBlock(point)) continue;
            if (exits.get(i).kind() != ExitSite.Kind.PLAIN) return "Сначала удалите существующий выход.";
            exits.set(i, new ExitSite(point, radius, ExitSite.Kind.PLAIN));
            m_77762_();
            return summary();
        }
        if (exits.size() >= MAX_POINTS) return "Лимит выходов: " + MAX_POINTS + ".";
        exits.add(new ExitSite(point, radius, ExitSite.Kind.PLAIN));
        m_77762_();
        return summary();
    }

    void removeLegacyStations(ServerLevel level) {
        if (oldMedics.length == 0 && oldScanners.length == 0) return;
        removeMarkedBlocks(level, oldMedics, "emerald_block");
        removeMarkedBlocks(level, oldScanners, "lodestone");
        oldMedics = new long[0];
        oldScanners = new long[0];
        m_77762_();
    }

    private static void removeMarkedBlocks(ServerLevel level, long[] positions, String block) {
        var expected = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", block));
        for (long packed : positions) {
            BlockPos position = BlockPos.m_122022_(packed);
            if (level.m_8055_(position).m_60713_(expected)) level.m_7471_(position, false);
        }
    }

    String summary() {
        return "Лобби " + (lobby == null ? "—" : "✓") + " · Выжившие " + survivors.size()
                + " · Охотники " + hunters.size() + " · Выходы " + exits.size();
    }

    String addSpawn(ServerPlayer player, boolean hunterTeam) {
        return changeSpawn(Point.at(player), hunterTeam);
    }

    boolean addExit(ServerPlayer player) {
        Point point = Point.at(player);
        if (exits.size() >= MAX_POINTS || exits.stream().anyMatch(exit -> exit.point().sameBlock(point))) return false;
        changeExit(point, EXIT_RADIUS);
        return true;
    }

    void clearExits() {
        exits.clear();
        m_77762_();
    }

    boolean complete(MinecraftServer server) {
        return survivors.stream().anyMatch(point -> point.level(server) != null)
                && hunters.stream().anyMatch(point -> point.level(server) != null)
                && exits.stream().anyMatch(exit -> exit.point().level(server) != null);
    }

    private List<Point> teamSpawns(boolean hunter) {
        return hunter ? hunters : survivors;
    }

    List<Point> shuffledSpawns(boolean hunter) {
        var points = new ArrayList<>(teamSpawns(hunter));
        Collections.shuffle(points);
        return points;
    }

    static Point chooseSpawn(List<Point> points, Map<Point, Integer> occupancy, Function<Point, Point> findFree) {
        for (int count = 0; count < PLAYERS_PER_SPAWN; count++) {
            for (Point point : points) {
                if (occupancy.getOrDefault(point, 0) != count) continue;
                Point safe = findFree.apply(point);
                if (safe == null) continue;
                occupancy.put(point, count + 1);
                return safe;
            }
        }
        return null;
    }

    Point spawn(boolean hunterTeam) {
        var points = teamSpawns(hunterTeam);
        return points.isEmpty() ? null : points.get(0);
    }

    Point lobby() {
        return lobby;
    }

    List<String> pointList() {
        var lines = new ArrayList<String>();
        if (lobby != null) lines.add("Лобби · " + lobby.coordinates());
        for (int i = 0; i < survivors.size(); i++) lines.add("Выжившие " + (i + 1) + " · " + survivors.get(i).coordinates());
        for (int i = 0; i < hunters.size(); i++) lines.add("Охотники " + (i + 1) + " · " + hunters.get(i).coordinates());
        for (int i = 0; i < exits.size(); i++) {
            ExitSite exit = exits.get(i);
            lines.add(exit.kind().label + " " + (i + 1) + " · " + exit.point().coordinates() + " · радиус " + exit.radius());
        }
        return lines;
    }

    void preview(ServerPlayer player, ServerLevel level, MapTools.Tool filter) {
        if (filter == null && lobby != null) previewPoint(player, level, lobby, MapTools.LOBBY_MARKER, 0);
        if (filter == null || filter == MapTools.Tool.SURVIVOR) {
            for (Point point : survivors) previewPoint(player, level, point, MapTools.SURVIVOR_MARKER, 0);
        }
        if (filter == null || filter == MapTools.Tool.HUNTER) {
            for (Point point : hunters) previewPoint(player, level, point, MapTools.HUNTER_MARKER, 0);
        }
        if (filter == null || filter == MapTools.Tool.EXIT) {
            for (ExitSite exit : exits) previewPoint(player, level, exit.point(), MapTools.EXIT_MARKER, exit.radius());
        }
    }

    private static void previewPoint(ServerPlayer player, ServerLevel level, Point point,
            net.minecraft.core.particles.DustParticleOptions particle, double radius) {
        if (!point.dimension.equals(level.m_46472_().m_135782_())
                || player.m_20275_(point.x, point.y, point.z) > 32 * 32) return;
        for (int i = 0; i < 4; i++) {
            level.m_8624_(player, particle, false, point.x, point.y + 0.1 + i * 0.45, point.z, 1, 0, 0, 0, 0);
        }
        if (radius == 0) return;
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI / 8;
            level.m_8624_(player, particle, false, point.x + Math.cos(angle) * radius,
                    point.y + 0.12, point.z + Math.sin(angle) * radius, 1, 0, 0, 0, 0);
        }
    }

    record Point(ResourceLocation dimension, double x, double y, double z, float yaw, float pitch) {
        static Point at(ServerPlayer player) {
            return new Point(player.m_9236_().m_46472_().m_135782_(), player.m_20185_(), player.m_20186_(),
                    player.m_20189_(), player.m_146908_(), player.m_146909_());
        }

        static Point read(CompoundTag tag) {
            return new Point(new ResourceLocation(tag.m_128461_("Dimension")), tag.m_128459_("X"),
                    tag.m_128459_("Y"), tag.m_128459_("Z"), tag.m_128457_("Yaw"), tag.m_128457_("Pitch"));
        }

        CompoundTag write() {
            CompoundTag tag = new CompoundTag();
            tag.m_128359_("Dimension", dimension.toString());
            tag.m_128347_("X", x);
            tag.m_128347_("Y", y);
            tag.m_128347_("Z", z);
            tag.m_128350_("Yaw", yaw);
            tag.m_128350_("Pitch", pitch);
            return tag;
        }

        ServerLevel level(MinecraftServer server) {
            return server.m_129880_(ResourceKey.m_135785_(Registries.f_256858_, dimension));
        }

        Point safeFor(ServerPlayer player) {
            return safeFor(player, point -> true);
        }

        Point safeFor(ServerPlayer player, Predicate<Point> allowed) {
            ServerLevel level = level(player.m_20194_());
            if (level == null) return null;
            int[] heights = {0, 1, -1, 2, -2};
            for (int dy : heights) {
                for (int radius = 0; radius <= 2; radius++) {
                    for (int dx = -radius; dx <= radius; dx++) {
                        for (int dz = -radius; dz <= radius; dz++) {
                            if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                            Point candidate = new Point(dimension, x + dx, y + dy, z + dz, yaw, pitch);
                            if (allowed.test(candidate) && candidate.isSafe(player, level)) return candidate;
                        }
                    }
                }
            }
            return null;
        }

        boolean isSafe(ServerPlayer player, ServerLevel level) {
            BlockPos feet = BlockPos.m_274561_(x, y, z);
            if (y <= level.m_141937_() || y + player.m_20206_() >= level.m_151558_()
                    || !level.m_6857_().m_61937_(feet)) return false;
            level.m_46745_(feet);
            var body = player.m_20191_().m_82386_(x - player.m_20185_(), y - player.m_20186_(), z - player.m_20189_());
            return level.m_6425_(feet).m_76178_()
                    && !level.m_186434_(player, body).iterator().hasNext()
                    && level.m_186434_(player, body.m_82386_(0, -0.08, 0)).iterator().hasNext();
        }

        boolean teleport(ServerPlayer player) {
            ServerLevel level = level(player.m_20194_());
            if (level == null) return false;
            player.m_8999_(level, x, y, z, yaw, pitch);
            return true;
        }

        BlockPos block() {
            return BlockPos.m_274561_(x, y, z);
        }

        boolean sameBlock(Point other) {
            return dimension.equals(other.dimension) && block().equals(other.block());
        }

        boolean overlaps(Point other) {
            double dx = x - other.x;
            double dz = z - other.z;
            return dimension.equals(other.dimension) && Math.abs(y - other.y) < 2
                    && dx * dx + dz * dz < 1;
        }

        String coordinates() {
            BlockPos pos = block();
            return pos.m_123341_() + " " + pos.m_123342_() + " " + pos.m_123343_();
        }

        boolean near(ServerPlayer player, double radius) {
            if (!dimension.equals(player.m_9236_().m_46472_().m_135782_())) return false;
            double dx = player.m_20185_() - x;
            double dz = player.m_20189_() - z;
            return dx * dx + dz * dz <= radius * radius && Math.abs(player.m_20186_() - y) <= 1.5;
        }
    }
}
