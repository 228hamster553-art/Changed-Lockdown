package lockdown;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.channels.FileChannel;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;

final class PlayerProgress {
    static WorldStats.Mode mode = WorldStats.Mode.UNSET;
    static boolean owner, failed;

    static void clear() {
        mode = WorldStats.Mode.UNSET;
        owner = failed = false;
    }

    static void receive(ProgressSync.Update update) {
        mode = update.mode();
        owner = update.owner();
        failed = false;
        var client = Minecraft.m_91087_();
        if (mode == WorldStats.Mode.MOD && client.f_91074_ != null) {
            ShopProof.issue(update.session(), client.f_91074_.m_20148_()).whenComplete((proof, error) -> client.execute(() -> {
                if (mode != WorldStats.Mode.MOD || client.f_91074_ == null) return;
                if (error == null) HealthSync.reply(new ProgressSync.Reply(update.session(), update.sequence(),
                        LobbyProtocol.Stats.EMPTY, proof));
                else failed = true;
            }));
            return;
        }
        if (mode != WorldStats.Mode.PLAYER || client.f_91074_ == null) return;
        var directory = Path.of(System.getProperty("user.home"), ".changed-lockdown", "profiles");
        try {
            var stats = apply(directory, client.f_91074_.m_20148_(), update);
            HealthSync.reply(new ProgressSync.Reply(update.session(), update.sequence(), stats));
        } catch (IOException | RuntimeException error) {
            failed = true;
            System.getLogger("Lockdown").log(System.Logger.Level.ERROR, "Player profile unavailable", error);
            client.f_91074_.m_5661_(Component.m_237113_("Ошибка сохранения профиля. Проверьте доступ к файлу."), false);
        }
    }

    static synchronized LobbyProtocol.Stats apply(Path directory, UUID id, ProgressSync.Update update) throws IOException {
        Files.createDirectories(directory);
        try (FileChannel channel = FileChannel.open(directory.resolve(id + ".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                var lock = channel.lock()) {
            return applyLocked(directory, id, update);
        }
    }

    private static LobbyProtocol.Stats applyLocked(Path directory, UUID id, ProgressSync.Update update) throws IOException {
        var file = directory.resolve(id + ".dat");
        var tag = Files.exists(file) ? NbtIo.m_128937_(file.toFile()) : new CompoundTag();
        var stats = WorldStats.readStats(tag);
        var receipts = tag.m_128469_("Receipts");
        String key = update.world().toString();
        if (update.change() == null || receipts.m_128454_(key) >= update.sequence()) return stats;
        stats = update.change().apply(stats);
        receipts.m_128356_(key, update.sequence());
        tag.m_128365_("Receipts", receipts);
        WorldStats.writeStats(tag, stats);
        var temp = Files.createTempFile(directory, "profile-", ".tmp");
        try {
            NbtIo.m_128944_(tag, temp.toFile());
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        return stats;
    }

    private PlayerProgress() {}
}
