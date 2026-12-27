package lockdown.mixin;

import lockdown.Lockdown;
import net.ltxprogrammer.changed.network.packet.GrabEntityPacket;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GrabEntityPacket.class, remap = false)
abstract class GrabPacketMixin {
    @Shadow @Final public GrabEntityPacket.GrabType type;

    @Inject(method = "lambda$handle$4", at = @At("HEAD"), cancellable = true)
    private void lockdown$useServerGrab(NetworkEvent.Context context, Level level, CallbackInfo callback) {
        var sender = context.getSender();
        if (sender != null && (type == GrabEntityPacket.GrabType.ARMS || type == GrabEntityPacket.GrabType.SUIT)
                && Lockdown.wheelRole(sender) != null) {
            callback.cancel();
        }
    }
}
