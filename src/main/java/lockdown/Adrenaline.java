package lockdown;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.server.level.ServerPlayer;

final class Adrenaline {
    private final int pace;

    Adrenaline(int pace) { this.pace = pace; }

    private static final int DURATION = 30 * 20;
    private static final int COOLDOWN = 150 * 20;
    private static final double RANGE_SQUARED = 32 * 32;
    private static final double VIEW_DOT = 0.5;
    private Set<UUID> visible = Set.of(), sources = Set.of();
    private long expires;
    private long nextActivation;
    private int strength;

    int strength(long now) {
        return now < expires ? strength : 0;
    }

    Set<UUID> pursuers(long now) {
        return strength(now) > 0 ? sources : Set.of();
    }

    Set<UUID> observe(ServerPlayer survivor, List<ServerPlayer> hunters, Set<UUID> concealed, long now) {
        Set<UUID> seen = new HashSet<>();
        for (ServerPlayer hunter : hunters) {
            if (hunter.m_9236_() != survivor.m_9236_() || hunter.m_20145_()) continue;
            var direction = hunter.m_20299_(1).m_82546_(survivor.m_20299_(1));
            double distance = direction.m_82556_();
            if (distance > RANGE_SQUARED || (concealed.contains(hunter.m_20148_()) && distance > 12.25)) continue;
            if (survivor.m_20252_(1).m_82526_(direction) < VIEW_DOT * Math.sqrt(distance)
                    || !survivor.m_142582_(hunter)) continue;
            seen.add(hunter.m_20148_());
        }
        return observeSeen(survivor, seen, now);
    }

    private Set<UUID> observeSeen(ServerPlayer survivor, Set<UUID> seen, long now) {
        Set<UUID> previous = pursuers(now);
        if (!update(seen, now)) return Set.of();
        survivor.m_5661_(net.minecraft.network.chat.Component.m_237113_(strength == 2 ? "Адреналин ×2" : "Адреналин"), true);
        Set<UUID> noticed = new HashSet<>(sources);
        noticed.removeAll(previous);
        return noticed;
    }

    boolean update(Set<UUID> seen, long now) {
        boolean changed = false;
        if (now < expires) {
            if (seen.size() >= 2 && strength == 1) {
                strength = 2;
                var all = new HashSet<>(sources);
                all.addAll(seen);
                sources = Set.copyOf(all);
                changed = true;
            }
        } else if (now >= nextActivation && !visible.containsAll(seen)) {
            expires = now + DURATION * pace;
            nextActivation = now + COOLDOWN;
            strength = seen.size() >= 2 ? 2 : 1;
            sources = Set.copyOf(seen);
            changed = true;
        }
        visible = Set.copyOf(seen);
        return changed;
    }

    boolean resists(long now) {
        int level = strength(now);
        return level > 0 && ThreadLocalRandom.current().nextInt(10) < level;
    }
}
