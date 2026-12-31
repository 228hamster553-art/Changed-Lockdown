package lockdown;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

record TrapView(List<Puddle> puddles, List<Binding> bindings) {
    record Puddle(Vec3 position, int untilFull, int untilEnd, int expansion) {
        float radius(float age) {
            if (age >= untilEnd) return 1;
            return 1 + Math.max(0, Math.min(1, (expansion - untilFull + age) / expansion));
        }
    }

    record Binding(UUID player, int remaining) {}

    void write(FriendlyByteBuf buffer) {
        buffer.m_236828_(puddles, (out, p) -> out.writeDouble(p.position.f_82479_)
                .writeDouble(p.position.f_82480_).writeDouble(p.position.f_82481_)
                .writeShort(p.untilFull).writeShort(p.untilEnd).writeByte(p.expansion));
        buffer.m_236828_(bindings, (out, b) -> out.m_130077_(b.player).writeByte(b.remaining));
    }

    static TrapView read(FriendlyByteBuf buffer) {
        return new TrapView(buffer.m_236845_(in -> new Puddle(
                new Vec3(in.readDouble(), in.readDouble(), in.readDouble()), in.readShort(), in.readShort(), in.readUnsignedByte())),
                buffer.m_236845_(in -> new Binding(in.m_130259_(), in.readUnsignedByte())));
    }
}
