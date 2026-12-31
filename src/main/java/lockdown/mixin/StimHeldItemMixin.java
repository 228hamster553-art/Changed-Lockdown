package lockdown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import lockdown.StimArmPose;
import lockdown.StimVisuals;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemInHandLayer.class, remap = false)
abstract class StimHeldItemMixin {
    @Shadow @Final private ItemInHandRenderer f_234844_;

    @Inject(method = "m_117184_", at = @At("HEAD"), cancellable = true)
    private void lockdown$alignNeedle(LivingEntity player, ItemStack stack, ItemDisplayContext context,
                                      HumanoidArm arm, PoseStack pose, MultiBufferSource buffers,
                                      int light, CallbackInfo callback) {
        var animation = StimVisuals.frame(player);
        if (animation == null || arm != animation.arm(player)
                || !(((ItemInHandLayer<?, ?>) (Object) this).m_117386_() instanceof PlayerModel<?> model)) return;
        boolean right = arm == HumanoidArm.RIGHT;
        var holding = right ? model.f_102811_ : model.f_102812_;
        var forearm = right ? model.f_102812_ : model.f_102811_;

        pose.m_85836_();
        var wrist = StimArmPose.wrist(holding);
        var target = animation.assisting() ? new org.joml.Vector3f(wrist).add(0, 0, -0.31f)
                : StimArmPose.contact(forearm, animation.press());
        StimVisuals.placeSyringe(pose, wrist, target, StimArmPose.idleNeedleDirection(holding), animation, 0.82f);
        f_234844_.m_269530_(player, animation.syringe(), ItemDisplayContext.NONE, false, pose, buffers, light);
        pose.m_85849_();
        callback.cancel();
    }

    @Redirect(method = "m_6494_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;m_21205_()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack lockdown$mainHand(LivingEntity player) {
        var animation = StimVisuals.frame(player);
        if (animation == null) return player.m_21205_();
        return animation.hand() == InteractionHand.MAIN_HAND ? animation.syringe() : ItemStack.f_41583_;
    }

    @Redirect(method = "m_6494_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;m_21206_()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack lockdown$offHand(LivingEntity player) {
        var animation = StimVisuals.frame(player);
        if (animation == null) return player.m_21206_();
        return animation.hand() == InteractionHand.OFF_HAND ? animation.syringe() : ItemStack.f_41583_;
    }
}
