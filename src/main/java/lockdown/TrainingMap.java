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
    private static final Set<MinecraftServer> pending = java.util.Collections.newSetFromMap(new WeakHashMap<>());
    private final ServerLevel level;

    static void prepare(MinecraftServer server) {
        pending.add(server);
    }

    static void install(MinecraftServer server) {
        if (!pending.remove(server)) return;
        new TrainingMap(server.m_129783_()).build();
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
        BlockPos first = arena.at(new BlockPos(44, 65, 11));
        BlockPos second = arena.at(new BlockPos(17, 65, 36));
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
        room(0, -16, 12, -4, "cyan_concrete");
        room(0, 0, 58, 40, "light_gray_concrete");
        fill("white_concrete", 1, 64, 1, 57, 64, 7);
        fill("orange_concrete", 1, 64, 8, 21, 64, 31);
        fill("red_concrete", 37, 64, 8, 57, 64, 31);
        fill("blue_concrete", 1, 64, 32, 57, 64, 39);
        fill("lime_concrete", 4, 64, 18, 8, 64, 22);
        fill("purple_concrete", 50, 64, 18, 54, 64, 22);
        for (int z : new int[]{2, 37}) {
            fill("emerald_block", 28, 64, z - 1, 30, 64, z + 1);
            fill("sea_lantern", 28, 70, z, 30, 70, z);
        }
        for (int x : new int[]{22, 36}) {
            fill("gray_concrete", x, 65, 9, x, 69, 16);
            fill("gray_concrete", x, 65, 20, x, 69, 30);
            fill("gray_concrete", x, 68, 17, x, 69, 19);
            fill("black_concrete", x - 2, 65, 24, x + 2, 67, 26);
            fill("air", x - 2, 65, 25, x + 2, 65, 25);
            fill("yellow_concrete", x - 2, 64, 25, x + 2, 64, 25);
            fill("sea_lantern", x - 2, 66, 25, x - 2, 66, 25);
            fill("sea_lantern", x + 2, 66, 25, x + 2, 66, 25);
            BlockPos door = new BlockPos(x, 66, 18);
            if (!AccessControl.placeDoor(level, door, Direction.EAST)) throw new IllegalStateException("Дверь полигона");
            AccessZone zone = x == 22 ? AccessZone.WAREHOUSE : AccessZone.HOUSING;
            MapTools.link(level, new BlockPos(x - 1, 66, 16), Direction.WEST, door, zone);
            MapTools.link(level, new BlockPos(x + 1, 66, 16), Direction.EAST, door, zone);
        }
        for (int x : new int[]{13, 45}) {
            for (int z : new int[]{13, 27}) fill("gray_concrete", x, 65, z, x + 1, 67, z + 1);
        }
        for (int x : new int[]{8, 29, 50}) {
            BlockPos generator = new BlockPos(x, 66, 9);
            if (!GeneratorObjective.place(level, generator, Direction.SOUTH)) throw new IllegalStateException("Генератор полигона");
        }
        fill("black_concrete", 25, 65, 13, 33, 67, 13);
        fill("black_concrete", 25, 65, 28, 33, 67, 28);
        fill("yellow_concrete", 1, 64, 5, 57, 64, 5);
        for (int x = 4; x < 57; x += 5) fill("white_concrete", x, 64, 4, x, 64, 6);
        for (int x = 7; x <= 51; x += 11) fill("sea_lantern", x, 64, 34, x, 64, 34);
        var loot = FloorLootSpawns.get(level);
        var zones = AccessZone.values();
        for (int i = 0; i < zones.length; i++) {
            loot.add(level, new BlockPos(9 + i * 2, 65, 17), RoundItems.accessCard(zones[i]));
        }
        loot.add(level, new BlockPos(10, 65, 22), new ItemStack(RoundItems.MED_GEL.get()));
        loot.add(level, new BlockPos(11, 65, 22), new ItemStack(RoundItems.STIMULANT.get()));
        loot.add(level, new BlockPos(13, 65, 22), new ItemStack(ForgeRegistries.ITEMS.getValue(
                new ResourceLocation("minecraft", "iron_sword"))));
        ArenaSetup.get(level.m_7654_()).configureTraining(level);
    }
}
