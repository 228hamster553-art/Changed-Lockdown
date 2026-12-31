package lockdown.mixin;

import lockdown.HealthSync;
import lockdown.Lockdown;
import lockdown.VentNetwork;
import net.ltxprogrammer.changed.block.VentHatchBlock;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = VentHatchBlock.class, remap = false)
abstract class SurvivorDuctMixin {
    @Inject(method = "m_5939_", at = @At("HEAD"), cancellable = true)
    private void lockdown$hatchCollision(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context,
                                         CallbackInfoReturnable<VoxelShape> callback) {
        if (context instanceof EntityCollisionContext entityContext && crawlingSurvivor(entityContext)
                && VentNetwork.connectedDuct(level, pos) != null) {
            callback.setReturnValue(state.m_61143_(TrapDoorBlock.f_57514_) ? Shapes.m_83040_() : Shapes.m_83144_());
        }
    }

    private static boolean crawlingSurvivor(EntityCollisionContext context) {
        var entity = context.m_193113_();
        if (entity == null || entity.m_20089_() != Pose.SWIMMING) return false;
        if (entity instanceof ServerPlayer player) return Lockdown.survivorVentCrawl(player);
        return entity instanceof LocalPlayer && HealthSync.clientCombat().crawling()
                && HealthSync.clientProfile().team().equals("Выживший");
    }
}
