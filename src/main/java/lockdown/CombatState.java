package lockdown;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

final class CombatState {
    private static final UUID SPEED = UUID.fromString("6e1d3acc-357d-4c22-85c1-a65673a797bc");
    int shield;
    final int maxShield;
    int unstable;
    long invulnerableUntil;
    long escapeUntil;
    boolean crawl;
    long mobilizedUntil, intoxicatedUntil, invertedUntil, itemStimUntil;
    long healingUntil, nextHealing;
    UUID batonToken;
    int batonHits;
    long batonUntil, batonSwingAt, personalBoostUntil, dutyUntil;
    long strikeLockedUntil, concussionUntil, blurredUntil, knockedOutUntil;
    int concussion;
    final Map<UUID,Integer> contacts = new HashMap<>();
    private HealthSync.CombatHud sent = HealthSync.CombatHud.EMPTY;

    CombatState(boolean guard) {
        shield = maxShield = guard ? 1 : 0;
    }

    boolean knockedOut(long now) {
        return now < knockedOutUntil;
    }

    boolean crouched(long now) {
        return concussion == 3 && now < concussionUntil;
    }

    double speed(long now, boolean nearDuty) {
        if (knockedOut(now)) return -1;
        double speed = 1;
        if (now < escapeUntil) speed *= CombatConfig.ESCAPE_SPEED.get();
        if (now < mobilizedUntil) speed *= 1.10;
        if (now < itemStimUntil) speed *= 1.10;
        if (now < personalBoostUntil) speed *= 1.15;
        if (now < invertedUntil) speed *= 0.85;
        if (nearDuty) speed *= 1.05;
        if (crawl) speed *= 0.72;
        if (now < concussionUntil) speed *= switch (concussion) {
            case 1 -> 0.75;
            case 2 -> 0.60;
            case 3 -> 0.20;
            default -> 1.0;
        };
        return speed - 1;
    }

    void update(ServerPlayer player, long now, boolean nearDuty, List<UUID> teammates) {
        Stamina.setSpeed(player, SPEED, speed(now, nearDuty));
        var current = new HealthSync.CombatHud(crawl, crouched(now), knockedOut(now), now < invertedUntil,
                now < blurredUntil, seconds(invulnerableUntil, now), seconds(mobilizedUntil, now),
                seconds(intoxicatedUntil, now), now < concussionUntil ? concussion : 0,
                seconds(concussionUntil, now), batonToken == null ? 0 : 4-batonHits, seconds(batonUntil, now),
                nearDuty, now < strikeLockedUntil, teammates);
        if (!current.equals(sent)) {
            sent = current;
            HealthSync.combat(player,current);
        }
    }

    static int seconds(long until,long now) {
        return (int) Math.max(0,(until-now+19)/20);
    }

    static void clear(ServerPlayer player) {
        Stamina.setSpeed(player,SPEED,0);
        HealthSync.combat(player,HealthSync.CombatHud.EMPTY);
    }
}
