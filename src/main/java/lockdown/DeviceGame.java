package lockdown;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

final class DeviceGame {
    enum Kind { LIFT, VALVE, CABLES, PANEL }
    static final int DURATION = 60 * 20;
    static final int LEFT = -1, RIGHT = 1, CONFIRM = 4;
    static final int HOLD = 0, CANCEL = 5, CELL = 10, LINE = 100;
    static final int SAFE_TICKS = 40, SAFE_WIDTH = 3, DANGER = 12;

    static final int VALVE_LIMIT = 120;
    private static final int DRIFT_INTERVAL = 2;

    record Hud(int id, Kind kind, int step, int cursor, int target, int selection, int remaining,
               int fault, int progress, int code, int[] cells, BlockPos center) {
        static final Hud EMPTY = new Hud(0, Kind.PANEL, 0, 0, 0, 0, 0, 0, 0, 0, new int[0], null);
        boolean active() { return id != 0; }
        boolean turningValve() { return kind == Kind.VALVE && target > 0; }
        boolean screen() { return active() && kind != Kind.VALVE && (kind != Kind.PANEL || cells.length > 0); }

        void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(id);
            if (!active()) return;
            buffer.m_130130_(kind.ordinal());
            if (kind == Kind.VALVE || kind == Kind.PANEL) buffer.m_130064_(center);
            buffer.m_130130_(step);
            buffer.m_130130_(cursor);
            buffer.m_130130_(target);
            buffer.m_130130_(selection);
            buffer.m_130130_(remaining);
            buffer.m_130130_(fault);
            buffer.m_130130_(progress);
            buffer.m_130130_(code);
            buffer.m_130130_(cells.length);
            for (int cell : cells) buffer.writeByte(cell);
        }

