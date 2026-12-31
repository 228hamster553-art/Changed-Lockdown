package lockdown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import lockdown.HealthSync;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LivingEntityRenderer.class, remap = false)
abstract class MedicVeilMixin {
    @Inject(method = "m_7225_", at = @At("HEAD"), cancellable = true)
    private void lockdown$translucentHuman(LivingEntity entity, boolean body, boolean translucent, boolean glowing,
                                           CallbackInfoReturnable<RenderType> callback) {
        if (HealthSync.medicVeil(entity.m_20148_())) {
            if ((Object) this instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer playerRenderer
                    && entity instanceof net.minecraft.client.player.AbstractClientPlayer player) {
                callback.setReturnValue(RenderType.m_110454_(playerRenderer.m_5478_(player), true));
            }
        }
    }

    @Redirect(method = "m_7392_(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;m_7695_(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"))
    private void lockdown$veilOpacity(EntityModel<?> model, PoseStack pose, VertexConsumer vertices,
                                      int light, int overlay, float r, float g, float b, float alpha,
                                      LivingEntity entity, float yaw, float tick, PoseStack root,
                                      MultiBufferSource buffers, int packedLight) {
        float opacity = HealthSync.medicVeil(entity.m_20148_()) ? HealthSync.opacity(entity.m_20148_()) : 1;
        model.m_7695_(pose, vertices, light, overlay, r, g, b, alpha * opacity);
    }

    @Redirect(method = "m_7392_(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;m_6494_(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V"))
    private <T extends Entity> void lockdown$hideVeilEquipment(RenderLayer<T, ?> layer, PoseStack pose,
            MultiBufferSource buffers, int light, T entity, float step, float stride, float tick,
            float age, float yaw, float pitch) {
        if (!HealthSync.medicVeil(entity.m_20148_())) {
            layer.m_6494_(pose, buffers, light, entity, step, stride, tick, age, yaw, pitch);
        }
    }
}
