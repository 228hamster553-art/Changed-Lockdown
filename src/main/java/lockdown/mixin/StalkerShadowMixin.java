package lockdown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import lockdown.StalkerVisual;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntityRenderDispatcher.class, remap = false)
abstract class StalkerShadowMixin {
    @Inject(method = "m_114457_", at = @At("HEAD"), cancellable = true)
    private static void lockdown$hideShadow(PoseStack pose, MultiBufferSource buffers, Entity entity, float strength,
            float partialTick, LevelReader level, float radius, CallbackInfo callback) {
        if (entity instanceof ItemEntity || StalkerVisual.opacity(entity) < 1.0F) callback.cancel();
    }
}
