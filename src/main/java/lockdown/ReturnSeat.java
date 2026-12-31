package lockdown;

import java.util.List;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayer;

/** A disconnected participant remains a target, but has no network connection. */
final class ReturnSeat {
    static final int SECONDS = 90;
    final FakePlayer body;
    final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(SECONDS);
    private boolean spawned;

    ReturnSeat(ServerPlayer player) {
        body = new FakePlayer((ServerLevel) player.m_9236_(), player.m_36316_()) {
            @Override public boolean m_6673_(DamageSource source) { return false; }
        };
        body.m_143403_(GameType.ADVENTURE);
        body.m_7678_(player.m_20185_(), player.m_20186_(), player.m_20189_(), player.m_146908_(), player.m_146909_());
        body.m_20124_(player.m_20089_());
        body.m_6858_(false);
        copy(player, body);
        var carried = player.f_36096_.m_142621_();
        if (!carried.m_41619_()) {
            var stack = carried.m_41777_();
            if (!body.m_150109_().m_36054_(stack)) body.m_36176_(stack, false);
        }
    }

    private static void copy(ServerPlayer from, ServerPlayer to) {
        to.m_150109_().m_36006_(from.m_150109_());
        to.m_150109_().m_6596_();
        to.m_21219_();
        for (var effect : from.m_21220_()) to.m_7292_(new MobEffectInstance(effect));
        to.m_21153_(Math.min(from.m_21223_(), to.m_21233_()));
    }

    boolean expired() { return System.nanoTime() >= deadline; }

    boolean spawn(MinecraftServer server, Lockdown.Round round) {
        if (spawned || body.m_213877_() || !Lockdown.active(round, body.m_20148_())) return false;
        // The real player is still in the level during PlayerLoggedOutEvent.
        if (server.m_6846_().m_11259_(body.m_20148_()) != null) return false;
        var level = (ServerLevel) body.m_9236_();
        var info = new ClientboundPlayerInfoUpdatePacket(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER, body);
        for (var viewer : Lockdown.online(server)) if (Lockdown.round(viewer) == round) viewer.f_8906_.m_9829_(info);
        spawned = level.m_7967_(body);
        return spawned;
    }

    void tickEffects() {
        for (var effect : List.copyOf(body.m_21220_())) {
            if (!effect.m_19552_(body, () -> {})) body.m_21195_(effect.m_19544_());
        }
    }

    void remove(MinecraftServer server) { remove(server, true); }

    void remove(MinecraftServer server, boolean forgetProfile) {
        if (!spawned) return;
        spawned = false;
        body.m_146870_();
        if (!forgetProfile) return;
        var info = new ClientboundPlayerInfoRemovePacket(List.of(body.m_20148_()));
        for (var viewer : Lockdown.online(server)) if (viewer != body && !viewer.m_20148_().equals(body.m_20148_()))
            viewer.f_8906_.m_9829_(info);
    }

    void restore(ServerPlayer player) {
        player.m_143403_(GameType.ADVENTURE);
        ArenaSetup.Point.at(body).teleport(player);
        player.m_20124_(body.m_20089_());
        player.m_20334_(0, 0, 0);
        player.f_19789_ = 0;
        copy(body, player);
        player.f_36095_.m_38946_();
    }
}
