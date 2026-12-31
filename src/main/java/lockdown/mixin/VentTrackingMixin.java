package lockdown.mixin;

import lockdown.Lockdown;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity", remap = false)
abstract class VentTrackingMixin {
    @Redirect(method = "m_140497_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;m_20182_()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 lockdown$watchEntities(ServerPlayer player) {
        var target = Lockdown.ventCamera(player);
        return target == null ? player.m_20182_() : Vec3.m_82512_(target);
    }
}
