package lockdown;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

final class DeviceGame {
    enum Stage { CODE, RELAY, BALANCE, VALVE, WIRE, CLAMP }
    enum Kind {
        LIFT(Stage.CODE, Stage.RELAY, Stage.BALANCE),
        VALVE(Stage.VALVE, Stage.BALANCE, Stage.CLAMP),
        CABLES(Stage.WIRE, Stage.CODE, Stage.CLAMP),
        PANEL(Stage.CODE, Stage.RELAY);

        final Stage[] stages;
        Kind(Stage... stages) { this.stages = stages; }
    }

    static final int LEFT = -1, RIGHT = 1, UP = 2, DOWN = 3, CONFIRM = 4;
    static final int HOLD = 0, CANCEL = 5, PRESS_LEFT = 6, PRESS_RIGHT = 7, PRESS_SPACE = 8;
    static final int SHOW_TICKS = 40, CODE_SIZE = 4, BALANCE_TICKS = 50;
    static final int CODE_TIME = 100;
    static final int RELAY_TOLERANCE = 7, WIRE_TOLERANCE = 7, VALVE_TOLERANCE = 2, BALANCE_TOLERANCE = 7;
    static final int CLAMP_TOLERANCE = 3;
    private static final int FAULT_TIME = 15;

    record Hud(int id, Kind kind, int step, int cursor, int target, int selection, int remaining,
               int fault, int progress, int code, boolean holding) {
        static final Hud EMPTY = new Hud(0, Kind.LIFT, 0, 0, 0, 0, 0, 0, 0, 0, false);
        boolean active() { return id != 0; }
        Stage stage() { return kind.stages[step]; }

        void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(id);
            if (!active()) return;
            buffer.m_130130_(kind.ordinal());
            buffer.m_130130_(step);
            buffer.m_130130_(cursor);
            buffer.m_130130_(target);
            buffer.m_130130_(selection);
            buffer.m_130130_(remaining);
            buffer.m_130130_(fault);
            buffer.m_130130_(progress);
            buffer.m_130130_(code);
            buffer.writeBoolean(holding);
        }

