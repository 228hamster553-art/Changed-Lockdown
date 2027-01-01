package lockdown;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

final class ProgressSync {
    record Update(WorldStats.Mode mode, boolean owner, UUID world, UUID session, long sequence, ProgressChange change) {
        void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(mode.ordinal());
            buffer.writeBoolean(owner);
            buffer.m_130077_(world);
            buffer.m_130077_(session);
            buffer.writeLong(sequence);
            buffer.writeBoolean(change != null);
            if (change != null) change.write(buffer);
        }

        static Update read(FriendlyByteBuf buffer) {
            return new Update(WorldStats.Mode.values()[buffer.m_130242_()], buffer.readBoolean(),
                    buffer.m_130259_(), buffer.m_130259_(), buffer.readLong(),
                    buffer.readBoolean() ? ProgressChange.read(buffer) : null);
        }
    }

    record Reply(UUID session, long sequence, LobbyProtocol.Stats stats, String proof) {
        Reply(UUID session, long sequence, LobbyProtocol.Stats stats) { this(session, sequence, stats, ""); }
        void write(FriendlyByteBuf buffer) {
            buffer.m_130077_(session);
            buffer.writeLong(sequence);
            stats.write(buffer);
            buffer.m_130070_(proof);
        }

        static Reply read(FriendlyByteBuf buffer) {
            return new Reply(buffer.m_130259_(), buffer.readLong(), LobbyProtocol.Stats.read(buffer), buffer.m_130136_(64));
        }

        void accept(ServerPlayer player) {
            WorldStats.get(player.m_20194_()).confirm(player, this);
        }
    }

    private ProgressSync() {}
}
