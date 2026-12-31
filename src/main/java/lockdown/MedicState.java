package lockdown;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

final class MedicState {
    private final int pace;

    MedicState(int pace) { this.pace = pace; }

    static final int SYRINGE_COOLDOWN = 95 * 20;
    static final int VEIL_COOLDOWN = 180 * 20;
    static final int REACTION_COOLDOWN = 75 * 20;

    long syringeReady, veilReady, reactionReady, reactionUntil;
    boolean drawn;
    double veilCharge;
    Vec3 lastPosition;
    Hud sent = Hud.EMPTY;

    void beginVeil(ServerPlayer medic) {
        veilCharge = 100;
        lastPosition = medic.m_20182_();
    }

    int tickVeil(ServerPlayer medic, long now, int nearbyHunters) {
        if (veilCharge <= 0) return 0;
        var position = medic.m_20182_();
        double distance = position.m_82554_(lastPosition);
        lastPosition = position;
        boolean moving = distance > 0.008;
        veilCharge = Math.max(0, veilCharge - (moving
                ? (1 + nearbyHunters) / 20.0 + Math.min(distance, 1) / 5.0
                : 0.5 / 20.0) / pace);
        if (veilCharge <= 0) {
            veilReady = now + VEIL_COOLDOWN;
            return 0;
        }
        return moving ? 3 : 4;
    }

    void react(long now) {
        if (now < reactionReady) return;
        reactionUntil = now + 15 * 20 * pace;
        reactionReady = now + REACTION_COOLDOWN;
    }

    record Hud(boolean drawn, int syringe, int veil, int charge, int reaction,
               List<UUID> wounded, UUID mostWounded) {
        static final Hud EMPTY = new Hud(false, 0, 0, 0, 0, List.of(), null);

        void write(FriendlyByteBuf buffer) {
            buffer.writeBoolean(drawn);
            buffer.m_130130_(syringe);
            buffer.m_130130_(veil);
            buffer.m_130130_(charge);
            buffer.m_130130_(reaction);
            buffer.m_236828_(wounded, FriendlyByteBuf::m_130077_);
            buffer.writeBoolean(mostWounded != null);
            if (mostWounded != null) buffer.m_130077_(mostWounded);
        }

        static Hud read(FriendlyByteBuf buffer) {
            return new Hud(buffer.readBoolean(), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(),
                    buffer.m_130242_(), List.copyOf(buffer.m_236845_(FriendlyByteBuf::m_130259_)),
                    buffer.readBoolean() ? buffer.m_130259_() : null);
        }
    }
}
