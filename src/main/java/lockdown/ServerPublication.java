package lockdown;

import java.net.URI;
import java.util.List;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown")
public final class ServerPublication {
    private static long next;
    private static final System.Logger LOG = System.getLogger("lockdown-directory");
    record Status(int online, int capacity, String mode, String status, String version, String protocol, int watchRoom, String changed, String addon) {}

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.getServer() instanceof net.minecraft.server.dedicated.DedicatedServer) || !CombatConfig.PUBLISH.get()) return;
        long now = System.nanoTime();
        if (next != 0 && now < next) return;
        next = now + TimeUnit.SECONDS.toNanos(30);
        String url = CombatConfig.DIRECTORY.get();
        String token = System.getenv().getOrDefault("LOCKDOWN_DIRECTORY_TOKEN", "");
        if (url.isBlank() || token.isBlank()) return;
        try {
            URI uri = DirectoryHttp.endpoint(url, "/v1/heartbeat");
            DirectoryHttp.request(uri, token, status(event.getServer()), 1024).exceptionally(error -> {
                LOG.log(System.Logger.Level.WARNING, "Could not publish server status");
                return null;
            });
        } catch (IllegalArgumentException error) {
            LOG.log(System.Logger.Level.WARNING, "Invalid directory endpoint or token");
        }
    }

    private static Status status(MinecraftServer server) {
        List<LobbyProtocol.RoomInfo> rooms = Lockdown.directory(server);
        var room = rooms.stream().filter(LobbyProtocol.RoomInfo::watchable).findFirst()
                .orElseGet(() -> rooms.stream().filter(LobbyProtocol.RoomInfo::playing).findFirst()
                        .orElseGet(() -> rooms.stream().findFirst().orElse(null)));
        return new Status(Lockdown.online(server).size(), server.m_7418_(),
                room == null ? "—" : room.mode().label,
                room == null ? "Ожидание" : room.watchable() ? "Идёт раунд" : room.playing() ? "Подготовка" : "Лобби",
                DirectoryHttp.VERSION, HealthSync.VERSION, room != null && room.watchable() ? room.id() : -1,
                DirectoryHttp.installed("changed"), DirectoryHttp.installed("changed_addon"));
    }

    private ServerPublication() {}
}