        static Hud read(FriendlyByteBuf buffer) {
            int id = buffer.m_130242_();
            if (id == 0) return EMPTY;
            return new Hud(id, Kind.values()[buffer.m_130242_()], buffer.m_130242_(), buffer.m_130242_(),
                    buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(),
                    buffer.m_130242_(), buffer.m_130242_(), buffer.readBoolean());
        }
    }

    static int symbol(int code, int index) {
        return switch ((code >> (index * 2)) & 3) {
            case 0 -> LEFT;
            case 1 -> RIGHT;
            case 2 -> UP;
            default -> DOWN;
        };
    }

    private static final class Session {
        final int id;
        final Kind kind;
        final BlockPos pos;
        final Consumer<ServerPlayer> complete;
        int step, cursor, target, direction, selection, velocity, remaining, fault, progress, code;
        boolean holding;
        long lastInput, lastStroke = -2;

        Session(Kind kind, BlockPos pos, long now, Consumer<ServerPlayer> complete) {
            id = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
            this.kind = kind;
            this.pos = pos.m_7949_();
            this.complete = complete;
            lastInput = now;
            beginStage();
        }

        Stage stage() { return kind.stages[step]; }

        void beginStage() {
            var random = ThreadLocalRandom.current();
            cursor = target = selection = direction = velocity = remaining = progress = code = 0;
            holding = false;
            switch (stage()) {
                case CODE -> {
                    code = random.nextInt(256);
                    remaining = SHOW_TICKS + CODE_TIME;
                }
                case RELAY -> {
                    selection = random.nextBoolean() ? LEFT : RIGHT;
                    target = random.nextInt(22, 79);
                    velocity = random.nextBoolean() ? 3 : -3;
                    cursor = velocity > 0 ? 0 : 100;
                }
                case BALANCE -> {
                    cursor = 50;
                    target = random.nextInt(25, 76);
                    velocity = random.nextBoolean() ? 1 : -1;
                    remaining = 140;
                }
                case VALVE -> {
                    cursor = 50;
                    target = random.nextBoolean() ? random.nextInt(70, 95) : random.nextInt(6, 31);
                    remaining = 75;
                }
                case WIRE -> {
                    selection = 1;
                    target = random.nextInt(3);
                    velocity = 3;
                }
                case CLAMP -> target = random.nextInt(40, 71);
            }
        }

        void fail() {
            fault = FAULT_TIME;
            if (kind == Kind.CABLES || kind == Kind.VALVE) step = 0;
            beginStage();
        }

        boolean advance() {
            if (fault > 0) {
                fault--;
                return false;
            }
            if (remaining > 0 && --remaining == 0) {
                fail();
                return false;
            }
            switch (stage()) {
                case CODE -> { }
                case VALVE -> {
                    velocity += Integer.signum(direction * 3 - velocity);
                    cursor = clamp(cursor + velocity);
                }
                case RELAY, WIRE -> {
                    cursor = clamp(cursor + velocity);
                    if (cursor == 0 || cursor == 100) velocity = -velocity;
                }
                case BALANCE -> {
                    target += velocity;
                    if (target == 20 || target == 80) velocity = -velocity;
                    cursor = clamp(cursor + direction * 3);
                    progress = Math.abs(cursor - target) <= BALANCE_TOLERANCE ? progress + 1 : 0;
                    return progress >= BALANCE_TICKS;
                }
                case CLAMP -> {
                    if (holding && (cursor += 2) > target + clampTolerance()) fail();
                }
            }
            return false;
        }

        private static int clamp(int value) { return Math.max(0, Math.min(100, value)); }

        boolean input(int action) {
            switch (stage()) {
                case CODE -> {
                    if (remaining > CODE_TIME || action == HOLD) return false;
                    if (action != symbol(code, progress)) {
                        fail();
                        return false;
                    }
                    return ++progress == CODE_SIZE;
                }
                case RELAY -> {
                    if (action == HOLD) return false;
                    if (action == selection && Math.abs(cursor - target) <= RELAY_TOLERANCE) return true;
                    fail();
                }
                case VALVE -> {
                    if (action == CONFIRM) {
                        if (velocity == 0 && Math.abs(cursor - target) <= VALVE_TOLERANCE) return true;
                        fail();
                    } else direction = direction(action);
                }
                case BALANCE -> direction = direction(action);
                case WIRE -> {
                    if (action == LEFT || action == RIGHT) selection = Math.floorMod(selection + action, 3);
                    if (action == CONFIRM) {
                        if (selection == target && Math.abs(cursor - 50) <= WIRE_TOLERANCE) return true;
                        fail();
                    }
                }
                case CLAMP -> {
                    if (action == PRESS_SPACE) holding = true;
                    else if (holding && action == HOLD) {
                        if (Math.abs(cursor - target) <= clampTolerance()) return true;
                        fail();
                    }
                }
            }
            return false;
        }

        private int clampTolerance() {
            return kind == Kind.VALVE ? CLAMP_TOLERANCE : 6;
        }

        private static int direction(int action) {
            return action == PRESS_LEFT ? LEFT : action == PRESS_RIGHT ? RIGHT : 0;
        }

        Hud hud() {
            return new Hud(id, kind, step, cursor, target, selection, remaining, fault, progress,
                    stage() == Stage.CODE && remaining > CODE_TIME ? code : 0, holding);
        }
    }

    private final Map<UUID, Session> sessions = new HashMap<>();

    void start(ServerPlayer player, Kind kind, BlockPos pos, Consumer<ServerPlayer> complete) {
        UUID id = player.m_20148_();
        if (sessions.containsKey(id) || player.m_20161_()) return;
        if (sessions.values().stream().anyMatch(s -> s.pos.equals(pos) && s.kind == kind)) {
            player.m_5661_(net.minecraft.network.chat.Component.m_237113_("Устройство уже занято."), true);
            return;
        }
        var session = new Session(kind, pos, player.m_9236_().m_46467_(), complete);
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
    }

    private static boolean valid(ServerPlayer player, Session session) {
        if (session.kind == Kind.CABLES ? !Lockdown.canSabotage(player) : !Lockdown.canWorkObjective(player)) return false;
        return !player.m_20161_() && player.m_20238_(Vec3.m_82512_(session.pos)) <= 16
                && player.m_9236_().m_46467_() - session.lastInput <= 20;
    }

    void tick(MinecraftServer server) {
        for (var entry : java.util.List.copyOf(sessions.entrySet())) {
            var player = Lockdown.find(server, entry.getKey());
            var session = entry.getValue();
            if (player == null) sessions.remove(entry.getKey());
            else if (!valid(player, session)) interrupt(player);
            else if (session.advance()) finishStage(player, session);
            else HealthSync.device(player, session.hud());
        }
    }

    void input(ServerPlayer player, int id, int action) {
        var session = sessions.get(player.m_20148_());
        if (session == null || session.id != id || action < LEFT || action > PRESS_SPACE) return;
        if (action == CANCEL || !valid(player, session)) {
            interrupt(player);
            return;
        }
        long now = player.m_9236_().m_46467_();
        session.lastInput = now;
        if (session.fault > 0) return;
        if (action != HOLD && action < CANCEL) {
            if (now - session.lastStroke < 2) return;
            session.lastStroke = now;
        }
        if (session.input(action)) finishStage(player, session);
        else HealthSync.device(player, session.hud());
    }

    private void finishStage(ServerPlayer player, Session session) {
        if (++session.step == session.kind.stages.length) {
            interrupt(player);
            session.complete.accept(player);
        } else {
            session.beginStage();
            HealthSync.device(player, session.hud());
        }
    }
}
