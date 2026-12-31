package lockdown;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class StimVisuals {
    private static final long RECOVERY = 220_000_000L;
    private static final Map<UUID, Playback> PLAYING = new HashMap<>();

    private record Playback(InteractionHand hand, long began, long finished, boolean medical, boolean assisting) {
        boolean expired(long now) {
            return finished == 0 ? now - began > 3_000_000_000L : now - finished >= RECOVERY;
        }
    }

    public record Frame(InteractionHand hand, float lift, float press, boolean empty, boolean medical, boolean assisting) {
        public HumanoidArm arm(LivingEntity entity) {
            var main = entity.m_5737_();
            return hand == InteractionHand.MAIN_HAND ? main
                    : main == HumanoidArm.RIGHT ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        }

        public ItemStack syringe() {
            var filled = medical ? RoundItems.MEDIC_SYRINGE : RoundItems.STIMULANT;
            var spent = medical ? RoundItems.EMPTY_SYRINGE : RoundItems.EMPTY_STIMULANT;
            return new ItemStack((empty ? spent : filled).get());
        }
    }

    private StimVisuals() {}

    static void scene(StimInjection.Scene scene) {
        long now = System.nanoTime();
        PLAYING.values().removeIf(playback -> playback.expired(now));
        switch (scene.animation()) {
            case START -> PLAYING.put(scene.player(), new Playback(scene.hand(), now, 0, scene.medical(), scene.assisting()));
            case FINISH -> PLAYING.computeIfPresent(scene.player(),
                    (id, current) -> new Playback(current.hand, current.began, now, current.medical, current.assisting));
            case CANCEL -> PLAYING.remove(scene.player());
        }
    }

    static void clear() {
        PLAYING.clear();
    }

    public static Frame frame(LivingEntity entity) {
        var playback = PLAYING.get(entity.m_20148_());
        long now = System.nanoTime();
        if (playback == null || playback.expired(now)) return null;
        if (playback.finished != 0) {
            return new Frame(playback.hand, 1 - ease((now - playback.finished) / (float) RECOVERY), 0, true, playback.medical, playback.assisting);
        }
        float seconds = (now - playback.began) * 1.0e-9f;
        float lift = ease(seconds / 0.30f);
        float press = ease((seconds - 0.30f) / 0.18f) * (1 - ease((seconds - 1.18f) / 0.17f));
        return new Frame(playback.hand, lift, press, false, playback.medical, playback.assisting);
    }

    public static void placeSyringe(PoseStack pose, Vector3f wrist, Vector3f contact,
                                    Vector3f idleDirection, Frame frame, float scale) {
        // Both models have the same origin and needle tip along their negative Y axis.
        float needleLength = (8f - 1.88f) / 16 * scale;
        var tip = new Vector3f(idleDirection).mul(needleLength).add(wrist)
                .lerp(contact, frame.lift());
        var direction = new Vector3f(tip).sub(wrist);
        if (direction.lengthSquared() < 0.00001f) direction.set(idleDirection);
        direction.normalize();
        var grip = new Vector3f(tip).fma(-needleLength, direction);
        pose.m_252880_(grip.x, grip.y, grip.z);
        pose.m_252781_(new Quaternionf().rotationTo(0, -1, 0, direction.x, direction.y, direction.z));
        pose.m_85841_(scale, scale, scale);
    }

    private static float ease(float time) {
        time = Math.max(0, Math.min(1, time));
        return time * time * (3 - 2 * time);
    }
}
