package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

public final class LobbyMusic {
    enum Track {
        SKYLINE("SKYLINE", "skyline", 179.99),
        NIGHTSHADE("rangerbts — nightshade", "nightshade", 124.99),
        BUBBLE_BLUE("MiatriSs — Bubble Blue (Instrumental)", "bubble_blue", 94.51),
        PLEASE_HOLD("please hold", "please_hold", 103.99),
        STARGAZE("tohomoko — Stargaze", "stargaze", 204.91),
        FRIDAY("Uglyburger0 — Friday Theme", "shop_friday", 81.74),
        MONDAY("Uglyburger0 — Monday Theme", "shop_monday", 81.76),
        END_WORLD("Sink Saiko — the end of the world", "shop_end_world", 154.37),
        SELF_HARM("Sink Saiko — self harm", "shop_self_harm", 187.51),
        ROYAL_FLUSH("Axosun — Royal Flush", "shop_royal_flush", 136.07),
        COLLECTING("Axosun, Chaotune — collecting ur data", "shop_collecting", 64.06),
        FLOPPY("Axosun, CactusTeam — Floppy Shoppy", "shop_floppy", 88.05),
        BOSSA("Axosun, nicopatty — bossa lullaby", "shop_bossa", 82.9),
        SPRING("rangerbts — spring things", "shop_spring", 135.16),
        LUDILISHCHE("Лудилище OST", "shop_ludilishche", 112.17),
        HOKMA("Lobotomy Corporation OST — Hokma Suppression Sephirah Meltdown Theme", "shop_hokma", 388.94),
        MR_KILL("Sewerslvt — Mr. Kill Myself", "shop_mr_kill", 471.64),
        THURSDAY("Uglyburger0 — Thursday Theme", "shop_thursday", 81.74);

        final String title;
        final ResourceLocation sound;
        final ResourceLocation file;
        final double seconds;

        Track(String title, String path, double seconds) {
            this.seconds = seconds;
            this.title = title;
            this.sound = new ResourceLocation("lockdown", "lobby." + path);
            this.file = new ResourceLocation("lockdown", "sounds/lobby/" + path + ".ogg");
        }

        boolean enabled() {
            return available() && (LobbyPreferences.get().disabledTracks & (1 << ordinal())) == 0;
        }

        boolean hasRecording() {
            return Minecraft.m_91087_().m_91098_().m_213713_(file).isPresent();
        }

        boolean available() {
            return hasRecording()
                    && (ordinal() < FRIDAY.ordinal() || SharedShop.owns("music:" + name().toLowerCase(java.util.Locale.ROOT)));
        }
    }

    private static int next;
    private static int grace;
    private static volatile LobbySound playing;
    private static double offset;
    private static long started;
    private static Track preview;
    private static long previewEnd;

    static void preview(Track track) {
        var client = Minecraft.m_91087_();
        boolean stop = preview == track;
        skip(client);
        if (stop || !track.hasRecording()) return;
        preview = track;
        previewEnd = LobbyTransition.now() + 20000;
        play(client, track);
    }

    static void endPreview() {
        if (preview != null) skip(Minecraft.m_91087_());
    }

    static boolean previewing(Track track) { return preview == track; }

    static double progress() {
        var current = playing;
        if (current == null) return 0;
        return Math.min(1, (current.offset + (LobbyTransition.now() - started) / 1000.0) / current.track.seconds);
    }

    static void seek(Minecraft client, double fraction) {
        if (playing == null || preview != null) return;
        offset = Math.max(0, Math.min(.995, fraction)) * playing.track.seconds;
        stop(client, true);
        tick(client, true);
    }

    public static double streamOffset(ResourceLocation file) {
        var current = playing;
        return current != null && file.equals(current.m_5891_().m_119790_()) ? current.offset : 0;
    }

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
        if (resume && preview == null) next = playing.track.ordinal();
        preview = null;
        playing = null;
        grace = 0;
    }

    static void tick(Minecraft client, boolean inLobby) {
        client.m_91397_().m_120186_();
        if (!inLobby) {
            stop(client, true);
            return;
        }
        if (LobbyPreferences.get().volume == 0
                || client.f_91066_.m_92147_(SoundSource.MASTER) == 0
                || client.f_91066_.m_92147_(SoundSource.MUSIC) == 0) {
            stop(client, true);
            return;
        }
        var manager = client.m_91106_();
        if (preview != null && LobbyTransition.now() >= previewEnd) stop(client, false);
        if (playing != null && (grace-- > 0 || manager.m_120403_(playing))) return;
        preview = null;
        playing = null;
        Track[] tracks = Track.values();
        for (int i = 0; i < tracks.length; i++) {
            Track track = tracks[next];
            next = (next + 1) % tracks.length;
            if (!track.enabled()) continue;
            play(client, track);
            return;
        }
    }

    private static void play(Minecraft client, Track track) {
        playing = new LobbySound(track, offset);
        offset = 0;
        started = LobbyTransition.now();
        client.m_91106_().m_120367_(playing);
        grace = 20;
    }

    private static final class LobbySound extends AbstractTickableSoundInstance {
        final Track track;

        final double offset;

        LobbySound(Track track, double offset) {
            super(SoundEvent.m_262824_(track.sound), SoundSource.MUSIC, RandomSource.m_216327_());
            this.track = track;
            this.offset = offset;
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
