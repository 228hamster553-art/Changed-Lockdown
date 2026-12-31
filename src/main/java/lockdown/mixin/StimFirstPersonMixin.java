package lockdown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import lockdown.StimVisuals;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ItemInHandRenderer.class, remap = false)
abstract class StimFirstPersonMixin {
    @Shadow @Final private EntityRenderDispatcher f_109306_;

    @Shadow public abstract void m_269530_(LivingEntity owner, ItemStack stack, ItemDisplayContext display,
                                          boolean left, PoseStack pose, MultiBufferSource buffers, int light);

    @Inject(method = "m_109371_", at = @At("HEAD"), cancellable = true)
    private void lockdown$drawInjection(AbstractClientPlayer player, float partialTick, float pitch,
            InteractionHand hand, float swing, ItemStack stack, float equipped, PoseStack pose,
            MultiBufferSource buffers, int light, CallbackInfo callback) {
        var frame = StimVisuals.frame(player);
        if (frame == null || player.m_20145_()) return;
        if (frame.assisting() && hand != frame.hand()) { callback.cancel(); return; }
        var main = player.m_5737_();
        var arm = hand == InteractionHand.MAIN_HAND ? main
                : main == HumanoidArm.RIGHT ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        boolean right = arm == HumanoidArm.RIGHT;
        boolean injecting = hand == frame.hand();
        float side = right ? 1 : -1;
        float lift = frame.lift();
        var wrist = wrist(side, injecting, frame);

        var renderer = (PlayerRenderer) f_109306_.m_114382_(player);
        pose.m_85836_();
        pose.m_252880_(wrist.x, wrist.y, wrist.z);
        pose.m_252781_(Axis.f_252403_.m_252977_(side * (injecting ? 29 : 64) * lift));
        pose.m_252781_(Axis.f_252529_.m_252977_(-74));
        // Move the vanilla arm's wrist to the origin before applying the reach.
        pose.m_252880_(side * 5 / 16, -12 / 16f, 0);
        if (right) renderer.m_117770_(pose, buffers, light, player);
        else renderer.m_117813_(pose, buffers, light, player);
        pose.m_85849_();

        if (injecting) {
            pose.m_85836_();
            var forearm = wrist(-side, false, frame);
            var target = new Vector3f(0, -0.11f, -0.095f - (1 - frame.press()) * 0.12f);
            new Quaternionf().rotateZ((float) Math.toRadians(-side * 64 * lift))
                    .rotateX((float) Math.toRadians(-74)).transform(target);
            target.add(forearm);
            if (frame.assisting()) target.set(wrist.x, wrist.y, wrist.z - 0.21f);
            StimVisuals.placeSyringe(pose, wrist, target, new Vector3f(0, -1, 0), frame, 0.52f);
            m_269530_(player, frame.syringe(), ItemDisplayContext.NONE, false, pose, buffers, light);
            pose.m_85849_();
        }
        callback.cancel();
    }

    private static Vector3f wrist(float side, boolean injecting, StimVisuals.Frame frame) {
        float lift = frame.lift();
        float x = side * (0.50f - (injecting ? 0.39f : 0.55f) * lift);
        float y = injecting ? -0.57f + 0.39f * lift - 0.10f * frame.press() : -0.62f + 0.23f * lift;
        return new Vector3f(x, y, injecting ? -0.74f - (frame.assisting() ? frame.press() * 0.23f : 0) : -0.80f);
    }
}
