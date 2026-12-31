package lockdown;

import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

final class TrainingMap {
    static final String NAME = "Lockdown · Полигон";
    static final BlockPos LOBBY = new BlockPos(6, 65, -10);
    static final BlockPos MAX = new BlockPos(72, 70, 52);
    private static final Set<MinecraftServer> pending = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    private final ServerLevel level;

    static void prepare(MinecraftServer server) {
        pending.add(server);
    }

    static void install(MinecraftServer server) {
        boolean generate = pending.remove(server);
        if (!generate && NAME.equals(server.m_129910_().m_5462_())) {
            var root = server.m_129843_(net.minecraft.world.level.storage.LevelResource.f_78182_);
            generate = java.nio.file.Files.exists(root.resolve("data/lockdown_training_requested"))
                    && !ArenaSetup.get(server).training();
        }
        if (!generate) return;
        var level = server.m_129783_();
        new TrainingMap(level).build();
        level.m_8733_(LOBBY, 0);
    }

    static ArenaSetup.Point installInfectionRange(ServerLevel level) {
        var center = new BlockPos(6, 65, 20);
        for (int dx = -1; dx <= 1; dx++) {
            var spot = center.m_7918_(dx, 0, 0);
            if (!FloorLootSpawns.hasSpace(level, spot) || !level.m_8055_(spot.m_7494_()).m_60795_()) {
                return null;
            }
        }

        var marker = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", "sea_lantern"));
        var lime = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", "lime_concrete"));
        for (int dx = -1; dx <= 1; dx++) {
            var floor = center.m_7918_(dx, -1, 0);
            if (level.m_8055_(floor).m_60713_(lime)) level.m_7731_(floor, marker.m_49966_(), 3);
        }

        var loot = FloorLootSpawns.get(level);
        addTestLoot(level, loot, new BlockPos(6, 65, 23), new ItemStack(RoundItems.STIMULANT.get()));
        addTestLoot(level, loot, new BlockPos(8, 65, 23), RoundItems.accessCard(AccessZone.WAREHOUSE));
        fixture(level, new BlockPos(10, 65, 25), StandardObjectives.BOX.get());
        System.getLogger("Lockdown").log(System.Logger.Level.INFO, "Infection range installed at 6 65 20");
        return new ArenaSetup.Point(level.m_46472_().m_135782_(), 6.5, 65, 20.5, -90, 0);
    }

    private static void addTestLoot(ServerLevel level, FloorLootSpawns loot, BlockPos spot, ItemStack stack) {
        if (!loot.contains(spot)) loot.add(level, spot, stack);
    }

    static void installStandardFixtures(ServerLevel level) {
        for (int x : new int[]{5, 15, 25, 41, 52}) {
            GeneratorObjective.place(level, new BlockPos(x, 66, 31), Direction.NORTH);
        }
        for (int x : new int[]{10, 15}) {
            fixture(level, new BlockPos(x, 65, 35), StandardObjectives.PUMP.get());
            fixture(level, new BlockPos(x, 65, 38), StandardObjectives.PANEL.get());
        }
        for (var at : new BlockPos[]{new BlockPos(4, 65, 10), new BlockPos(17, 65, 11),
                new BlockPos(4, 65, 28), new BlockPos(18, 65, 29), new BlockPos(41, 65, 12),
                new BlockPos(54, 65, 12), new BlockPos(42, 65, 26), new BlockPos(54, 65, 28),
                new BlockPos(24, 65, 35), new BlockPos(38, 65, 35)}) {
            fixture(level, at, StandardObjectives.BOX.get());
        }
    }

    static FloorLoot reagent(ServerLevel level, ArenaInstance arena) {
        boolean rebuilt = ArenaSetup.get(level.m_7654_()).newTrainingLayout();
        BlockPos first = arena.at(rebuilt ? new BlockPos(65, 65, 9) : new BlockPos(44, 65, 11));
        BlockPos second = arena.at(rebuilt ? new BlockPos(9, 65, 43) : new BlockPos(17, 65, 36));
        if (level.m_213780_().m_188499_()) {
            var swap = first;
            first = second;
            second = swap;
        }
        var at = FloorLootSpawns.hasSpace(level, first) ? first : second;
        return FloorLootSpawns.hasSpace(level, at) ? FloorLoot.spawn(level, at, new ItemStack(RoundItems.REAGENT.get())) : null;
    }

    private static void fixture(ServerLevel level, BlockPos at, net.minecraft.world.level.block.Block block) {
        if (FloorLootSpawns.hasSpace(level, at) && !FloorLootSpawns.get(level).contains(at)) {
            level.m_7731_(at, block.m_49966_(), 3);
        }
    }

    private TrainingMap(ServerLevel level) {
        this.level = level;
    }

