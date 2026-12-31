package lockdown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import lockdown.DuctCrawl;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PlayerRenderer.class, remap = false)
abstract class DuctPlayerModelMixin {
    @Inject(method = "m_7546_(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;F)V",
            at = @At("TAIL"))
    private void lockdown$scaleCrawlingPlayer(AbstractClientPlayer player, PoseStack pose, float partialTick,
                                              CallbackInfo callback) {
        if (player.m_20089_() == Pose.SWIMMING && DuctCrawl.canShrink(player)) {
            pose.m_85841_(DuctCrawl.MODEL_SCALE, DuctCrawl.MODEL_SCALE, DuctCrawl.MODEL_SCALE);
        }
    }
}
