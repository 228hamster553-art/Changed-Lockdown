package lockdown;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.ltxprogrammer.changed.entity.PlayerDataExtension;
import net.ltxprogrammer.changed.entity.PlayerMover;
import net.ltxprogrammer.changed.init.ChangedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class Ventilation {
    static final int CANCEL = -1, TRAVEL = -2;
    record Transition(boolean travelling) {}
    record Route(BlockPos target, String zone, String name, int meters, int seconds) {}
    record Menu(List<Route> routes) {
        void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(routes.size());
            for (var route : routes) {
                buffer.m_130064_(route.target);
                buffer.m_130070_(route.zone);
                buffer.m_130070_(route.name);
                buffer.m_130130_(route.meters);
                buffer.m_130130_(route.seconds);
            }
        }

        static Menu read(FriendlyByteBuf buffer) {
            int count = buffer.m_130242_();
            if (count < 0 || count > VentNetwork.LIMIT) throw new IllegalArgumentException("Invalid vent count");
            var routes = new ArrayList<Route>(count);
            for (int i = 0; i < count; i++) {
                routes.add(new Route(buffer.m_130135_(), buffer.m_130136_(64),
                        buffer.m_130136_(VentNetwork.NAME_LENGTH), buffer.m_130242_(), buffer.m_130242_()));
            }
            return new Menu(List.copyOf(routes));
        }
    }

    boolean softened;
    private BlockPos origin, camera;
    private List<Route> routes = List.of();
    private Route destination;

    static boolean inside(ServerPlayer player) {
        return player instanceof PlayerDataExtension data && data.isPlayerMover(PlayerMover.DUCT_MOVER.get())
                && player.m_9236_().m_8055_(player.m_20183_()).m_60713_(ChangedBlocks.DUCT.get());
    }
    private long arrives, ready, nextPressureHit;

    boolean pressureHit(boolean threatened, long now, int pace) {
        if (!threatened) {
            nextPressureHit = 0;
            return false;
        }
        if (nextPressureHit == 0) nextPressureHit = now + 60 * pace;
        if (now < nextPressureHit) return false;
        nextPressureHit = now + 60 * pace;
        return true;
    }

    static int travelSeconds(double distance) {
        return Math.max(1, (int) Math.ceil(distance / 20));
    }

    static boolean enter(ServerPlayer player, ServerLevel level, BlockPos hatch) {
        if (!Lockdown.softened(player) || Lockdown.ventLocked(player)) return false;
        return enterDuct(player, level, openDuct(level, hatch));
    }

    private static BlockPos openDuct(ServerLevel level, BlockPos hatch) {
        var state = level.m_8055_(hatch);
        return state.m_60713_(ChangedBlocks.VENT_HATCH.get()) && state.m_61143_(TrapDoorBlock.f_57514_)
                ? VentNetwork.connectedDuct(level, hatch) : null;
    }

    private static boolean enterDuct(ServerPlayer player, ServerLevel level, BlockPos duct) {
        if (duct == null || !(player instanceof PlayerDataExtension data) || data.getPlayerMover() != null
                || !level.m_45933_(player, new AABB(duct)).isEmpty()) return false;
        var mover = PlayerMover.DUCT_MOVER.get().createInstance();
        mover.ductBlock = ChangedBlocks.DUCT.get();
        data.setPlayerMover(mover);
        player.m_6210_();
        moveIntoDuct(player, level, duct);
        return true;
    }

    private static void moveIntoDuct(ServerPlayer player, ServerLevel level, BlockPos duct) {
        player.m_20334_(0, 0, 0);
        player.m_8999_(level, duct.m_123341_() + 0.5, duct.m_123342_() + 0.5, duct.m_123343_() + 0.5,
                player.m_146908_(), player.m_146909_());
        player.f_19789_ = 0;
    }

    boolean locked() { return origin != null; }
    BlockPos camera() { return camera; }
    int remaining(long now) { return (int) Math.max(0, (arrives - now + 19) / 20); }
    int cooldown(long now) { return (int) Math.max(0, (ready - now + 19) / 20); }

    private static void hint(ServerPlayer player, String message) {
        player.m_5661_(Component.m_237113_(message), true);
    }

    void toggle(ServerPlayer player, ArenaInstance arena, long now) {
        if (locked()) return;
        if (!softened) {
            softened = true;
            player.m_6858_(false);
            hint(player, "Смягчение · войдите в люк");
            return;
        }
        var level = (ServerLevel) player.m_9236_();
        var pos = player.m_20183_();
        var network = VentNetwork.get(level);
        if (!inside(player)) {
            softened = false;
            hint(player, "Смягчение выключено");
            return;
        }
        if (now < ready) {
            hint(player, "Вентиляция · " + cooldown(now) + " с");
            return;
        }
        var available = new ArrayList<Route>();
        for (var entrance : network.entrances(level, arena).values()) {
            if (pos.equals(entrance.duct())) continue;
            var hatch = entrance.label();
            double distance = Vec3.m_82512_(pos).m_82554_(Vec3.m_82512_(entrance.hatch()));
            available.add(new Route(entrance.hatch(), hatch.zone(), hatch.name(), (int) Math.round(distance), travelSeconds(distance)));
        }
        if (available.isEmpty()) {
            hint(player, "Нет доступных люков");
            return;
        }
        available.sort(Comparator.comparing(Route::zone).thenComparing(Route::name));
        routes = List.copyOf(available);
        origin = pos;
        player.m_20334_(0, 0, 0);
        HealthSync.ventMenu(player, new Menu(routes));
    }

    void choose(ServerPlayer player, int action) {
        if (!locked() || destination != null) return;
        if (action == CANCEL) {
            clear(player);
            return;
        }
        var level = (ServerLevel) player.m_9236_();
        if (action == TRAVEL) {
            if (camera == null || VentNetwork.connectedDuct(level, camera) == null || !atEntrance(player)) {
                clear(player);
                hint(player, "Люк недоступен");
                return;
            }
            destination = routes.stream().filter(route -> route.target.equals(camera)).findFirst().orElseThrow();
            arrives = level.m_46467_() + destination.seconds * 20L;
            HealthSync.ventTransition(player, true);
            restoreView(player);
            return;
        }
        if (action < 0 || action >= routes.size()) return;
        var target = routes.get(action).target;
        if (VentNetwork.connectedDuct(level, target) == null) {
            clear(player);
            hint(player, "Люк недоступен");
            return;
        }
        camera = target;
        level.m_7726_().m_8385_(player);
    }

    private boolean atEntrance(ServerPlayer player) {
        return origin.equals(player.m_20183_()) && inside(player);
    }

    private void restoreView(ServerPlayer player) {
        if (camera != null) {
            camera = null;
            ((ServerLevel) player.m_9236_()).m_7726_().m_8385_(player);
        }
        routes = List.of();
        HealthSync.ventMenu(player, new Menu(routes));
    }

    void clear(ServerPlayer player) {
        if (!locked()) return;
        if (destination == null) restoreView(player);
        else HealthSync.ventTransition(player, false);
        origin = null;
        destination = null;
        arrives = 0;
    }

    void tick(ServerPlayer player, long now) {
        if (!locked()) return;
        player.m_20334_(0, 0, 0);
        if (!atEntrance(player) || !player.m_6084_()) {
            clear(player);
            return;
        }
        if (destination == null || now < arrives) return;
        var level = (ServerLevel) player.m_9236_();
        var pos = VentNetwork.connectedDuct(level, destination.target);
        if (pos == null || !level.m_45933_(player, new AABB(pos)).isEmpty()) {
            clear(player);
            hint(player, "Выход занят · переход отменён");
            return;
        }
        moveIntoDuct(player, level, pos);
        clear(player);
        ready = now + 1200;
        RoundExtras.event(player, "vent_travel");
    }
}
