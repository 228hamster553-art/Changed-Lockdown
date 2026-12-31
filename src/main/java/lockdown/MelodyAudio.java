package lockdown;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

final class MelodyAudio {
    private static final Map<UUID, Boombox> PLAYING = new HashMap<>();

    private MelodyAudio() {}

    static void receive(MelodyState.Audio message) {
        var client = Minecraft.m_91087_();
        var current = PLAYING.remove(message.player());
        if (current != null) client.m_91106_().m_120399_(current);
        if (!message.active() || client.f_91073_ == null) return;
        var id = new ResourceLocation("lockdown", message.track().sound());
        if (client.m_91106_().m_120384_(id) == null) return;
        var audio = new Boombox(message.player(), id);
        PLAYING.put(message.player(), audio);
        client.m_91106_().m_120367_(audio);
    }

    static void clear() {
        var sounds = Minecraft.m_91087_().m_91106_();
        PLAYING.values().forEach(sounds::m_120399_);
        PLAYING.clear();
    }

    private static final class Boombox extends AbstractTickableSoundInstance {
        private final UUID owner;
        private int absent;

        Boombox(UUID owner, ResourceLocation resource) {
            super(SoundEvent.m_262824_(resource), SoundSource.RECORDS, RandomSource.m_216327_());
            this.owner = owner;
            f_119573_ = 0.62f;
            f_119578_ = true;
            m_7788_();
        }

        @Override public void m_7788_() {
            var level = Minecraft.m_91087_().f_91073_;
            var player = level == null ? null : level.m_46003_(owner);
            if (player == null) {
                if (++absent > 8) {
                    m_119609_();
                    PLAYING.remove(owner, this);
                }
                return;
            }
            absent = 0;
            f_119575_ = player.m_20185_();
            f_119576_ = player.m_20186_() + 1;
            f_119577_ = player.m_20189_();
        }
    }
}
