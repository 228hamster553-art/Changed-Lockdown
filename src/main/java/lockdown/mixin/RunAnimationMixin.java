package lockdown.mixin;

import lockdown.RunAnimation;
import net.ltxprogrammer.changed.client.renderer.model.AdvancedHumanoidModel;
import net.ltxprogrammer.changed.entity.ChangedEntity;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AdvancedHumanoidModel.class, remap = false)
abstract class RunAnimationMixin {
    @Shadow @Final protected ModelPart rootModelPart;

    @Inject(method = "setupAnim(Lnet/ltxprogrammer/changed/entity/ChangedEntity;FFFFF)V", at = @At("TAIL"))
    private void lockdown$animate(ChangedEntity entity, float limb, float speed, float age, float yaw, float pitch,
                                  CallbackInfo ci) {
        RunAnimation.apply(entity, rootModelPart);
    }
}
