package lockdown;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Vector3f;
import static lockdown.Lockdown.*;
import static lockdown.CombatState.seconds;

// All positions and timers belong to a single round, including in parallel arenas.
final class Hunt {
    private static final DustParticleOptions WHITE = dust(1, 1, 1);

    private static DustParticleOptions dust(float r, float g, float b) {
        return new DustParticleOptions(new Vector3f(r, g, b), 1);
    }

    private record Point(Vec3 pos, long expires) {}
    private record Bolt(Vec3 position, Vec3 direction, int steps) {}
    private static final class Trap {
        final UUID owner;
        final Vec3 pos;
        final int pace;
        long expands, expires;
        Trap(UUID owner, Vec3 pos, int pace) { this.owner = owner; this.pos = pos; this.pace = pace; }
        TrapView.Puddle view(long now) {
            return new TrapView.Puddle(pos, (int) Math.max(0, expands - now), (int) Math.max(0, expires - now), 10 * pace);
        }
    }

    static final class State {
        final int pace;
        final long[] ready = new long[3];

        State(int pace) { this.pace = pace; }
        int blood, jumps, disarmTicks;
        long rewindEnded;
        boolean secondDash;
        long revealUntil, strikeAt, silentUntil, shotAt, dashAgain, rageUntil;
        long preyUntil, nextBlood, nextDecay, loopAt, loopUntil, circuitUntil, pullUntil;
        long landed, jumpUntil, nextJump;
        boolean dark, airborne, disarming, lastChance, usedChance;
        int lightTransitionTicks, brightTicks;
        long darkSince, lastDarkTick, lightBlurUntil;
        Vec3 lastDarkPosition;
        UUID prey, pull;
        BlockPos circuit;
        Trap disarm;
        Vec3 dash, previous;
        Bolt bolt;
        boolean crossedTrack, preyHit;
        int steps;
        final Deque<Point> trail = new ArrayDeque<>();
        final Deque<Vec3> rewind = new ArrayDeque<>();
        List<Point> loopTrail = List.of();
        final Map<UUID, Deque<Point>> tracks = new HashMap<>();
        Hud sent = Hud.EMPTY;

        void startBloodChase(UUID survivor, long now) {
            if (!survivor.equals(prey)) {
                trail.clear();
                blood = 0;
                preyHit = false;
            }
            prey = survivor;
            nextBlood = now + 80 * pace;
            nextDecay = now + 100 * pace;
        }

        boolean moving() { return steps > 0 || !rewind.isEmpty(); }
        boolean raging(long now) { return now < rageUntil; }
        void charge(int max) { blood = Math.min(max, blood + 1); }
        void jump(long now) {
            jumps = now <= jumpUntil ? Math.min(3, jumps + 1) : 1;
            airborne = true;
            jumpUntil = 0;
            nextJump = now + 20;
        }
    }

    private final List<Trap> traps = new ArrayList<>();
    final ArenaLights lighting = new ArenaLights();
    private boolean showingTraps;

    void clear() {
        traps.clear();
        showingTraps = false;
    }

    private static State state(Round round, ServerPlayer player) {
        return round.vitals.get(player.m_20148_()).hunt;
    }

    private static Vec3 forward(ServerPlayer player) {
        Vec3 look = player.m_20154_();
        return new Vec3(look.f_82479_, 0, look.f_82481_).m_82541_();
    }

    private static boolean looking(ServerPlayer player, ServerPlayer target, double dot) {
        Vec3 direction = target.m_20299_(1).m_82546_(player.m_20299_(1)).m_82541_();
        return player.m_20154_().m_82526_(direction) >= dot && player.m_142582_(target);
    }

    private static ServerPlayer aim(ServerPlayer player, Round round, double range) {
        return activeSurvivors(player, round).stream().filter(p -> player.m_20270_(p) <= range && looking(player, p, .97))
                .min(Comparator.comparingDouble(player::m_20270_)).orElse(null);
    }

