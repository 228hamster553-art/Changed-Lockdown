package lockdown;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Vector3f;

final class B01Map {
    private static final BlockPos LOBBY = new BlockPos(187, 65, -18);
    private static final DustParticleOptions GAS = new DustParticleOptions(new Vector3f(0.53F, 0.78F, 0.2F), 1.8F);
    private static final int[][] VENTS = {{173, 36}, {175, 47}, {188, 38}, {196, 49}};

    private B01Map() {}

    @SubscribeEvent
    public static void create(ServerAboutToStartEvent event) {
        MinecraftServer server = event.getServer();
        var settings = server.m_129910_().m_5996_();
        if (settings.m_6535_() || Boolean.getBoolean("lockdown.testArena")) return;
        Path root = server.m_129843_(LevelResource.f_78182_).toAbsolutePath().normalize();
        if (Files.exists(root.resolve("data/lockdown_arena.dat"))) return;
        try {
            Path region = root.resolve("region");
            if (Files.isDirectory(region)) {
                try (var files = Files.list(region)) {
                    if (files.anyMatch(file -> file.toString().endsWith(".mca") && file.toFile().length() > 0)) return;
                }
            }
            if (TrainingMap.NAME.equals(settings.m_5462_())) TrainingMap.prepare(server);
            else install(root);
        } catch (IOException error) {
            throw new IllegalStateException("Не удалось создать комплекс B-01", error);
        }

        boolean training = TrainingMap.NAME.equals(settings.m_5462_());
        settings.m_7250_(training ? TrainingMap.LOBBY : LOBBY, training ? 0 : 180);
        settings.m_5458_(GameType.ADVENTURE);
        settings.m_6247_(18000);
        settings.m_5557_(false);
        settings.m_5555_(true);
        var rules = server.m_129910_().m_5470_();
        rules.m_46170_(GameRules.f_46147_).m_151489_(0, null);
        for (var key : List.of(GameRules.f_46134_, GameRules.f_46140_, GameRules.f_46150_,
                GameRules.f_46124_, GameRules.f_46125_)) {
            var rule = rules.m_46170_(key);
            if (rule != null) rule.m_46246_(false, null);
        }
        System.getLogger("Lockdown").log(System.Logger.Level.INFO, training ? "Training map scheduled" : "B-01: default facility installed");
    }

    private static void install(Path root) throws IOException {
        List<Path> created = new ArrayList<>();
        try (InputStream resource = B01Map.class.getResourceAsStream("/lockdown/b01.zip")) {
            if (resource == null) throw new IOException("Missing B-01 template");
            try (ZipInputStream archive = new ZipInputStream(resource)) {
                for (var entry = archive.getNextEntry(); entry != null; entry = archive.getNextEntry()) {
                    String name = entry.getName();
                    if (!name.matches("region/r\\.-?\\d+\\.-?\\d+\\.mca|data/lockdown_(arena|access|floor_loot)\\.dat")) {
                        throw new IOException("Unexpected B-01 file: " + name);
                    }
                    Path destination = root.resolve(name);
                    Files.createDirectories(destination.getParent());
                    Files.createFile(destination);
                    created.add(destination);
                    try (var target = Files.newOutputStream(destination)) {
                        archive.transferTo(target);
                    }
                }
            }
            if (!created.contains(root.resolve("data/lockdown_arena.dat")) || created.size() != 7) {
                throw new IOException("Incomplete B-01 template");
            }
        } catch (IOException failure) {
            for (Path file : created) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException error) {
                    failure.addSuppressed(error);
                }
            }
            throw failure;
        }
    }

    static void atmosphere(ServerLevel level) {
        if (level.m_46467_() % 8 != 0 || !AccessControl.get(level).isB01()) return;
        if (Files.isDirectory(level.m_7654_().m_129843_(LevelResource.f_78180_).resolve("b01-atmosphere"))) return;
        for (int[] vent : VENTS) {
            level.m_8767_(GAS, vent[0], 92.5, vent[1], 42, 2.7, 0.8, 2.7, 0);
        }
    }
}