    private void fill(String block, int x1, int y1, int z1, int x2, int y2, int z2) {
        var state = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", block)).m_49966_();
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                for (int y = y1; y <= y2; y++) level.m_7731_(new BlockPos(x, y, z), state, 2);
            }
        }
    }

    private void room(int x1, int z1, int x2, int z2, String floor) {
        fill(floor, x1, 64, z1, x2, 64, z2);
        fill("gray_concrete", x1, 65, z1, x2, 69, z1);
        fill("gray_concrete", x1, 65, z2, x2, 69, z2);
        fill("gray_concrete", x1, 65, z1, x1, 69, z2);
        fill("gray_concrete", x2, 65, z1, x2, 69, z2);
        fill("light_gray_concrete", x1, 70, z1, x2, 70, z2);
        for (int x = x1 + 3; x < x2; x += 6) {
            for (int z = z1 + 3; z < z2; z += 6) fill("sea_lantern", x, 70, z, x + 1, 70, z);
        }
    }

    private void build() {
        room(0, -17, 16, -3, "black_concrete");
        fill("cyan_concrete", 3, 64, -13, 9, 64, -7);
        fill("sea_lantern", 3, 64, -10, 9, 64, -10);
        fill("light_gray_concrete", 2, 65, -5, 14, 65, -5);

        room(0, 0, 72, 52, "light_gray_concrete");
        fill("orange_concrete", 1, 64, 1, 22, 64, 14);
        fill("white_concrete", 24, 64, 1, 48, 64, 14);
        fill("yellow_concrete", 50, 64, 1, 71, 64, 14);
        fill("red_concrete", 1, 64, 16, 22, 64, 36);
        fill("purple_concrete", 50, 64, 16, 71, 64, 36);
        fill("blue_concrete", 1, 64, 38, 22, 64, 51);
        fill("cyan_concrete", 24, 64, 38, 48, 64, 51);
        fill("black_concrete", 50, 64, 38, 71, 64, 51);

        for (int z : new int[]{15, 37}) {
            fill("gray_concrete", 1, 65, z, 71, 69, z);
            for (int x : new int[]{11, 36, 61}) {
                fill("air", x - 1, 65, z, x + 1, 67, z);
                fill("sea_lantern", x - 1, 64, z, x + 1, 64, z);
            }
            for (int x : new int[]{28, 44}) {
                fill("air", x, 65, z, x, 65, z);
                fill("yellow_concrete", x, 64, z - 1, x, 64, z + 1);
            }
        }
        for (int x : new int[]{23, 49}) {
            fill("gray_concrete", x, 65, 1, x, 69, 51);
            for (int z : new int[]{8, 26, 44}) {
                fill("air", x, 65, z - 1, x, 67, z + 1);
                fill("sea_lantern", x, 64, z - 1, x, 64, z + 1);
            }
            var door = new BlockPos(x, 66, 26);
            if (!AccessControl.placeDoor(level, door, Direction.EAST)) throw new IllegalStateException("Дверь полигона");
            var zone = x == 23 ? AccessZone.HOUSING : AccessZone.DEEP;
            MapTools.link(level, new BlockPos(x - 1, 66, 24), Direction.WEST, door, zone);
            MapTools.link(level, new BlockPos(x + 1, 66, 24), Direction.EAST, door, zone);
        }

        for (int x : new int[]{6, 16}) {
            for (int z : new int[]{6, 10}) fill("brown_concrete", x, 65, z, x + 3, 67, z + 1);
        }
        for (int x : new int[]{28, 44}) {
            fill("gray_concrete", x, 65, 22, x, 67, 25);
            fill("gray_concrete", x, 65, 28, x, 67, 31);
            fill("white_concrete", x - 2, 65, 8, x + 1, 65, 9);
        }
        for (int z : new int[]{19, 32}) {
            fill("black_concrete", 8, 65, z, 16, 67, z);
            fill("gray_concrete", 54, 65, z, 57, 67, z + 1);
        }
        fill("lime_concrete", 32, 64, 24, 40, 64, 28);
        fill("sea_lantern", 35, 64, 26, 37, 64, 26);
        fill("purple_concrete", 59, 64, 22, 61, 64, 30);
        for (int x : new int[]{6, 16}) {
            fixture(level, new BlockPos(x, 65, 42), StandardObjectives.PUMP.get());
            fixture(level, new BlockPos(x, 65, 47), StandardObjectives.PANEL.get());
        }
        for (int x : new int[]{5, 44, 56}) generator(x, 1, Direction.SOUTH);
        for (int x : new int[]{18, 30, 55}) generator(x, 51, Direction.NORTH);
        generator(1, 21, Direction.EAST);
        generator(71, 33, Direction.WEST);

        for (int x : new int[]{11, 36, 61}) {
            for (int z : new int[]{12, 40}) fixture(level, new BlockPos(x + 3, 65, z), StandardObjectives.BOX.get());
        }
        for (int x : new int[]{17, 31, 41, 55}) {
            for (int z : new int[]{21, 31}) fixture(level, new BlockPos(x, 65, z), StandardObjectives.BOX.get());
        }
        var microphone = new BlockPos(36, 65, 18);
        var west = new BlockPos(12, 65, 17);
        var east = new BlockPos(63, 65, 17);
        fixture(level, microphone, Intercom.MICROPHONE.get());
        fixture(level, west, Intercom.SPEAKER.get());
        fixture(level, east, Intercom.SPEAKER.get());
        Intercom.linkTrainingDevices(level, microphone, west, east);

        var loot = FloorLootSpawns.get(level);
        var zones = AccessZone.values();
        for (int i = 0; i < zones.length; i++) {
            loot.add(level, new BlockPos(29 + i * 2, 65, 20), RoundItems.accessCard(zones[i]));
        }
        loot.add(level, new BlockPos(36, 65, 29), new ItemStack(RoundItems.STIMULANT.get()));
        loot.add(level, new BlockPos(38, 65, 29), new ItemStack(ForgeRegistries.ITEMS.getValue(
                new ResourceLocation("minecraft", "iron_sword"))));
        ArenaSetup.get(level.m_7654_()).configureTraining(level);
    }

    private void generator(int x, int z, Direction facing) {
        if (!GeneratorObjective.place(level, new BlockPos(x, 66, z), facing)) {
            throw new IllegalStateException("Генератор полигона " + x + " " + z);
        }
    }
}
