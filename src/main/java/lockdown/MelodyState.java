package lockdown;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;

final class MelodyState {
    private final int pace;

    MelodyState(int pace) { this.pace = pace; }

    int window() { return difficulty.window * pace; }

    static final int LEAD = 48; // Rhythm time is measured in thirds of a server tick.
    static final int SWITCH_DELAY = 5 * 20;
    static final int MAX_COMBO = 20;
    static final int DEFAULT_RADIUS = 20;

    enum Track {
        SPEED("Ускорение", 0.10, 0), SLOW("Замедление", 0.075, 30),
        RECHARGE("Перезарядка", 0.50, 20), STAMINA("Стамина", 0.50, 12.5);

        final String label;
        final double strength;
        final double radius;

        Track(String label, double strength, double radius) {
            this.label = label;
            this.strength = strength;
            this.radius = radius;
        }

        double radius(int speedRadius, Difficulty difficulty) {
            return (this == SPEED ? speedRadius : radius) + (difficulty == Difficulty.HARD ? 5 : 0);
        }

        String sound() {
            return "melody." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    enum Difficulty {
        EASY("Легко", 1, 72, 9), MEDIUM("Средне", 1.25, 48, 7), HARD("Тяжело", 1.5, 32, 6);

        final String label;
        final double multiplier;
        final int spacing;
        final int window;

        Difficulty(String label, double multiplier, int spacing, int window) {
            this.label = label;
            this.multiplier = multiplier;
            this.spacing = spacing;
            this.window = window;
        }
    }

    static final class Aura {
        double speed, recovery, cooldown, credit;

        void clearEffects() { speed = recovery = cooldown = 0; }

        void apply(Track track, boolean hunter, double strength) {
            switch (track) {
                case SPEED -> { if (!hunter) speed = Math.max(speed, strength); }
                case SLOW -> { if (hunter) speed = Math.min(speed, -strength); }
                case RECHARGE -> { if (!hunter) cooldown = Math.max(cooldown, strength); }
                case STAMINA -> recovery = hunter ? Math.min(recovery, -strength / 5) : Math.max(recovery, strength);
            }
        }

        int extraCooldownTicks() {
            if (cooldown == 0) { credit = 0; return 0; }
            credit += cooldown;
            int extra = (int) (credit + 1.0e-9);
            credit = Math.max(0, credit - extra);
            return extra;
        }
    }

    Track track = Track.SPEED;
    Difficulty difficulty = Difficulty.EASY;
    int speedRadius = DEFAULT_RADIUS;
    boolean playing;
    long starts, ready;
    int seed, next, combo, feedback, revision;
    Hud sent = Hud.EMPTY;

    double strength() {
        return playing ? track.strength * difficulty.multiplier * Math.min(combo, MAX_COMBO) / MAX_COMBO : 0;
    }

    static int noteAt(Difficulty difficulty, int index) { return LEAD + index * difficulty.spacing; }

    static int button(int seed, int index) {
        int bits = seed + index * 0x9e3779b9;
        bits ^= bits >>> 16;
        bits *= 0x45d9f3b;
        return (bits >>> 24) & 1;
    }

    int elapsed(long now) { return (int) Math.max(0, now - starts) * 3; }

    void begin(long now, int pattern) {
        playing = true;
        starts = now;
        ready = now + SWITCH_DELAY;
        seed = pattern;
        next = combo = feedback = 0;
        revision++;
    }

    void stop(long now) {
        playing = false;
        ready = now + SWITCH_DELAY;
        next = combo = feedback = 0;
        revision++;
    }

    void expire(int time) {
        if (time > noteAt(difficulty, next) + window()) {
            next = Math.max(next + 1, (time - LEAD - window() - 1) / difficulty.spacing + 1);
            result(false);
        }
    }

    void hit(int key, int time) {
        expire(time);
        int delta = time - noteAt(difficulty, next);
        if (Math.abs(delta) <= window()) {
            result(button(seed, next++) == key);
        } else {
            result(false);
        }
    }

    private void result(boolean success) {
        combo = success ? Math.min(combo + 1, 9999) : 0;
        feedback = success ? 1 : -1;
        revision++;
    }

    record Hud(boolean active, Track track, Difficulty difficulty, int radius, int cooldown, int seed,
               int elapsed, int next, int combo, int feedback, int revision, int hunters, int distance) {
        static final Hud EMPTY = new Hud(false, Track.SPEED, Difficulty.EASY, DEFAULT_RADIUS, 0, 0, 0, 0, 0, 0, 0, 0, -1);

        void write(FriendlyByteBuf buffer) {
            buffer.writeBoolean(active);
            buffer.m_130068_(track);
            buffer.m_130068_(difficulty);
            for (int value : new int[]{radius, cooldown, seed, elapsed, next, combo, feedback, revision, hunters, distance}) {
                buffer.m_130130_(value);
            }
        }

        static Hud read(FriendlyByteBuf b) {
            return new Hud(b.readBoolean(), b.m_130066_(Track.class), b.m_130066_(Difficulty.class),
                    b.m_130242_(), b.m_130242_(), b.m_130242_(), b.m_130242_(), b.m_130242_(),
                    b.m_130242_(), b.m_130242_(), b.m_130242_(), b.m_130242_(), b.m_130242_());
        }
    }

    record Audio(UUID player, boolean active, Track track) {
        void write(FriendlyByteBuf buffer) {
            buffer.m_130077_(player);
            buffer.writeBoolean(active);
            buffer.m_130068_(track);
        }

        static Audio read(FriendlyByteBuf b) {
            return new Audio(b.m_130259_(), b.readBoolean(), b.m_130066_(Track.class));
        }
    }
}
