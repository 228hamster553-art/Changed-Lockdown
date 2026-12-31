package lockdown;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;

public final class RoleTitle {
    private static final String SURVIVOR = "Вы выживший", ESCAPE = "Сбегите из комплекса";
    private static final String SPECIMEN = "Вы образец", HUNT = "Найдите и убейте всех выживших";
    private static final String MIMIC = "Вы мимик", INFILTRATE = "Постарайтесь скрытно убить каждого выжившего";
    private static final int HUNTER_COLOR = 0xc13e3e;
    private static final int SURVIVOR_COLOR = 0x41b360;
    private static final int ROLE_HOLD = 35;
    private static final int FADE = 5;
    static final int TASK_AT = ROLE_HOLD + FADE * 2 + 10;

    private RoleTitle() {}

    static void show(ServerPlayer player, Lockdown.Role role, boolean task) {
        String message = switch (role) {
            case MIMIC -> task ? INFILTRATE : MIMIC;
            case LAB_ASSISTANT, GUARD, MEDIC, MELODY, ENGINEER, CURSED -> task ? ESCAPE : SURVIVOR;
            default -> task ? HUNT : SPECIMEN;
        };
        clear(player);
        player.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(FADE, task ? 55 : ROLE_HOLD, FADE));
        player.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(Component.m_237113_(message)
                .m_130938_(style -> style.m_178520_(role.hunter ? HUNTER_COLOR : SURVIVOR_COLOR))));
    }

    public static String layoutText(String title) {
        return switch (title) {
            case MIMIC, INFILTRATE -> INFILTRATE;
            case SPECIMEN, HUNT -> HUNT;
            case SURVIVOR, ESCAPE -> ESCAPE;
            default -> "";
        };
    }

    static void clear(ServerPlayer player) {
        player.f_8906_.m_9829_(new ClientboundClearTitlesPacket(true));
    }
}