        static Hud read(FriendlyByteBuf buffer) {
            int id = buffer.m_130242_();
            if (id == 0) return EMPTY;
            var kind = Kind.values()[buffer.m_130242_()];
            BlockPos center = kind == Kind.VALVE || kind == Kind.PANEL ? buffer.m_130135_() : null;
            int step = buffer.m_130242_(), cursor = buffer.m_130242_(), target = buffer.m_130242_();
            int selection = buffer.m_130242_(), remaining = buffer.m_130242_(), fault = buffer.m_130242_();
            int progress = buffer.m_130242_(), code = buffer.m_130242_();
            int count = buffer.m_130242_();
            int expected = kind == Kind.PANEL && remaining > 0 ? WaterPanel.CELLS
                    : kind == Kind.LIFT ? LiftBoard.WIDTH * LiftBoard.REPAIR_ROWS * LiftBoard.Line.values().length
                    : kind == Kind.CABLES && selection >= 0 ? LiftBoard.SIZE : 0;
            if (count != expected) throw new IllegalArgumentException("Invalid device board");
            int[] cells = new int[count];
            for (int i = 0; i < count; i++) cells[i] = buffer.readUnsignedByte();
            return new Hud(id, kind, step, cursor, target, selection, remaining, fault, progress, code, cells, center);
        }
    }

    private static final class RepairWork {
        int nextCheck = GeneratorObjective.checkDelay();
        int ticks;
        long blockedUntil;
        boolean overloaded;
    }

    private static final class Session {
        final int id = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
        final Kind kind;
        final int pace;
        int subTick;
        final BlockPos pos;
        final Consumer<ServerPlayer> complete;
        final LiftBoard.Repair repair;
        LiftBoard.Sabotage sabotage;
        WaterPanel panel;
        int step, cursor, target, selection, velocity, remaining, fault, progress;
        double pressure;
        final RepairWork work;
        long lastInput;

        Session(Kind kind, BlockPos pos, long now, int pace, LiftBoard.Repair repair, RepairWork work, Consumer<ServerPlayer> complete) {
            this.kind = kind;
            this.pace = pace;
            this.pos = pos.m_7949_();
            this.complete = complete;
            this.repair = repair;
            lastInput = now;
            this.work = work;
            if (work == null) {
                remaining = DURATION * pace;
                selection = -1;
            } else {
                fault = (int) Math.max(0, work.blockedUntil - now);
                step = work.ticks * 100 / DURATION;
            }
        }

        boolean advance(ServerPlayer player) {
            if (work == null) {
                remaining--;
                if (sabotage != null && sabotage.alarm > 0) sabotage.alarm--;
                return false;
            }
            long now = player.m_9236_().m_46467_();
            fault = (int) Math.max(0, work.blockedUntil - now);
            if (fault > 0) return false;
            if (++subTick < pace) return false;
            subTick = 0;
            if (panel != null) {
                boolean tripped = panel.overload() < 0;
                if (panel.load() > WaterPanel.CAPACITY) work.overloaded = true;
                panel.tick();
                if (panel.overload() < 0 && !tripped) sound(player, "block.note_block.bell", 0.6f);
                if (panel.remaining() == 0) return failCheck(player, now);
            } else if (target != 0) {
                if (remaining % DRIFT_INTERVAL == 0) turnValve(velocity);
                if (remaining % 20 == 0 && remaining < VALVE_LIMIT) turnValve(velocity * 3);
                pressure += (selection - pressure) * 0.18;
                cursor = (int) Math.round(pressure);
                progress = Math.abs(cursor - target) <= SAFE_WIDTH ? progress + 1 : 0;
                if (progress >= SAFE_TICKS) finishCheck();
                else if (--remaining == 0 || cursor <= DANGER || cursor >= 100 - DANGER) return failCheck(player, now);
            } else if (--work.nextCheck <= 0 && DURATION - work.ticks > (kind == Kind.PANEL ? WaterPanel.LIMIT : VALVE_LIMIT)) {
                beginCheck(player);
            }
            work.ticks++;
            step = work.ticks * 100 / DURATION;
            if (work.ticks >= DURATION && kind == Kind.PANEL && !work.overloaded) RoundExtras.event(player, "dry_panel");
            return work.ticks >= DURATION;
        }

        private void beginCheck(ServerPlayer player) {
            if (kind == Kind.PANEL) {
                panel = new WaterPanel();
            } else {
                var random = ThreadLocalRandom.current();
                target = random.nextInt(37, 64);
                selection = cursor = random.nextBoolean() ? 28 : 72;
                pressure = cursor;
                velocity = cursor < 50 ? LEFT : RIGHT;
                remaining = VALVE_LIMIT;
            }
            sound(player, "block.note_block.hat", 1.8f);
        }

        private boolean failCheck(ServerPlayer player, long now) {
            sound(player, panel == null ? "block.fire.extinguish" : "block.note_block.bell", 1.2f);
            int loss = DURATION * GeneratorObjective.FAILURE_PERCENT / 100;
            work.ticks = Math.max(0, work.ticks - loss);
            step = work.ticks * 100 / DURATION;
            fault = GeneratorObjective.FAILURE_DELAY * pace;
            work.blockedUntil = now + fault;
            finishCheck();
            return false;
        }

        private void turnValve(int amount) {
            selection = Math.max(0, Math.min(100, selection + amount));
        }

        private void finishCheck() {
            panel = null;
            target = progress = remaining = 0;
            work.nextCheck = GeneratorObjective.checkDelay();
        }

        boolean input(ServerPlayer player, int action) {
            if (kind == Kind.VALVE) {
                if (target > 0 && (action == LEFT || action == RIGHT)) turnValve(action * 4);
            } else if (kind == Kind.LIFT) {
                if (action == CONFIRM) return repair.complete();
                if (action >= CELL) repair.turn(action - CELL);
            } else if (kind == Kind.CABLES) {
                if (sabotage == null && action >= LINE && action < LINE + LiftBoard.Line.values().length) {
                    selection = action - LINE;
                    sabotage = new LiftBoard.Sabotage(LiftBoard.Line.values()[selection]);
                } else if (sabotage != null && action >= CELL && remaining > 0) {
                    int oldAlarm = sabotage.alarm;
                    boolean finished = sabotage.click(action - CELL);
                    if (oldAlarm == 0 && sabotage.alarm > 0) {
                        sabotage.alarm *= pace;
                        sound(player, "block.note_block.bell", 1.5f);
                    }
                    return finished;
                }
            } else if (panel != null) {
                if (panel.input(action)) finishCheck();
            }
            return false;
        }

        private void sound(ServerPlayer player, String id, float pitch) {
            var sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("minecraft", id));
            if (sound != null) player.m_9236_().m_5594_(null, pos, sound, SoundSource.BLOCKS, 1, pitch);
        }

        Hud hud() {
            if (panel != null) {
                return new Hud(id, kind, step, 0, 0, 0, panel.remaining() * pace - subTick, panel.overload(), panel.load(), 0, panel.snapshot(), pos);
            }
            if (repair != null) {
                return new Hud(id, kind, 0, 0, 0, repair.damaged(), remaining, 0, repair.connected(), 0, repair.snapshot(), null);
            }
            if (sabotage != null) {
                return new Hud(id, kind, 0, 0, 0, selection, remaining, sabotage.alarm, 0, 0, sabotage.snapshot(), null);
            }
            return new Hud(id, kind, step, cursor, target, selection, remaining * pace - subTick, fault, progress,
                    velocity, new int[0], pos);
        }
    }

    private final Map<BlockPos, RepairWork> repairs = new HashMap<>();
    private final Map<UUID, Session> sessions = new HashMap<>();

    void start(ServerPlayer player, Kind kind, BlockPos pos, Consumer<ServerPlayer> complete) {
        start(player, kind, pos, null, complete);
    }

    void repair(ServerPlayer player, BlockPos pos, LiftBoard.Repair board, Consumer<ServerPlayer> complete) {
        start(player, Kind.LIFT, pos, board, complete);
    }

    void sabotage(ServerPlayer player, BlockPos pos, java.util.function.BiConsumer<ServerPlayer, LiftBoard.Line> complete) {
        start(player, Kind.CABLES, pos, null, worker -> complete.accept(worker, sessions.get(worker.m_20148_()).sabotage.line));
    }

    private void start(ServerPlayer player, Kind kind, BlockPos pos, LiftBoard.Repair board, Consumer<ServerPlayer> complete) {
        UUID id = player.m_20148_();
        if (sessions.containsKey(id) || player.m_20161_()) return;
        if (sessions.values().stream().anyMatch(s -> s.pos.equals(pos))) {
            player.m_5661_(Component.m_237113_("Устройство уже занято."), true);
            return;
        }
        RepairWork work = kind == Kind.VALVE || kind == Kind.PANEL
                ? repairs.computeIfAbsent(pos.m_7949_(), key -> new RepairWork()) : null;
        var session = new Session(kind, pos, player.m_9236_().m_46467_(), Lockdown.round(player).rules.pace(), board, work, complete);
        sessions.put(id, session);
        HealthSync.device(player, session.hud());
    }

    boolean active(ServerPlayer player) { return sessions.containsKey(player.m_20148_()); }

    void interrupt(ServerPlayer player) {
        if (sessions.remove(player.m_20148_()) != null) HealthSync.device(player, Hud.EMPTY);
    }

    void reset(MinecraftServer server) {
        for (var id : sessions.keySet()) {
            var player = Lockdown.find(server, id);
            if (player != null) HealthSync.device(player, Hud.EMPTY);
        }
        sessions.clear();
        repairs.clear();
    }

    private static boolean valid(ServerPlayer player, Session session) {
        if (session.kind == Kind.CABLES ? !Lockdown.canSabotage(player) : !Lockdown.canWorkObjective(player)) return false;
        var facility = Lockdown.round(player).facility;
        if ((session.kind == Kind.LIFT || session.kind == Kind.CABLES) && !facility.liftPower(session.pos)
                || session.kind == Kind.PANEL && !facility.grid(session.pos)) return false;
        return !player.m_20161_() && player.m_20238_(Vec3.m_82512_(session.pos)) <= 16
                && player.m_9236_().m_46467_() - session.lastInput <= 20;
    }

    void tick(MinecraftServer server) {
        for (var entry : List.copyOf(sessions.entrySet())) {
            var player = Lockdown.find(server, entry.getKey());
            var session = entry.getValue();
            if (player == null) sessions.remove(entry.getKey());
            else if (!valid(player, session)) interrupt(player);
            else if (session.advance(player)) finish(player, session);
            else if (session.work == null && session.remaining <= 0) {
                interrupt(player);
                player.m_5661_(Component.m_237113_("Время вышло · повторите попытку"), true);
            } else if (session.kind != Kind.LIFT || session.remaining % 20 == 0) HealthSync.device(player, session.hud());
        }
    }

    void input(ServerPlayer player, int id, int action) {
        var session = sessions.get(player.m_20148_());
        if (session == null || session.id != id) return;
        if (action == CANCEL || !valid(player, session)) {
            interrupt(player);
            return;
        }
        long now = player.m_9236_().m_46467_();
        session.lastInput = now;
        if (action == HOLD) return;
        if (session.input(player, action)) finish(player, session);
        else HealthSync.device(player, session.hud());
    }

    private void finish(ServerPlayer player, Session session) {
        if (session.work != null) repairs.remove(session.pos);
        session.complete.accept(player);
        interrupt(player);
    }
}
