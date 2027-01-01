package lockdown;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

final class Stamina {
    static final int MAX_FATIGUE = 50;
    private static final double STEP = 1.0 / 20;
    private static final double EPSILON = 0.000001;
    private static final int STUMBLE_TICKS = 10;
    private static final UUID SPRINT_SPEED = UUID.fromString("75c96d9a-f5de-4440-8d35-c0f344345203");
    private static final UUID LANDING_SPEED = UUID.fromString("7da99d06-875a-48ba-bc81-b5030c30bac4");
    private static final int RUN_RAMP_TICKS = 60;
    private static final int RUN_GRACE_TICKS = 10;
    private static final int LANDING_TICKS = 9;
    private static final double VANILLA_SPRINT_SPEED = 5.612;
    private static final UUID EXERTION_SPEED = UUID.fromString("67cde0a7-6b13-4fc7-983a-7898a2936737");
    private static final UUID ADRENALINE_SPEED = UUID.fromString("52658703-684c-4405-8535-f84bd9f7d8f6");
    static final int HOPPER_JUMP_COST = 5;
    private final int jumpCost;
    final int maximum;
    private final boolean hunter;
    private final boolean canStumble;
    private final int recoveryDelay;
    private final double fatigueRecovery;
    private final double staminaRecovery;
    private double remaining;
    private double fatigue;
    boolean freeJump, cursed;
    private int cooldown;
    private int stumble;
    private boolean depleted;
    private boolean winded;
    private int runningTicks;
    private int idleTicks = RUN_GRACE_TICKS + 1;
    private int accelerationTicks;
    private long landingUntil;
    private boolean airborne;
    private long nextJump;
    private long currentTick;
    private Level level;
    private double lastX;
    private double lastZ;
    private final int pace;
    private HealthSync.StaminaHud sent = HealthSync.StaminaHud.HIDDEN;

    Stamina(boolean hunter) {
        this(hunter, !hunter, 1, 25);
    }

    Stamina(Lockdown.Role role, int pace) {
        this(role.hunter, role != Lockdown.Role.GUARD, pace, role == Lockdown.Role.HOPPER ? HOPPER_JUMP_COST : 25);
    }

    private Stamina(boolean hunter, boolean canStumble, int pace, int jumpCost) {
        this.jumpCost = jumpCost;
        this.pace = pace;
        this.hunter = hunter;
        this.canStumble = canStumble;
        maximum = hunter ? 220 : 200;
        remaining = maximum;
        recoveryDelay = (hunter ? 25 : 30) * pace;
        // Full breath recovery and the cooldown take 220 ticks for hunters and 280 for survivors.
        fatigueRecovery = MAX_FATIGUE / ((hunter ? 195.0 : 250.0) * pace);
        // Both reserves take 250 ticks to fill from empty.
        staminaRecovery = maximum / (250.0 * pace);
    }

    boolean locked() {
        return depleted || winded;
    }

    boolean abilitiesLocked() {
        return hunter && winded;
    }

    boolean stumbling() {
        return !hunter && stumble > 0;
    }

    void update(ServerPlayer player, int adrenaline, boolean mobilized, boolean recoveryBlocked, double recoveryRate, boolean strongerLanding) {
        double x = player.m_20185_();
        double z = player.m_20189_();
        boolean sameLevel = player.m_9236_() == level;
        double movement = sameLevel ? Math.hypot(x - lastX, z - lastZ) : 0;
        level = player.m_9236_();
        lastX = x;
        lastZ = z;

        boolean ground = player.m_20096_();
        long now = level.m_46467_();
        boolean mobile = !player.m_20159_() && !player.m_20069_() && !recoveryBlocked;
        if (!sameLevel || !mobile) {
            landingUntil = 0;
            airborne = false;
        } else if (ground && airborne) {
            landingUntil = now + LANDING_TICKS;
            airborne = false;
        } else if (!ground) {
            airborne = true;
        }

        boolean moving = movement >= 0.015 && movement < 2;
        boolean sprint = mobile && player.m_20142_() && !locked();
        boolean running = sprint && moving;
        if (!recoveryBlocked) advance(running, adrenaline, mobilized, recoveryRate);
        else pauseRun();
        if (locked() && player.m_20142_()) player.m_6858_(false);

        int ramp = hunter ? 9 : 5;
        if (running) accelerationTicks = Math.min(ramp, accelerationTicks + 1);
        else if (!sprint || ground && !moving) accelerationTicks = 0;
        double target = hunter ? 7.1 : 6.6;
        double walk = VANILLA_SPRINT_SPEED / 1.3;
        double speed = walk + (target - walk) * accelerationTicks / ramp;
        // The vanilla sprint modifier already supplies the first 30 percent.
        setSpeed(player, SPRINT_SPEED, sprint ? speed / VANILLA_SPRINT_SPEED - 1 : 0);
        setSpeed(player, LANDING_SPEED, ground && moving && now < landingUntil && !strongerLanding ? 0.10 : 0);

        double slowdown = slowdown();
        setSpeed(player, EXERTION_SPEED, slowdown);
        setSpeed(player, ADRENALINE_SPEED, adrenaline * 0.05);
        if (abilitiesLocked() || stumbling()) {
            var velocity = player.m_20184_();
            player.m_20334_(0, Math.min(0, velocity.f_82480_), 0);
        }
        sync(player, adrenaline);
    }

