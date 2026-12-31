package lockdown;

import de.maxhenkel.voicechat.api.events.SoundPacketEvent;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

final class LobbyVoice {
    // Voice chat can route packets off the server thread.
    private record Membership(MinecraftServer server, LobbyRoom room) {}
    private static final ConcurrentHashMap<UUID, Membership> members = new ConcurrentHashMap<>();

    static void join(ServerPlayer player, LobbyRoom room) {
        members.put(player.m_20148_(), new Membership(player.m_20194_(), room));
    }

    static void leave(ServerPlayer player, LobbyRoom room) {
        members.remove(player.m_20148_(), new Membership(player.m_20194_(), room));
    }

    static void stop(MinecraftServer server) {
        members.values().removeIf(member -> member.server() == server);
    }

    static boolean sameRoom(UUID sender, UUID receiver) {
        Membership room = members.get(sender);
        return room != null && room.equals(members.get(receiver));
    }

    static void filter(SoundPacketEvent<?> event) {
        var sender = event.getSenderConnection();
        var receiver = event.getReceiverConnection();
        if (sender != null && receiver != null
                && !sameRoom(sender.getPlayer().getUuid(), receiver.getPlayer().getUuid())) event.cancel();
    }

    private LobbyVoice() {}
}
