package lockdown.mixin;

import com.mojang.authlib.GameProfile;
import java.net.SocketAddress;
import lockdown.OnlineHost;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PlayerList.class, remap = false)
abstract class OnlineAdmissionMixin {
    @Inject(method = "m_6418_", at = @At("HEAD"), cancellable = true)
    private void lockdown$check(SocketAddress address, GameProfile profile, CallbackInfoReturnable<Component> result) {
        MinecraftServer server = ((PlayerList)(Object)this).m_7873_();
        if (!OnlineHost.validProfile(server, profile)) {
            result.setReturnValue(Component.m_237113_("Lockdown · Войдите через каталог или код приглашения."));
        }
    }
}
