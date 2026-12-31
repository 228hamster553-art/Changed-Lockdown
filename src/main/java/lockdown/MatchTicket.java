package lockdown;

import net.minecraft.network.FriendlyByteBuf;

record MatchTicket(int room, String mode, String version) {
    void write(FriendlyByteBuf buffer) {
        buffer.m_130130_(room);
        buffer.m_130070_(mode);
        buffer.m_130070_(version);
    }

    static MatchTicket read(FriendlyByteBuf buffer) {
        return new MatchTicket(buffer.m_130242_(), buffer.m_130136_(48), buffer.m_130136_(48));
    }
}
