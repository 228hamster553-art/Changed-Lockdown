package lockdown;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;

public final class ProfilePose {
    private static LivingEntity subject;
    private static Lockdown.Role role;

    static void begin(LivingEntity entity, Lockdown.Role pose) {
        subject = entity;
        role = pose;
    }

    static void end() {
        subject = null;
        role = null;
    }

    public static boolean showing(LivingEntity entity) { return subject == entity; }

    public static void apply(LivingEntity entity, PlayerModel<?> model) {
        if (entity != subject || role == null) return;
        var right = model.f_102811_;
        var left = model.f_102812_;
        switch (role) {
            case LAB_ASSISTANT -> {
                right.f_104203_ = -1.42f;
                right.f_104204_ = -.28f;
                left.f_104203_ = -.32f;
            }
            case GUARD -> {
                right.f_104203_ = -.31f;
                right.f_104205_ = .30f;
                left.f_104203_ = -.55f;
                left.f_104204_ = .53f;
            }
            case MEDIC -> {
                right.f_104203_ = -.89f;
                left.f_104203_ = -.65f;
            }
            case MELODY -> {
                left.f_104203_ = -1.23f;
                left.f_104205_ = -.34f;
            }
            case CURSED -> {
                right.f_104203_ = -.7f;
                right.f_104204_ = -.48f;
            }
            case ENGINEER -> {
                right.f_104203_ = -1.07f;
                left.f_104203_ = -1.07f;
            }
            default -> { return; }
        }
        model.f_103375_.m_104315_(right);
        model.f_103374_.m_104315_(left);
    }

    private ProfilePose() {}
}
