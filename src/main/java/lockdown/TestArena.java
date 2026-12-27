package lockdown;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.registries.ForgeRegistries;

final class TestArena extends SavedData {
    private static final int X = 256;
    private static final int Y = 100;
    private static final int Z = 0;
    private static final int SURVIVOR_Z = 33;
    private static final int HUNTER_Z = 57;
    static final BlockPos MENU_BLOCK = position(9, 1, 4);
    private boolean built;

    private TestArena() {}

    private TestArena(CompoundTag tag) {
        built = tag.m_128471_("Built");
    }

    static TestArena get(MinecraftServer server) {
        return server.m_129783_().m_8895_().m_164861_(TestArena::new, TestArena::new, "lockdown_test_arena");
    }

    boolean ready() {
        return built;
    }

    @Override
    public CompoundTag m_7176_(CompoundTag tag) {
        tag.m_128379_("Built", built);
        return tag;
    }

    private static BlockPos position(int x, int y, int z) {
        return new BlockPos(X + x, Y + y, Z + z);
    }

    private static void place(ServerLevel level, String block, int x1, int y1, int z1, int x2, int y2, int z2) {
        BlockState state = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", block)).m_49966_();
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                for (int y = y1; y <= y2; y++) {
                    level.m_7731_(position(x, y, z), state, 2);
                }
            }
        }
    }

    private static boolean empty(ServerLevel level, int maxX, int firstZ, int lastZ) {
        for (int x = 0; x <= maxX; x++) {
            for (int z = firstZ; z <= lastZ; z++) {
                for (int y = 0; y <= 5; y++) {
                    if (!level.m_8055_(position(x, y, z)).m_60795_()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static void shell(ServerLevel level, int maxX, int firstZ, int lastZ) {
        place(level, "smooth_stone", 0, 0, firstZ, maxX, 0, lastZ);
        place(level, "stone_bricks", 0, 1, firstZ, 0, 4, lastZ);
        place(level, "stone_bricks", maxX, 1, firstZ, maxX, 4, lastZ);
        place(level, "stone_bricks", 1, 1, firstZ, maxX - 1, 4, firstZ);
        place(level, "stone_bricks", 1, 1, lastZ, maxX - 1, 4, lastZ);
        place(level, "smooth_stone", 0, 5, firstZ, maxX, 5, lastZ);
        for (int x = 3; x < maxX; x += 6) {
            for (int z = firstZ + 3; z < lastZ; z += 6) {
                place(level, "sea_lantern", x, 5, z, x, 5, z);
            }
        }
    }

    boolean build(ServerLevel level) {
        if (built) {
            return true;
        }
        if (!empty(level, 18, 0, 14) || !empty(level, 36, 28, 76)) {
            return false;
        }

        shell(level, 18, 0, 14);
        place(level, "emerald_block", 9, 1, 4, 9, 1, 4);

        shell(level, 36, 28, 76);
        place(level, "stone_bricks", 1, 1, 39, 13, 4, 39);
        place(level, "stone_bricks", 17, 1, 39, 25, 4, 39);
        place(level, "stone_bricks", 29, 1, 39, 35, 4, 39);
        place(level, "stone_bricks", 1, 1, 52, 7, 4, 52);
        place(level, "stone_bricks", 11, 1, 52, 24, 4, 52);
        place(level, "stone_bricks", 28, 1, 52, 35, 4, 52);
        place(level, "stone_bricks", 1, 1, 65, 12, 4, 65);
        place(level, "stone_bricks", 16, 1, 65, 29, 4, 65);
        place(level, "stone_bricks", 33, 1, 65, 35, 4, 65);
        place(level, "stone_bricks", 18, 1, 40, 18, 4, 47);
        place(level, "stone_bricks", 11, 1, 53, 11, 4, 60);
        place(level, "stone_bricks", 25, 1, 57, 25, 4, 64);
        place(level, "cobblestone", 5, 1, 44, 8, 2, 46);
        place(level, "cobblestone", 30, 1, 46, 32, 2, 48);
        place(level, "cobblestone", 16, 1, 58, 19, 2, 60);
        place(level, "emerald_block", 2, 0, 73, 4, 0, 75);
        place(level, "emerald_block", 32, 0, 73, 34, 0, 75);
        place(level, "sea_lantern", 3, 5, 74, 3, 5, 74);
        place(level, "sea_lantern", 33, 5, 74, 33, 5, 74);

        built = true;
        m_77762_();
        return true;
    }

    static void lobby(ServerPlayer player) {
        teleport(player, 9, 8, 180);
    }

    static ArenaSetup.Point teamSpawn(ServerPlayer player, boolean hunter) {
        return new ArenaSetup.Point(player.m_20194_().m_129783_().m_46472_().m_135782_(),
                X + (hunter ? 30 : 6) + 0.5, Y + 1, Z + (hunter ? HUNTER_Z : SURVIVOR_Z) + 0.5, 0, 0);
    }

    private static void teleport(ServerPlayer player, int x, int z, float yaw) {
        player.m_8999_(player.m_20194_().m_129783_(), X + x + 0.5, Y + 1, Z + z + 0.5, yaw, 0);
    }

    static boolean atExit(ServerPlayer player, ArenaInstance arena) {
        if (player.m_9236_() != player.m_20194_().m_129783_() || player.m_20186_() < Y + 1 || player.m_20186_() > Y + 4) {
            return false;
        }
        double x = player.m_20185_() - arena.at(new BlockPos(X, Y, Z)).m_123341_();
        double z = player.m_20189_() - Z;
        return z >= 73 && z < 76 && ((x >= 2 && x < 5) || (x >= 32 && x < 35));
    }
}