    void advance(boolean running, int adrenaline) {
        advance(running, adrenaline, false, 1);
    }

    private void advance(boolean running, int adrenaline, boolean mobilized, double recoveryRate) {
        if (stumble > 0) stumble--;
        if (running && !locked()) {
            remaining = Math.max(0, remaining - runningCost(runningTicks));
            runningTicks = Math.min(RUN_RAMP_TICKS, runningTicks + 1);
            idleTicks = 0;
            fatigue = Math.min(MAX_FATIGUE, fatigue + (1 - 0.1 * adrenaline) * (mobilized ? 0.85 : 1) * (cursed ? 1.20 : 1) * STEP);
            cooldown = recoveryDelay;
            if (remaining <= EPSILON) depleted = true;
            if (fatigue >= MAX_FATIGUE - EPSILON) {
                fatigue = MAX_FATIGUE;
                winded = true;
                depleted = remaining <= EPSILON;
                if (canStumble) stumble = STUMBLE_TICKS * pace;
            }
            return;
        }

        pauseRun();
        if (remaining <= EPSILON) depleted = true;
        if (fatigue > 0) {
            fatigue = Math.max(0, fatigue - fatigueRecovery * recoveryRate);
            if (fatigue < EPSILON) fatigue = 0;
            return;
        }
        if (cooldown > 0) {
            if (--cooldown == 0) winded = false;
            return;
        }
        remaining = Math.min(maximum, remaining + staminaRecovery * recoveryRate);
        if (remaining >= maximum - EPSILON) {
            remaining = maximum;
            depleted = false;
        }
    }

    static double runningCost(int ticks) {
        return (4 + 6 * Math.min(RUN_RAMP_TICKS, ticks) / (double) RUN_RAMP_TICKS) * STEP;
    }

    private void pauseRun() {
        if (idleTicks <= RUN_GRACE_TICKS && ++idleTicks > RUN_GRACE_TICKS) runningTicks = 0;
    }

    double slowdown() {
        if (abilitiesLocked()) return -1;
        if (stumbling()) return -0.75;
        return hunter ? 0 : -Math.max(0, (int) fatigue - 35) * 0.03;
    }

    boolean jumpReady(long now) {
        return now >= nextJump && !abilitiesLocked() && !stumbling() && (freeJump || remaining >= jumpCost);
    }

    boolean jump(ServerPlayer player, long now, int adrenaline) {
        if (!jumpReady(now)) return false;
        nextJump = now + 20;
        if (!freeJump) spend(player, jumpCost, adrenaline);
        return true;
    }

    void penalize(ServerPlayer player, int adrenaline) {
        spend(player, maximum * 0.5, adrenaline);
    }

    void addFatigue(int amount) {
        fatigue = Math.min(MAX_FATIGUE, fatigue + amount * (cursed ? 1.2 : 1));
        cooldown = recoveryDelay;
    }

    private void spend(ServerPlayer player, double amount, int adrenaline) {
        remaining = Math.max(0, remaining - amount);
        cooldown = recoveryDelay;
        if (remaining <= EPSILON) {
            depleted = true;
            player.m_6858_(false);
        }
        sync(player, adrenaline);
    }

    HealthSync.StaminaHud snapshot(int adrenaline) {
        return new HealthSync.StaminaHud(maximum, (int) Math.ceil(remaining - EPSILON),
                (int) Math.floor(fatigue + EPSILON), adrenaline, locked(), abilitiesLocked(), stumbling(), jumpReady(currentTick));
    }

    void sync(ServerPlayer player, int adrenaline) {
        currentTick = player.m_9236_().m_46467_();
        var hud = snapshot(adrenaline);
        if (!hud.equals(sent)) {
            sent = hud;
            HealthSync.stamina(player, hud);
        }
    }

    static void clearEffects(ServerPlayer player) {
        setSpeed(player, EXERTION_SPEED, 0);
        setSpeed(player, ADRENALINE_SPEED, 0);
        setSpeed(player, SPRINT_SPEED, 0);
        setSpeed(player, LANDING_SPEED, 0);
    }

    private static final double HUNTER_BASE_SPEED = 0.1;

    static void equalizeHunterBaseSpeed(ServerPlayer player) {
        var speed = player.m_21051_(Attributes.f_22279_);
        if (speed != null && speed.m_22115_() != HUNTER_BASE_SPEED) speed.m_22100_(HUNTER_BASE_SPEED);
    }

    static void setSpeed(ServerPlayer player, UUID id, double amount) {
        var speed = player.m_21051_(Attributes.f_22279_);
        if (speed == null) return;
        var current = speed.m_22111_(id);
        if (current != null) {
            if (current.m_22218_() == amount) return;
            speed.m_22120_(id);
        }
        if (amount != 0) {
            speed.m_22118_(new AttributeModifier(id, "Lockdown " + (id.equals(EXERTION_SPEED) ? "fatigue" :
                    id.equals(ADRENALINE_SPEED) ? "adrenaline" : "combat speed"),
                    amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }
}
