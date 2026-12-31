package lockdown;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector3f;

public final class StimArmPose {
    private static final float WRIST = 8.5f / 16;

    private StimArmPose() {}

    public static Vector3f wrist(ModelPart arm) {
        return point(arm, WRIST, 0);
    }

    public static Vector3f contact(ModelPart forearm, float press) {
        // The top face is at -2/16 in model coordinates. At full press the tip is just inside it.
        return point(forearm, 5.7f / 16, -0.098f - (1 - press) * 0.13f);
    }

    public static Vector3f idleNeedleDirection(ModelPart arm) {
        return point(arm, WRIST, 1).sub(wrist(arm)).normalize();
    }

    public static void pose(ModelPart holding, ModelPart forearm, float side, StimVisuals.Frame frame) {
        float lift = frame.lift();
        forearm.f_104203_ += (-1.05f - forearm.f_104203_) * lift;
        forearm.f_104204_ += (-side * 0.68f - forearm.f_104204_) * lift;
        forearm.f_104205_ *= 1 - lift;

        var aim = contact(forearm, frame.press()).add(side * 0.03f, -0.28f, 0.03f)
                .sub(holding.f_104200_ / 16, holding.f_104201_ / 16, holding.f_104202_ / 16)
                .normalize();
        float pitch = (float) Math.asin(Math.max(-1, Math.min(1, aim.z)));
        float roll = (float) Math.atan2(-aim.x, aim.y);
        holding.f_104203_ += (pitch - holding.f_104203_) * lift;
        holding.f_104204_ *= 1 - lift;
        holding.f_104205_ += (roll - holding.f_104205_) * lift;
    }

    private static Vector3f point(ModelPart arm, float y, float z) {
        var pose = new PoseStack();
        arm.m_104299_(pose);
        return pose.m_85850_().m_252922_().transformPosition(new Vector3f(0, y, z));
    }
}
