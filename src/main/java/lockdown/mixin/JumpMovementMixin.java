package lockdown.mixin;

import lockdown.Lockdown;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerGamePacketListenerImpl.class, remap = false)
abstract class JumpMovementMixin {
    @Shadow public ServerPlayer f_9743_;

    @Inject(method = "m_7185_", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;m_131359_(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V"),
            cancellable = true)
    private void lockdown$keepServerLungeMovement(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        if (!Lockdown.lunging(f_9743_) && !Lockdown.movementLocked(f_9743_)) return;
        float yaw = packet.m_134131_(f_9743_.m_146908_());
        float pitch = packet.m_134142_(f_9743_.m_146909_());
        if (Float.isFinite(yaw) && Float.isFinite(pitch)) {
            f_9743_.m_146922_(yaw);
            f_9743_.m_146926_(pitch);
        }
        callback.cancel();
    }

    @Inject(method = "m_7185_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;m_6135_()V"), cancellable = true)
    private void lockdown$rejectExhaustedJump(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        ServerPlayer player = f_9743_;
        if (!Lockdown.jumpAllowed(player)) {
            ((ServerGamePacketListenerImpl) (Object) this).m_9774_(player.m_20185_(), player.m_20186_(),
                    player.m_20189_(), player.m_146908_(), player.m_146909_());
            callback.cancel();
        }
    }
}

