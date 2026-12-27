package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

final class LobbyMusic {
    enum Track {
        SKYLINE("SKYLINE", "skyline"),
        NIGHTSHADE("rangerbts — nightshade", "nightshade"),
        BUBBLE_BLUE("MiatriSs — Bubble Blue (Instrumental)", "bubble_blue"),
        PLEASE_HOLD("please hold", "please_hold"),
        STARGAZE("tohomoko — Stargaze", "stargaze");

        final String title;
        final ResourceLocation sound;

        Track(String title, String path) {
            this.title = title;
            this.sound = new ResourceLocation("lockdown", "lobby." + path);
        }

        boolean enabled() {
            return (LobbyPreferences.get().disabledTracks & (1 << ordinal())) == 0;
        }
    }

    private static int next;
    private static int grace;
    private static LobbySound playing;

    static Track current() {
        return playing == null ? null : playing.track;
    }

    static void toggle(Track track) {
        var preferences = LobbyPreferences.get();
        preferences.disabledTracks ^= 1 << track.ordinal();
        preferences.save();
        if (current() == track && !track.enabled()) skip(Minecraft.m_91087_());
    }

    static void skip(Minecraft client) {
        stop(client, false);
    }

    private static void stop(Minecraft client, boolean resume) {
        if (playing == null) return;
        client.m_91106_().m_120399_(playing);
        if (resume) next = playing.track.ordinal();
        playing = null;
        grace = 0;
    }

    static void tick(Minecraft client, boolean inLobby) {
        if (!inLobby) {
            stop(client, true);
            return;
        }
        client.m_91397_().m_120186_();
        if (LobbyPreferences.get().volume == 0
                || client.f_91066_.m_92147_(SoundSource.MASTER) == 0
                || client.f_91066_.m_92147_(SoundSource.MUSIC) == 0) {
            stop(client, true);
            return;
        }
        var manager = client.m_91106_();
        if (playing != null && (grace-- > 0 || manager.m_120403_(playing))) return;
        playing = null;
        Track[] tracks = Track.values();
        for (int i = 0; i < tracks.length; i++) {
            Track track = tracks[next];
            next = (next + 1) % tracks.length;
            if (!track.enabled()) continue;
            playing = new LobbySound(track);
            manager.m_120367_(playing);
            grace = 20;
            return;
        }
    }

    private static final class LobbySound extends AbstractTickableSoundInstance {
        final Track track;

        LobbySound(Track track) {
            super(SoundEvent.m_262824_(track.sound), SoundSource.MUSIC, RandomSource.m_216327_());
            this.track = track;
            f_119582_ = true;
            f_119580_ = SoundInstance.Attenuation.NONE;
            m_7788_();
        }

        @Override
        public void m_7788_() {
            f_119573_ = LobbyPreferences.get().volume / 100F;
        }
    }

    private LobbyMusic() {}
}
