package lockdown.mixin;

import lockdown.StimArmPose;
import lockdown.StimVisuals;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PlayerModel.class, remap = false)
abstract class StimPlayerModelMixin {
    @Inject(method = "m_6973_(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void lockdown$poseInjection(LivingEntity player, float walk, float amount, float age, float yaw,
                                        float pitch, CallbackInfo callback) {
        var frame = StimVisuals.frame(player);
        var model = (PlayerModel<?>) (Object) this;
        if (frame == null) {
            lockdown.ProfilePose.apply(player, model);
            return;
        }
        boolean right = frame.arm(player) == HumanoidArm.RIGHT;
        var holding = right ? model.f_102811_ : model.f_102812_;
        var forearm = right ? model.f_102812_ : model.f_102811_;
        if (frame.assisting()) {
            float reach = frame.lift();
            holding.f_104203_ += (-1.20f - 0.38f * frame.press() - holding.f_104203_) * reach;
            holding.f_104204_ *= 1 - reach;
            holding.f_104205_ *= 1 - reach;
        } else {
            StimArmPose.pose(holding, forearm, right ? -1 : 1, frame);
        }
        model.f_103375_.m_104315_(model.f_102811_);
        model.f_103374_.m_104315_(model.f_102812_);
    }

}
