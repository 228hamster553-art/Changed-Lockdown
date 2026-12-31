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
    private int stationary;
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
        maximum = hunter ? 110 : 100;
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

    void update(ServerPlayer player, int adrenaline, boolean mobilized, boolean recoveryBlocked, double recoveryRate) {
        double x = player.m_20185_();
        double z = player.m_20189_();
        double movement = player.m_9236_() == level ? Math.hypot(x - lastX, z - lastZ) : 0;
        level = player.m_9236_();
        lastX = x;
        lastZ = z;

        boolean sprint = player.m_20142_() && !player.m_20159_();
        if (!sprint || movement >= 0.015) stationary = 0;
        else stationary++;
        if (!recoveryBlocked) advance(sprint && stationary < 3, adrenaline, mobilized, recoveryRate);
        if (locked() && player.m_20142_()) player.m_6858_(false);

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
            remaining = Math.max(0, remaining - 10 * STEP);
            fatigue = Math.min(MAX_FATIGUE, fatigue + (1 - 0.1 * adrenaline) * (mobilized ? 0.85 : 1) * (cursed ? 1.20 : 1) * STEP);
            cooldown = recoveryDelay;
            if (fatigue >= MAX_FATIGUE - EPSILON) {
                fatigue = MAX_FATIGUE;
                winded = true;
                depleted = remaining <= EPSILON;
                if (canStumble) stumble = STUMBLE_TICKS * pace;
            }
            return;
        }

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
