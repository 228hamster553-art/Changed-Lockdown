package lockdown;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;

final class HitParticles {
    private static final DustParticleOptions BLOOD = new DustParticleOptions(new Vector3f(.88f, .035f, .045f), 1.05f);
    private static final DustParticleOptions CONTESTED = new DustParticleOptions(new Vector3f(.66f, .11f, .15f), .8f);
    private static final DustParticleOptions ARMOR = new DustParticleOptions(new Vector3f(.9f, .92f, .96f), .85f);

    static void health(ServerPlayer target, Entity attacker, int segments) {
        burst(target, attacker, BLOOD, segments > 1 ? 18 : 12, .27, .12);
    }

    static void contested(ServerPlayer target, Entity attacker) {
        burst(target, attacker, CONTESTED, 7, .18, .07);
    }

    static void armor(ServerPlayer target, Entity attacker) {
        burst(target, attacker, ARMOR, 8, .26, .13);
    }

    private static void burst(ServerPlayer target, Entity attacker, DustParticleOptions particle,
                              int count, double spread, double speed) {
        var chest = target.m_20182_().m_82520_(0, target.m_20206_() * .63, 0);
        if (attacker != null && attacker != target) {
            var toward = attacker.m_20182_().m_82546_(target.m_20182_());
            chest = chest.m_82549_(toward.m_82492_(1, 0, 1).m_82541_().m_82490_(target.m_20205_() * .4));
        }
        ((ServerLevel) target.m_9236_()).m_8767_(particle, chest.f_82479_, chest.f_82480_, chest.f_82481_,
                count, spread, spread * .8, spread, speed);
    }

    private HitParticles() {}
}
