package lockdown;

import net.ltxprogrammer.changed.block.entity.OpenableDoor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

record DoorPassage(ServerLevel level, BlockPos door, BlockState state, Vec3 origin, Direction direction, long endsAt) {
    private static final int DURATION = 60;
    private static final double REACH = 3;

    static DoorPassage start(ServerPlayer hunter, long now) {
        var level = (ServerLevel) hunter.m_9236_();
        Vec3 eyes = hunter.m_20299_(1);
        Vec3 end = eyes.m_82549_(hunter.m_20252_(1).m_82490_(REACH));
        var hit = level.m_45547_(new ClipContext(eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, hunter));
        if (hit.m_6662_() != HitResult.Type.BLOCK) return null;
        BlockPos door = hit.m_82425_().m_7949_();
        BlockState state = level.m_8055_(door);
        if (!closed(level, door, state) || !Lockdown.round(hunter).facility.doorAllowed(AccessControl.anchor(state, door))) return null;
        Direction axis = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
        Vec3 origin = hunter.m_20182_();
        double side = origin.m_82546_(Vec3.m_82512_(door)).m_82526_(Vec3.m_82528_(axis.m_122436_()));
        if (Math.abs(side) < 0.5) return null;
        Direction direction = side > 0 ? axis.m_122424_() : axis;
        return new DoorPassage(level, door, state, origin, direction, now + DURATION * Lockdown.round(hunter).rules.pace());
    }

    private static boolean closed(ServerLevel level, BlockPos door, BlockState state) {
        if (state.m_60734_() instanceof DoorBlock) return !state.m_61143_(DoorBlock.f_52727_);
        return state.m_60734_() instanceof OpenableDoor changed && state.m_61138_(HorizontalDirectionalBlock.f_54117_)
                && !changed.isOpen(state, level, door);
    }

    boolean valid(ServerPlayer hunter) {
        return hunter.m_9236_() == level && hunter.m_20182_().m_82557_(origin) <= 0.75 * 0.75
                && level.m_8055_(door) == state && closed(level, door, state)
                && Lockdown.round(hunter).facility.doorAllowed(AccessControl.anchor(state, door));
    }

    boolean cross(ServerPlayer hunter) {
        BlockPos farSide = door.m_121945_(direction);
        double x = farSide.m_123341_() + 0.5;
        double z = farSide.m_123343_() + 0.5;
        double y = Math.floor(origin.f_82480_);
        var destination = new ArenaSetup.Point(level.m_46472_().m_135782_(), x, y, z,
                hunter.m_146908_(), hunter.m_146909_());
        if (!destination.isSafe(hunter, level)) return false;
        Vec3 feet = hunter.m_20182_();
        var body = hunter.m_20191_().m_82386_(x - feet.f_82479_, y - feet.f_82480_, z - feet.f_82481_);
        if (!level.m_45756_(hunter, body)) return false;
        hunter.m_20334_(0, 0, 0);
        hunter.f_19789_ = 0;
        return destination.teleport(hunter);
    }
}
