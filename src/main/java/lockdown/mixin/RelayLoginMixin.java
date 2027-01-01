package lockdown.mixin;

import com.mojang.authlib.GameProfile;
import java.net.SocketAddress;
import lockdown.OnlineHost;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PlayerList.class, remap = false)
abstract class RelayLoginMixin {
    @Inject(method = "m_6418_", at = @At("HEAD"), cancellable = true)
    private void lockdown$relayIdentity(SocketAddress address, GameProfile profile, CallbackInfoReturnable<Component> result) {
        if (!OnlineHost.validProfile(address, profile.getName())) {
            result.setReturnValue(Component.m_237113_("Учётная запись Minecraft не совпадает с билетом лобби."));
        }
    }
}
