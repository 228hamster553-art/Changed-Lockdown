package lockdown;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

record StimInjection(InteractionHand hand, int slot, ItemStack charge, boolean ability, UUID recipient, long completesAt) {
    static final int TICKS = 27;

    static StimInjection begin(ServerPlayer player, InteractionHand hand, boolean ability, long now) {
        var held = player.m_21120_(hand);
        var charge = held.m_41720_() == RoundItems.STIMULANT.get() ? held : ItemStack.f_41583_;
        HealthSync.stimAnimation(player, Animation.START, hand);
        return new StimInjection(hand, player.m_150109_().f_35977_, charge, ability, null, now + TICKS);
    }

    static StimInjection beginMedical(ServerPlayer medic, ServerPlayer recipient, InteractionHand hand, long now) {
        HealthSync.stimAnimation(medic, Animation.START, hand, true, medic != recipient);
        return new StimInjection(hand, medic.m_150109_().f_35977_, medic.m_21120_(hand), false,
                recipient.m_20148_(), now + TICKS);
    }

    boolean stillHeld(ServerPlayer player) {
        return (hand != InteractionHand.MAIN_HAND || player.m_150109_().f_35977_ == slot)
                && (charge.m_41619_() || player.m_21120_(hand) == charge);
    }

    enum Animation { START, FINISH, CANCEL }

    record Scene(UUID player, Animation animation, InteractionHand hand, boolean medical, boolean assisting) {
        void write(FriendlyByteBuf buf) {
            buf.m_130077_(player);
            buf.m_130068_(animation);
            buf.m_130068_(hand);
            buf.writeBoolean(medical);
            buf.writeBoolean(assisting);
        }

        static Scene read(FriendlyByteBuf buf) {
            return new Scene(buf.m_130259_(), buf.m_130066_(Animation.class), buf.m_130066_(InteractionHand.class),
                    buf.readBoolean(), buf.readBoolean());
        }
    }
}
