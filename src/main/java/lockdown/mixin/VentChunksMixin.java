package lockdown.mixin;

import lockdown.Lockdown;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.entity.EntityAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ChunkMap.class, remap = false)
abstract class VentChunksMixin {
    // Change the watched section, keeping the real player and their hitbox at the entrance.
    @Redirect(method = {"m_140184_", "m_140373_"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/SectionPos;m_235861_(Lnet/minecraft/world/level/entity/EntityAccess;)Lnet/minecraft/core/SectionPos;"))
    private SectionPos lockdown$watchSection(EntityAccess entity) {
        if (entity instanceof ServerPlayer player) {
            var target = Lockdown.ventCamera(player);
            if (target != null) return SectionPos.m_123199_(target);
        }
        return SectionPos.m_235861_(entity);
    }

    @Redirect(method = "m_140184_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;m_146903_()I"))
    private int lockdown$watchX(ServerPlayer player) {
        var target = Lockdown.ventCamera(player);
        return target == null ? player.m_146903_() : target.m_123341_();
    }

    @Redirect(method = "m_140184_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;m_146907_()I"))
    private int lockdown$watchZ(ServerPlayer player) {
        var target = Lockdown.ventCamera(player);
        return target == null ? player.m_146907_() : target.m_123343_();
    }
}
