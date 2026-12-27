package lockdown;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

final class IntercomMenu {
    static final int MAX_SPEAKERS = 16;

    record Options(UUID token, List<BlockPos> speakers, List<BlockPos> selected, boolean transmitting) {
        void write(FriendlyByteBuf buffer) {
            buffer.m_130077_(token);
            writePositions(buffer, speakers);
            writePositions(buffer, selected);
            buffer.writeBoolean(transmitting);
        }

        static Options read(FriendlyByteBuf buffer) {
            return new Options(buffer.m_130259_(), readPositions(buffer), readPositions(buffer), buffer.readBoolean());
        }
    }

    record Choice(UUID token, List<BlockPos> speakers) {
        void write(FriendlyByteBuf buffer) {
            buffer.m_130077_(token);
            writePositions(buffer, speakers);
        }

        static Choice read(FriendlyByteBuf buffer) {
            return new Choice(buffer.m_130259_(), readPositions(buffer));
        }
    }

    private static void writePositions(FriendlyByteBuf buffer, List<BlockPos> positions) {
        buffer.m_130130_(positions.size());
        for (BlockPos pos : positions) buffer.m_130064_(pos);
    }

    private static List<BlockPos> readPositions(FriendlyByteBuf buffer) {
        int count = buffer.m_130242_();
        if (count < 0 || count > MAX_SPEAKERS) throw new IllegalArgumentException("Invalid intercom speaker count");
        var positions = new ArrayList<BlockPos>(count);
        for (int i = 0; i < count; i++) positions.add(buffer.m_130135_());
        return List.copyOf(positions);
    }
}
