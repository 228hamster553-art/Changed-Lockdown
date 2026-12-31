package lockdown;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

record BloodTrail(List<Mark> marks) {
    record Mark(Vec3 position, int ticks, int mode) {}

    void write(FriendlyByteBuf buffer) {
        buffer.m_236828_(marks, (out, mark) -> out.writeDouble(mark.position.f_82479_)
                .writeDouble(mark.position.f_82480_).writeDouble(mark.position.f_82481_)
                .writeByte(mark.ticks).writeByte(mark.mode));
    }

    static BloodTrail read(FriendlyByteBuf buffer) {
        return new BloodTrail(buffer.m_236845_(in -> new Mark(
                new Vec3(in.readDouble(), in.readDouble(), in.readDouble()),
                in.readUnsignedByte(), in.readUnsignedByte())));
    }
}