    private static void sound(ServerPlayer player, String id, float pitch) {
        var event = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("minecraft", id));
        if (event != null) player.m_9236_().m_5594_(null, player.m_20183_(), event, SoundSource.PLAYERS, 1.5f, pitch);
    }

    boolean use(ServerPlayer player, Round round, Role role, int index, long now) {
        State s = state(round, player);
        if (role == Role.POSSESSED && index == 0 && !s.rewind.isEmpty()) {
            s.rewind.clear();
            stop(player);
            return true;
        }
        var skills = ClassSkills.forRole(role);
        if (index < 0 || index >= skills.size() || s.moving() || s.strikeAt > now) return false;
        var skill = skills.get(index);
        boolean repeat = role == Role.LUMINAR && index == 1 && s.dashAgain > now;
        if ((!repeat && s.ready[index] > now) || s.blood < skill.cost()) return false;
        boolean success = switch (role) {
            case ENGINEER -> round.generators.bypass(player, now);
            case GHOST -> ghost(player, round, s, index, now);
            case TRAPPER -> trapper(player, round, s, index, now);
            case LUMINAR -> luminar(player, round, s, index, now);
            case HOPPER -> hopper(player, s, index, now);
            case CONDUIT -> conduit(player, round, s, index, now);
            case POSSESSED -> possessed(player, s, index, now);
            default -> false;
        };
        if (!success) return false;
        s.blood -= skill.cost();
        if (!repeat) s.ready[index] = now + skill.cooldown() * 20L;
        return true;
    }

    private boolean ghost(ServerPlayer player, Round round, State s, int index, long now) {
        switch (index) {
            case 0 -> {
                lighting.start((ServerLevel) player.m_9236_(), round.arena, now, s.pace);
                RoundExtras.event(player, "blackout");
            }
            case 1 -> {
                s.silentUntil = now + 120 * s.pace;
                player.m_20242_(true);
                Vitals vitals = round.vitals.get(player.m_20148_());
                setCamouflage(player.m_20194_(), player.m_20148_(), vitals, ghostCamouflage(s, now));
            }
            case 2 -> dash(player, s, forward(player), 5);
        }
        return true;
    }

    private boolean trapper(ServerPlayer player, Round round, State s, int index, long now) {
        UUID id = player.m_20148_();
        if (index == 0) {
            if (!player.m_20096_() || traps.stream().filter(t -> t.owner.equals(id)).count() >= 3) return false;
            traps.add(new Trap(id, player.m_20182_(), s.pace));
        } else if (index == 1) {
            if (s.preyUntil <= now || !active(round, s.prey)) return false;
            ServerPlayer target = find(player.m_20194_(), s.prey);
            if (target == null) return false;
            Vec3 delta = target.m_20182_().m_82546_(player.m_20182_());
            dash(player, s, delta.m_82541_(), Math.min(6, delta.m_82553_()));
            s.preyUntil = 0;
        } else {
            Trap selected = traps.stream().filter(t -> t.owner.equals(id) && player.m_20238_(t.pos) <= 144)
                    .filter(t -> player.m_20154_().m_82526_(t.pos.m_82546_(player.m_20299_(1)).m_82541_()) > .9)
                    .min(Comparator.comparingDouble(t -> player.m_20238_(t.pos))).orElse(null);
            if (selected == null) return false;
            selected.expands = now + 10 * s.pace;
            selected.expires = selected.expands + 120 * s.pace;
        }
        return true;
    }

    private static boolean luminar(ServerPlayer player, Round round, State s, int index, long now) {
        if (index == 0) {
            s.shotAt = now + 10 * s.pace;
            player.m_21011_(InteractionHand.MAIN_HAND, true);
            sound(player, "block.amethyst_block.chime", 1.6f);
        } else if (index == 1) {
            s.secondDash = s.dashAgain > now;
            s.dashAgain = 0;
            dash(player, s, forward(player), 6);
        } else {
            flash(player);
            for (ServerPlayer target : activeSurvivors(player, round)) {
                if (target.m_20270_(player) <= 8 && looking(player, target, .3) && looking(target, player, .5))
                    round.vitals.get(target.m_20148_()).combat.blurredUntil = now + 40 * s.pace;
            }
        }
        return true;
    }

    private static boolean hopper(ServerPlayer player, State s, int index, long now) {
        if (index == 1) {
            if (!player.m_20096_() || !spendJump(player)) return false;
            s.jumps = 1;
            player.m_20334_(player.m_20184_().f_82479_, .42, player.m_20184_().f_82481_);
        } else {
            if (player.m_20096_()) return false;
            if (index == 0) {
                Vec3 toward = forward(player);
                var wall = player.m_9236_().m_45547_(new net.minecraft.world.level.ClipContext(
                        player.m_20299_(1), player.m_20299_(1).m_82549_(toward.m_82490_(1.5)),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
                if (wall.m_6662_() != HitResult.Type.BLOCK || wall.m_82434_().m_122434_().m_122478_()) {
                    s.jumps = 0;
                    return true;
                }
                Vec3 normal = Vec3.m_82528_(wall.m_82434_().m_122436_());
                player.m_20256_(toward.m_82546_(normal.m_82490_(2 * toward.m_82526_(normal))).m_82490_(.9).m_82520_(0, .35, 0));
            } else {
                player.m_20334_(0, -1.6, 0);
            }
        }
        player.f_19811_ = true;
        return true;
    }

    private static boolean conduit(ServerPlayer player, Round round, State s, int index, long now) {
        if (index == 0) {
            var center = round.generators.selected(player);
            if (center == null) return false;
            s.circuit = center;
            s.circuitUntil = now + 3600 * s.pace;
        } else if (index == 1) {
            dash(player, s, forward(player), 8);
        } else {
            ServerPlayer target = aim(player, round, 10);
            if (target == null) return false;
            s.pull = target.m_20148_();
            s.pullUntil = now + 6 * s.pace;
            round.vitals.get(s.pull).combat.runBlockedUntil = now + 20 * s.pace;
            target.m_6858_(false);
        }
        return true;
    }

    private static boolean possessed(ServerPlayer player, State s, int index, long now) {
        s.trail.removeIf(point -> point.expires <= now);
        if (index == 0) {
            if (!startRewind(s, player.m_20182_())) return false;
        } else if (index == 1) {
            if (s.trail.isEmpty()) return false;
            s.loopTrail = List.copyOf(s.trail);
            s.loopAt = now + 10 * s.pace;
            s.loopUntil = s.loopAt + 100 * s.pace;
        } else s.rageUntil = now + 160 * s.pace;
        return true;
    }

    static boolean startRewind(State s, Vec3 origin) {
        var route = new ArrayList<Vec3>();
        int nearest = -1;
        double distance = 4;
        for (Point point : s.trail) {
            double candidate = point.pos.m_82557_(origin);
            if (candidate < distance) {
                nearest = route.size();
                distance = candidate;
            }
            route.add(point.pos);
        }
        if (nearest < 0 || nearest == 0 && distance < .01) return false;
        for (int i = nearest; i >= 0; i--) {
            s.rewind.addLast(route.get(i));
        }
        return true;
    }

    static void recordBloodTrail(State s, Vec3 position, long now) {
        if (s.trail.isEmpty() || position.m_82557_(s.trail.getLast().pos) >= .08 * .08) {
            s.trail.addLast(new Point(position, now + 160 * s.pace));
        }
    }

    private static void dash(ServerPlayer player, State s, Vec3 direction, double distance) {
        s.crossedTrack = false;
        s.steps = Math.max(1, (int) Math.ceil(distance / .65));
        s.dash = direction.m_82490_(distance / s.steps);
        HealthSync.lunge(player, new HealthSync.LungeMotion(s.dash.f_82479_, s.dash.f_82481_, s.steps));
    }

    private static void stop(ServerPlayer player) {
        HealthSync.lunge(player, HealthSync.LungeMotion.STOPPED);
        player.f_8906_.m_9774_(player.m_20185_(), player.m_20186_(), player.m_20189_(), player.m_146908_(), player.m_146909_());
    }

    private static boolean move(ServerPlayer player, Vec3 delta) {
        Vec3 start = player.m_20182_();
        player.m_6478_(MoverType.SELF, delta);
        return start.m_82549_(delta).m_82557_(player.m_20182_()) < .01;
    }

    private void movement(ServerPlayer player, Round round, Role role, State s, long now) {
        if (!s.rewind.isEmpty()) {
            for (int i = 0; i < 4 && !s.rewind.isEmpty(); i++) {
                Vec3 delta = s.rewind.removeFirst().m_82546_(player.m_20182_());
                if (delta.m_82553_() > 2 || !move(player, delta)) s.rewind.clear();
            }
            if (s.rewind.isEmpty()) {
                s.rewindEnded = now;
                stop(player);
            }
            return;
        }
        if (s.steps == 0) return;
        boolean clear = move(player, s.dash);
        if (role == Role.LUMINAR && !s.crossedTrack && s.tracks.values().stream().flatMap(Collection::stream)
                .anyMatch(p -> player.m_20238_(p.pos) < 1)) {
            s.crossedTrack = true;
            s.dashAgain = now + 60 * s.pace;
        }
        if (!clear || --s.steps == 0) {
            s.steps = 0;
            stop(player);
            if (role == Role.GHOST && bodyLight(player) >= 7) stateSlow(round, player, now, .20, 20);
            if (role == Role.CONDUIT && !clear)
                player.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20 * s.pace, RoundStatus.STUN_AMPLIFIER, false, false));
        }
    }

    private static void stateSlow(Round round, ServerPlayer player, long now, double amount, int duration) {
        var combat = round.vitals.get(player.m_20148_()).combat;
        combat.slow = amount;
        combat.slowUntil = now + duration * round.rules.pace();
    }

    private static int bodyLight(ServerPlayer player) {
        var level = player.m_9236_();
        Vec3 body = player.m_20182_().m_82520_(0, player.m_20206_() * .5, 0);
        Vec3 eyes = player.m_20299_(1);
        return Math.max(level.m_46803_(player.m_20183_()), Math.max(
                level.m_46803_(BlockPos.m_274561_(body.f_82479_, body.f_82480_, body.f_82481_)),
                level.m_46803_(BlockPos.m_274561_(eyes.f_82479_, eyes.f_82480_, eyes.f_82481_))));
    }

    private static void flash(ServerPlayer player) {
        Vec3 hand = player.m_20299_(1).m_82549_(player.m_20154_().m_82490_(.65)).m_82520_(0, -.3, 0);
        ((ServerLevel) player.m_9236_()).m_8767_(WHITE, hand.f_82479_, hand.f_82480_, hand.f_82481_, 18, .16, .16, .16, 0);
    }

    boolean strike(ServerPlayer player, Round round, Role role, long now) {
        State s = state(round, player);
        if (s.moving() || s.strikeAt > now) return false;
        int cooldown = role == Role.GHOST ? 4 : role == Role.HOPPER ? 5 : 10;
        round.vitals.get(player.m_20148_()).hunterCooldowns.put(HunterAbility.Skill.STRIKE, now + cooldown * 20L);
        if (role == Role.GHOST) {
            s.strikeAt = now + 10 * s.pace;
            s.revealUntil = s.strikeAt + 100 * s.pace;
            s.silentUntil = 0;
            player.m_20242_(false);
            setCamouflage(player.m_20194_(), player.m_20148_(), round.vitals.get(player.m_20148_()), 0);
        } else startStrike(player, round, role);
        return true;
    }

    private static void startStrike(ServerPlayer player, Round round, Role role) {
        var vitals = round.vitals.get(player.m_20148_());
        int distance = role == Role.GHOST ? 1 : role == Role.HOPPER && vitals.hunt.jumps == 3 ? 3 : 2;
        vitals.lunge = new HunterLunge(player, HunterAbility.Skill.STRIKE, distance);
        player.m_6858_(false);
        player.m_21011_(InteractionHand.MAIN_HAND, true);
        HealthSync.lunge(player, vitals.lunge.motion());
    }

    void hit(ServerPlayer player, ServerPlayer target, Round round, Role role, long now) {
        State s = state(round, player);
        UUID id = target.m_20148_();
        boolean traced = role == Role.LUMINAR && s.tracks.containsKey(id)
                && round.vitals.get(id).current < round.vitals.get(id).maximum;
        if (role == Role.GHOST || role == Role.HOPPER || role == Role.LUMINAR && !traced) {
            if (applyContestedHit(target, round, player)) skillTrophy(player, role, s, now);
            return;
        }
        boolean rage = role == Role.POSSESSED && s.raging(now);
        if (!takeSegments(target, round, player.m_269291_().m_269075_(player), player, true, rage ? 2 : 1)) return;
        if (traced) s.tracks.remove(id);
        skillTrophy(player, role, s, now);
        if (role == Role.TRAPPER && now < round.vitals.get(id).combat.rootUntil
                && player.m_20148_().equals(round.vitals.get(id).combat.trappedBy)) {
            s.charge(3);
            RoundExtras.event(player, "trap_hit");
        }
        if (role == Role.POSSESSED) {
            if (id.equals(s.prey) && !s.preyHit && active(round, id)
                    && round.vitals.get(id).adrenaline.pursuers(now).contains(player.m_20148_())) {
                s.preyHit = true;
                s.charge(5);
            }
            if (rage) s.rageUntil = 0;
        }
    }

    private void skillTrophy(ServerPlayer player, Role role, State s, long now) {
        if (role == Role.GHOST && lighting.blackedOut(now)) RoundExtras.event(player, "blackout_hit");
        if (role == Role.HOPPER && s.jumps == 3) RoundExtras.event(player, "hop_hit");
        if (role == Role.LUMINAR && s.secondDash) {
            s.secondDash = false;
            RoundExtras.event(player, "light_hit");
        }
        if (role == Role.POSSESSED && s.rewindEnded > 0 && now - s.rewindEnded <= 60) {
            s.rewindEnded = 0;
            RoundExtras.event(player, "rewind_hit");
        }
    }

    int interference(BlockPos center, Round round, long now) {
        int time = 0;
        for (var entry : round.vitals.entrySet()) {
            State s = entry.getValue().hunt;
            if (active(round, entry.getKey()) && center.equals(s.circuit))
                time = Math.max(time, seconds(s.circuitUntil, now));
        }
        return time;
    }

    private static boolean near(ServerPlayer player, Vec3 pos, double radius) {
        return player.m_20238_(pos) <= radius * radius;
    }

    boolean canDisarm(ServerPlayer player) {
        return traps.stream().anyMatch(t -> near(player, t.pos, 2));
    }

    void disarm(ServerPlayer player, Round round, boolean pressed) {
        if (round.roles.get(player.m_20148_()) != Role.ENGINEER || activeVitals(player) == null) return;
        State s = state(round, player);
        s.disarming = pressed && canDisarm(player);
        if (!s.disarming) s.disarmTicks = 0;
    }

    private void engineer(ServerPlayer player, Round round, State s) {
        Trap closest = traps.stream().filter(t -> near(player, t.pos, 2))
                .min(Comparator.comparingDouble(t -> player.m_20238_(t.pos))).orElse(null);
        if (s.disarm != closest) {
            s.disarmTicks = 0;
            if (s.disarm != null) s.disarming = false;
        }
        s.disarm = closest;
        if (closest == null || abilitiesLocked(player)) s.disarming = false;
        if (s.disarming && ++s.disarmTicks >= 40 * s.pace) {
            traps.remove(closest);
            RoundExtras.event(player, "disarm");
            s.disarming = false;
            s.disarmTicks = 0;
            sound(player, "block.tripwire.detach", 1);
        }
    }

    void trainingTrap(ServerPlayer player, ArenaSetup.Point point) {
        traps.add(new Trap(player.m_20148_(), new Vec3(point.x(), point.y(), point.z()), 1));
    }

    private void traps(Round round, List<ServerPlayer> survivors, long now) {
        traps.removeIf(trap -> !active(round, trap.owner));
        for (var iterator = traps.iterator(); iterator.hasNext();) {
            Trap t = iterator.next();
            float radius = t.view(now).radius(0);
            for (ServerPlayer victim : survivors) {
                if (!near(victim, t.pos, radius)) continue;
                CombatState combat = round.vitals.get(victim.m_20148_()).combat;
                combat.rootUntil = now + 40 * round.rules.pace();
                combat.trappedBy = t.owner;
                stateSlow(round, victim, now, .25, 120);
                victim.m_6858_(false);
                State s = round.vitals.get(t.owner).hunt;
                s.charge(3);
                s.prey = victim.m_20148_();
                s.preyUntil = now + 80 * s.pace;
                iterator.remove();
                break;
            }
        }
    }

    private void syncTraps(MinecraftServer server, Round round, List<ServerPlayer> survivors, long now) {
        var bindings = new ArrayList<TrapView.Binding>();
        for (var player : survivors) {
            var combat = round.vitals.get(player.m_20148_()).combat;
            if (combat.trappedBy != null && combat.rootUntil > now)
                bindings.add(new TrapView.Binding(player.m_20148_(), (int) (combat.rootUntil - now)));
        }
        boolean visible = !traps.isEmpty() || !bindings.isEmpty();
        if (!visible && !showingTraps) return;
        if (visible == showingTraps && now % 4 != 0 && bindings.stream().noneMatch(b -> b.remaining() == 40 * round.rules.pace())
                && traps.stream().noneMatch(t -> t.expands == now + 10 * t.pace)) return;
        showingTraps = visible;
        var view = new TrapView(traps.stream().map(t -> t.view(now)).toList(), bindings);
        for (var viewer : online(server)) {
            if (round(viewer) == round) HealthSync.traps(viewer, view);
        }
    }

    static boolean rescue(ServerPlayer helper, ServerPlayer victim) {
        Round round = round(helper);
        if (round != round(victim) || activeVitals(helper) == null || activeVitals(victim) == null
                || round.roles.get(helper.m_20148_()).hunter || helper.m_20270_(victim) > 3) return false;
        CombatState combat = activeVitals(victim).combat;
        if (combat.trappedBy == null || combat.rootUntil <= victim.m_9236_().m_46467_()) return false;
        combat.rootUntil = 0;
        combat.slowUntil = 0;
        combat.trappedBy = null;
        stop(victim);
        RoundExtras.event(helper, "rescue");
        return true;
    }

    static void cursed(ServerPlayer player, Vitals v, boolean last) {
        if (!last || !v.combat.cursed) return;
        v.hunt.lastChance = true;
        v.combat.cursed = false;
        if (v.combat.unstable == 0) v.current = Math.min(v.maximum, v.current + 1);
        v.combat.unstable = 0;
        v.sync(player);
    }

    static void protect(Vitals v, long now) {
        if (v.current != 0 || !v.hunt.lastChance || v.hunt.usedChance) return;
        v.hunt.usedChance = true;
        v.current = 1;
        v.combat.invulnerableUntil = now + 60 * v.pace;
        v.combat.lastChanceUntil = now + 60 * v.pace;
    }

    private void ghostTick(ServerPlayer player, Round round, Vitals v, long now) {
        State s = v.hunt;
        if (now == s.silentUntil) player.m_20242_(false);
        if (s.strikeAt != 0 && now == s.strikeAt && !abilitiesLocked(player) && !strikeLocked(player)) {
            s.revealUntil = now + 100 * s.pace;
            startStrike(player, round, Role.GHOST);
        }
        updateGhostLight(s, bodyLight(player), player.m_20182_(), now);
        setCamouflage(player.m_20194_(), player.m_20148_(), v, ghostCamouflage(s, now));
    }

    static int ghostCamouflage(State state, long now) {
        if (now < state.revealUntil) return 0;
        if (now < state.silentUntil) return 6;
        return state.dark ? 5 : 0;
    }

    static void updateGhostLight(State s, int light, Vec3 position, long now) {
        boolean transition = s.dark ? light >= 7 : light <= 5;
        if (!transition) s.lightTransitionTicks = 0;
        else if (++s.lightTransitionTicks == 3) {
            s.dark = !s.dark;
            s.lightTransitionTicks = 0;
            if (s.dark) s.darkSince = now;
        }

        if (light <= 5 && s.dark && now - s.darkSince >= 8) {
            s.lastDarkTick = now;
            s.lastDarkPosition = position;
        }
        if (s.lastDarkPosition == null) return;
        double distance = position.m_82557_(s.lastDarkPosition);
        if (now - s.lastDarkTick > 16 || distance > 36) {
            s.lastDarkPosition = null;
            s.brightTicks = 0;
            return;
        }
        if (light < 9 || distance < .36) s.brightTicks = 0;
        else if (++s.brightTicks == 3) {
            s.lightBlurUntil = now + 16 * s.pace;
            s.lastDarkPosition = null;
            s.brightTicks = 0;
        }
    }

    private static void luminarTick(ServerPlayer player, Round round, State s, long now) {
        if (s.shotAt != 0 && now == s.shotAt && !abilitiesLocked(player))
            s.bolt = new Bolt(player.m_20299_(1), player.m_20154_(), 12);
        if (s.bolt != null) advanceBolt(player, round, s);
        s.tracks.entrySet().removeIf(entry -> {
            var trail = entry.getValue();
            if (!active(round, entry.getKey()) || !trail.isEmpty() && trail.getFirst().expires <= now) return true;
            ServerPlayer target = find(player.m_20194_(), entry.getKey());
            if (target == null) return true;
            if (trail.isEmpty() || now % 2 == 0) trail.addLast(new Point(target.m_20182_(), now + 100 * s.pace));
            return false;
        });
    }

    private static void advanceBolt(ServerPlayer player, Round round, State s) {
        Bolt bolt = s.bolt;
        Vec3 start = bolt.position;
        Vec3 end = start.m_82549_(bolt.direction.m_82490_(2));
        var wall = player.m_9236_().m_45547_(new net.minecraft.world.level.ClipContext(start, end,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
        double distance = start.m_82554_(wall.m_82450_());
        ServerPlayer target = null;
        for (ServerPlayer candidate : activeSurvivors(player, round)) {
            var contact = candidate.m_20191_().m_82400_(.15).m_82371_(start, end);
            if (contact.isEmpty() || start.m_82554_(contact.get()) >= distance) continue;
            target = candidate;
            distance = start.m_82554_(contact.get());
        }
        for (double d = 0; d < distance; d += .25) {
            Vec3 pos = start.m_82549_(bolt.direction.m_82490_(d));
            ((ServerLevel) player.m_9236_()).m_8767_(WHITE, pos.f_82479_, pos.f_82480_, pos.f_82481_, 1, 0, 0, 0, 0);
        }
        if (target != null && takeSegments(target, round, player.m_269291_().m_269075_(player), player, false, 1))
            s.tracks.put(target.m_20148_(), new ArrayDeque<>());
        s.bolt = target != null || wall.m_6662_() == HitResult.Type.BLOCK || bolt.steps == 1
                ? null : new Bolt(end, bolt.direction, bolt.steps - 1);
    }

    private static void hopperTick(ServerPlayer player, State s, long now) {
        if (!player.m_20096_()) {
            s.airborne = true;
            return;
        }
        if (s.airborne) {
            s.airborne = false;
            s.landed = now;
            s.jumpUntil = Math.max(now, s.nextJump) + 5 * s.pace;
        }
        if (now >= s.jumpUntil) s.jumps = 0;
    }

    private static void pull(ServerPlayer player, Round round, State s, long now) {
        if (s.pull == null) return;
        ServerPlayer target = find(player.m_20194_(), s.pull);
        if (target == null || !active(round, s.pull) || !player.m_142582_(target)
                || player.m_20270_(target) < .5 || now >= s.pullUntil) {
            s.pull = null;
            return;
        }
        Vec3 delta = player.m_20182_().m_82546_(target.m_20182_()).m_82541_().m_82490_(.5);
        boolean repairing = s.circuitUntil > now && s.circuit != null && round.generators.workers(s.circuit).contains(s.pull);
        boolean moved = move(target, delta);
        if (!moved) s.pull = null;
        if (moved && repairing) {
            round.generators.interrupt(target);
            RoundExtras.event(player, "circuit_pull");
        }
        stop(target);
    }

    private static void bloodTick(ServerPlayer player, Round round, State s, long now) {
        ServerPlayer prey = s.prey == null ? null : find(player.m_20194_(), s.prey);
        boolean chase = prey != null && active(round, s.prey)
                && round.vitals.get(s.prey).adrenaline.pursuers(now).contains(player.m_20148_());
        if (chase) {
            if (now >= s.nextBlood) {
                s.charge(5);
                s.nextBlood = now + 80 * s.pace;
            }
            if (prey.m_9236_() == player.m_9236_() && player.m_20270_(prey) < 32 && player.m_142582_(prey))
                recordBloodTrail(s, prey.m_20182_(), now);
            s.nextDecay = now + 100 * s.pace;
        } else {
            s.prey = null;
            if (s.blood > 0 && now >= s.nextDecay) {
                s.blood--;
                s.nextDecay = now + 40 * s.pace;
            }
        }
        s.trail.removeIf(point -> point.expires <= now);
        boolean warning = now < s.loopAt;
        if (!warning && now < s.loopUntil) {
            for (ServerPlayer target : activeSurvivors(player, round)) {
                if (s.loopTrail.stream().noneMatch(p -> near(target, p.pos, .8))) continue;
                stateSlow(round, target, now, .35, 40);
                s.loopUntil = 0;
                s.trail.removeAll(s.loopTrail);
                s.loopTrail = List.of();
                break;
            }
        }
        if (now >= s.loopUntil) s.loopTrail = List.of();
        if (s.raging(now) && now % (15 * s.pace) == 0) sound(player, "entity.player.breath", .65f);
        if (s.rageUntil != 0 && now == s.rageUntil) stateSlow(round, player, now, .25, 60);
    }

    void tick(MinecraftServer server, Round round) {
        lighting.tick(server.m_129783_(), server.m_129783_().m_46467_());
        List<ServerPlayer> players = online(server).stream().filter(p -> active(round, p.m_20148_())).toList();
        if (players.isEmpty()) return;
        long now = players.get(0).m_9236_().m_46467_();
        var survivors = players.stream().filter(p -> !round.roles.get(p.m_20148_()).hunter).toList();
        traps(round, survivors, now);
        syncTraps(server, round, survivors, now);
        for (ServerPlayer player : players) {
            var id = player.m_20148_();
            Vitals v = round.vitals.get(id);
            if (v == null) continue;
            Role role = round.roles.get(id);
            State s = v.hunt;
            if (v.combat.rootUntil != 0 && now == v.combat.rootUntil) stop(player);
            if (now < v.combat.rootUntil) player.m_20334_(0, 0, 0);
            if (now < v.combat.runBlockedUntil) player.m_6858_(false);
            if (s.moving() && abilitiesLocked(player)) {
                s.steps = 0;
                s.rewind.clear();
                stop(player);
            }
            if (s.moving()) movement(player, round, role, s, now);
            switch (role) {
                case ENGINEER -> engineer(player, round, s);
                case CURSED -> cursed(player, v, survivors.size() == 1);
                case GHOST -> ghostTick(player, round, v, now);
                case LUMINAR -> luminarTick(player, round, s, now);
                case HOPPER -> hopperTick(player, s, now);
                case CONDUIT -> pull(player, round, s, now);
                case POSSESSED -> bloodTick(player, round, s, now);
                default -> {}
            }
            v.combat.skillSpeed = s.raging(now) ? .25 : s.jumps * .1;
            v.stamina.freeJump = s.raging(now);
            v.stamina.cursed = v.combat.cursed && v.combat.unstable == 0;
            v.combat.circuit = now < s.circuitUntil && near(player, Vec3.m_82512_(s.circuit), 10);
        }
        if (now % 4 == 0) syncBloodTrail(server, round, players, now);
        for (ServerPlayer player : players) {
            var v = round.vitals.get(player.m_20148_());
            if (v == null) continue;
            var hud = hud(player, round, v, now, survivors);
            if (!hud.equals(v.hunt.sent)) {
                v.hunt.sent = hud;
                HealthSync.hunt(player, hud);
            }
            v.hunt.previous = player.m_20182_();
        }
    }

    private static void syncBloodTrail(MinecraftServer server, Round round, List<ServerPlayer> players, long now) {
        var level = server.m_129783_();
        var marks = new ArrayList<BloodTrail.Mark>();
        for (ServerPlayer player : players) {
            var id = player.m_20148_();
            if (round.roles.get(id) != Role.POSSESSED || player.m_9236_() != level) continue;
            State state = state(round, player);
            int mode = now < state.loopAt ? 1 : now < state.loopUntil ? 2 : 0;
            addBloodMarks(level, player, state.trail, marks, now, 0, state.loopTrail);
            if (mode != 0) addBloodMarks(level, player, state.loopTrail, marks, now, mode, List.of());
        }
        if (marks.isEmpty()) return;
        for (ServerPlayer viewer : online(server)) {
            if (viewer.m_9236_() != level || round(viewer) != round) continue;
            var nearby = marks.stream().filter(mark -> near(viewer, mark.position(), 38)).toList();
            if (!nearby.isEmpty()) HealthSync.bloodTrail(viewer, new BloodTrail(nearby));
        }
    }

    private static void addBloodMarks(ServerLevel level, ServerPlayer player, Iterable<Point> points,
                                      List<BloodTrail.Mark> marks, long now, int mode, List<Point> excluded) {
        Vec3 last = null;
        for (Point point : points) {
            if (excluded.contains(point) || last != null && point.pos.m_82557_(last) < .35) continue;
            var ray = new net.minecraft.world.level.ClipContext(point.pos.m_82520_(0, .125, 0),
                    point.pos.m_82520_(0, -1.15, 0),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player);
            var floor = level.m_45547_(ray);
            if (floor.m_6662_() != HitResult.Type.BLOCK || floor.m_82434_() != net.minecraft.core.Direction.UP) continue;
            marks.add(new BloodTrail.Mark(floor.m_82450_().m_82520_(0, .012, 0),
                    (int) Math.max(mode == 0 ? 0 : 42, point.expires - now), mode));
            last = point.pos;
        }
    }

    private Hud hud(ServerPlayer player, Round round, Vitals v, long now, List<ServerPlayer> survivors) {
        Role role = round.roles.get(player.m_20148_());
        State s = v.hunt;
        List<UUID> marked = new ArrayList<>();
        List<Vec3> points = new ArrayList<>();
        String hint = "";
        int jump = 0;
        switch (role) {
            case ENGINEER -> {
                for (Trap trap : traps) if (near(player, trap.pos, 8)) points.add(trap.pos);
                if (s.disarm != null) hint = "ПКМ · Обезвредить " + s.disarmTicks * 100 / (40 * s.pace) + "%";
            }
            case CURSED -> hint = s.lastChance ? s.usedChance ? "Последний шанс исчерпан" : "Последний шанс"
                    : v.combat.unstable == 0 ? "Усталость +20%" : "Проклятие";
            case GHOST -> {
                if (s.dark) for (ServerPlayer other : survivors) {
                    Vec3 previous = state(round, other).previous;
                    if (previous != null && near(player, other.m_20182_(), 12) && other.m_20238_(previous) > .0001)
                        marked.add(other.m_20148_());
                }
                hint = now < s.revealUntil ? "Маскировка · " + seconds(s.revealUntil, now) + " с" : s.dark ? "Слияние" : "Свет";
                if (now < s.silentUntil) hint += " · Тишина " + seconds(s.silentUntil, now) + " с";
            }
            case TRAPPER -> hint = "Лужи " + traps.stream().filter(t -> t.owner.equals(player.m_20148_())).count()
                    + "/3" + (now < s.preyUntil ? " · Рывок " + seconds(s.preyUntil, now) + " с" : "");
            case LUMINAR -> {
                long until = 0;
                for (var trail : s.tracks.values()) {
                    until = Math.max(until, trail.getFirst().expires);
                    for (Point p : trail) points.add(p.pos);
                }
                if (until > now) hint = "След · " + seconds(until, now) + " с";
                if (s.dashAgain > now) hint += " · Рывок " + seconds(s.dashAgain, now) + " с";
            }
            case HOPPER -> {
                if (!s.airborne) jump = now >= s.nextJump ? 100 : (int) (100 * (now - s.landed) / Math.max(1, s.nextJump - s.landed));
            }
            case CONDUIT -> {
                if (s.circuitUntil > now) {
                    hint = "Контур · " + seconds(s.circuitUntil, now) + " с" + (v.combat.circuit ? " · Стамина +20%" : "");
                    marked.addAll(round.generators.workers(s.circuit));
                }
            }
            case POSSESSED -> {
                if (s.raging(now)) hint = "Бешенство " + seconds(s.rageUntil, now) + " с";
                if (!s.rewind.isEmpty()) {
                    points.add(s.rewind.getLast());
                    hint = hint.isEmpty() ? "Возврат" : hint + " · Возврат";
                }
            }
            default -> {}
        }
        return new Hud(seconds(s.ready[0], now), s.dashAgain > now ? 0 : seconds(s.ready[1], now), seconds(s.ready[2], now),
                hint, jump, s.jumps, s.jumpUntil > now && now >= s.nextJump, s.raging(now),
                now < v.combat.rootUntil || !s.rewind.isEmpty(), now < v.combat.runBlockedUntil,
                now < s.lightBlurUntil, s.blood, marked, points);
    }

    record Hud(int first, int second, int third, String hint, int jump, int jumps, boolean timing,
               boolean rage, boolean locked, boolean noSprint, boolean lightBlur, int blood, List<UUID> marked, List<Vec3> points) {
        static final Hud EMPTY = new Hud(0, 0, 0, "", 0, 0, false, false, false, false, false, 0, List.of(), List.of());

        int cooldown(int index) { return index == 0 ? first : index == 1 ? second : third; }

        void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(first);
            buffer.m_130130_(second);
            buffer.m_130130_(third);
            buffer.m_130070_(hint);
            buffer.writeByte(jump);
            buffer.writeByte(jumps);
            buffer.writeBoolean(timing);
            buffer.writeBoolean(rage);
            buffer.writeBoolean(locked);
            buffer.writeBoolean(noSprint);
            buffer.writeBoolean(lightBlur);
            buffer.writeByte(blood);
            buffer.m_236828_(marked, FriendlyByteBuf::m_130077_);
            buffer.m_236828_(points, (out, p) -> out.writeDouble(p.f_82479_).writeDouble(p.f_82480_).writeDouble(p.f_82481_));
        }

        static Hud read(FriendlyByteBuf buffer) {
            return new Hud(buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130277_(),
                    buffer.readByte(), buffer.readByte(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                    buffer.readBoolean(), buffer.readBoolean(), buffer.readUnsignedByte(), buffer.m_236845_(FriendlyByteBuf::m_130259_),
                    buffer.m_236845_(in -> new Vec3(in.readDouble(), in.readDouble(), in.readDouble())));
        }
    }
}
