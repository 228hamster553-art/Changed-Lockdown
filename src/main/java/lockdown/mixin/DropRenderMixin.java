package lockdown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import lockdown.FloorLootRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemEntityRenderer.class, remap = false)
abstract class DropRenderMixin {
    @Inject(method = "m_7392_(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true)
    private void lockdown$restOnFloor(ItemEntity item, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, CallbackInfo callback) {
        if (!item.m_20096_()) return;
        var renderer = Minecraft.m_91087_().m_91291_();
        var stack = item.m_32055_();
        var model = renderer.m_174264_(stack, item.m_9236_(), null, item.m_19879_());
        pose.m_85836_();
        pose.m_85837_(0, model.m_7539_() && !FloorLootRenderer.liesFlat(stack) ? 0.12 : 0.025, 0);
        pose.m_252781_(Axis.f_252436_.m_252977_(Math.floorMod(item.m_20148_().hashCode(), 360)));
        pose.m_252781_(Axis.f_252529_.m_252977_(-90));
        renderer.m_269128_(stack, ItemDisplayContext.GROUND, light,
                OverlayTexture.f_118083_, pose, buffers, item.m_9236_(), item.m_19879_());
        pose.m_85849_();
        callback.cancel();
    }
}
