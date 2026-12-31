package lockdown;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class HunterLunge {
    private static final double STRIKE_REACH = 0.85;
    private static final double STRIKE_WIDTH = 0.5;
    private static final double MAX_TARGET_STEP = 1.0;
    final HunterAbility.Skill skill;
    private final Map<UUID, Vec3> previousTargets = new HashMap<>();
    private final Vec3 forward;
    private final double stepLength;
    private int steps;
    boolean hit;
    ServerPlayer grabTarget;

    HunterLunge(ServerPlayer hunter, HunterAbility.Skill skill) {
        this(hunter, skill, skill == HunterAbility.Skill.GRAB ? 1 : 2);
    }

    HunterLunge(ServerPlayer hunter, HunterAbility.Skill skill, double distance) {
        this.skill = skill;
        steps = skill == HunterAbility.Skill.GRAB ? 4 : 6;
        stepLength = distance / steps;
        double yaw = Math.toRadians(hunter.m_146908_());
        forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    HealthSync.LungeMotion motion() {
        return new HealthSync.LungeMotion(forward.f_82479_ * stepLength, forward.f_82481_ * stepLength, steps);
    }

    boolean finished() {
        return steps == 0;
    }

    ServerPlayer advance(ServerPlayer hunter, List<ServerPlayer> targets) {
        Vec3 start = hunter.m_20182_();
        hunter.m_6478_(MoverType.SELF, forward.m_82490_(stepLength));
        Vec3 end = hunter.m_20182_();
        double travel = Math.max(0, end.m_82546_(start).m_82526_(forward));
        if (travel + 0.02 < stepLength) steps = 0;
        else steps--;
        if (hit || grabTarget != null) return null;

        Vec3 origin = start.m_82520_(0, hunter.m_20206_() / 2, 0);
        boolean strike = skill == HunterAbility.Skill.STRIKE;
        Vec3 reach = origin.m_82549_(forward.m_82490_(travel + (strike ? STRIKE_REACH : 0.2)))
                .m_82520_(0, end.f_82480_ - start.f_82480_, 0);
        double near = Double.POSITIVE_INFINITY;
        ServerPlayer closest = null;
        for (ServerPlayer target : targets) {
            Vec3 current = target.m_20182_();
            Vec3 previous = strike ? previousTargets.put(target.m_20148_(), current) : null;
            if (current.m_82546_(start).m_82526_(forward) < 0) continue;
            Vec3 from = origin;
            if (previous != null && previous.m_82557_(current) <= MAX_TARGET_STEP * MAX_TARGET_STEP) {
                // In the target's current frame, sweep both players' movement over the same tick.
                from = origin.m_82549_(current.m_82546_(previous));
            }
            var bounds = strike ? target.m_20191_().m_82377_(STRIKE_WIDTH, 0.35, STRIKE_WIDTH)
                    : target.m_20191_().m_82377_(0.33, 0.1, 0.33);
            var contact = bounds.m_82390_(from) ? from : bounds.m_82371_(from, reach).orElse(null);
            if (contact == null) continue;
            double distance = origin.m_82557_(current.m_82520_(0, hunter.m_20206_() / 2, 0));
            if (!strike) distance = origin.m_82557_(contact);
            if (distance >= near || !hunter.m_142582_(target)) continue;
            if (strike && blocked(hunter, target)) continue;
            closest = target;
            near = distance;
        }
        return closest;
    }

    private static boolean blocked(ServerPlayer hunter, ServerPlayer target) {
        var path = new ClipContext(hunter.m_20191_().m_82399_(), target.m_20191_().m_82399_(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, hunter);
        return hunter.m_9236_().m_45547_(path).m_6662_() == HitResult.Type.BLOCK;
    }
}
