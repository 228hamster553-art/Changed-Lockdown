package lockdown;

import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

final class RoundStatus {
    static final int STUN_AMPLIFIER = 6;

    static boolean stunned(LivingEntity entity) {
        var effect = entity.m_21124_(MobEffects.f_19597_);
        return effect != null && effect.m_19564_() >= STUN_AMPLIFIER;
    }

    private RoundStatus() {}
}
