package lockdown.mixin;

import io.netty.channel.ChannelHandlerContext;
import lockdown.OnlineTunnel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "link.e4mc.QuiclimeSession$2$1", remap = false)
abstract class E4mcHandlerMixin {
    // The control message is deserialized by Gson, so its Java constructor may never run.
    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Llink/e4mc/QuiclimeSession$ControlMessageCodec$ControlMessage;)V",
            at = @At("RETURN"), require = 0)
    private void lockdown$assigned(ChannelHandlerContext context, @Coerce Object message, CallbackInfo ci) {
        if (message instanceof E4mcDomainMixin domain) OnlineTunnel.assigned(domain.lockdown$domain());
    }
}
