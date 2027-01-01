package lockdown;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public final class RunClient {
    private static LocalPlayer previous;
    private static double heading;
    private static boolean following;

    public static boolean held() {
        var client = Minecraft.m_91087_();
        if (client.f_91080_ != null) return false;
        var binding = client.f_91066_.f_92091_;
        if (binding.m_90862_()) return false;
        var key = InputConstants.m_84851_(binding.m_90865_());
        long window = client.m_91268_().m_85439_();
        if (key.m_84868_() == InputConstants.Type.MOUSE)
            return GLFW.glfwGetMouseButton(window, key.m_84873_()) == GLFW.GLFW_PRESS;
        return key.m_84868_() == InputConstants.Type.KEYSYM
                ? InputConstants.m_84830_(window, key.m_84873_()) : binding.m_90857_();
    }

    public static Vec3 steer(LocalPlayer player, Vec3 input) {
        double speed = Math.hypot(input.f_82479_, input.f_82481_);
        if (previous != player || HealthSync.clientStamina().maximum() == 0 || !player.m_20142_()
                || !held() || speed < 0.001) {
            previous = player;
            following = false;
            return input;
        }
        double yaw = Math.toRadians(player.m_146908_());
        double desired = Math.atan2(-input.f_82479_, input.f_82481_) + yaw;
        if (!following) heading = desired;
        following = true;
        double delta = Math.IEEEremainder(desired - heading, Math.PI * 2);
        double turn = Math.toRadians(HealthSync.clientProfile().team().equals("Образец") ? 20 : 32);
        heading += Math.max(-turn, Math.min(turn, delta));
        player.f_20883_ += (float) Math.IEEEremainder(Math.toDegrees(heading) - player.f_20883_, 360);
        double relative = heading - yaw;
        double magnitude = Math.min(1, speed);
        return new Vec3(-Math.sin(relative) * magnitude, input.f_82480_, Math.cos(relative) * magnitude);
    }

    private RunClient() {}
}
