package lockdown;

import net.ltxprogrammer.changed.entity.PlayerDataExtension;
import net.ltxprogrammer.changed.init.ChangedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class DuctCrawl {
    public static final float MODEL_SCALE = 0.8f;
    public static final float SIZE = 0.48f;

    private DuctCrawl() {}

    static BlockPos occupiedDuct(Player player) {
        var pos = BlockPos.m_274446_(player.m_20191_().m_82399_());
        return player.m_9236_().m_8055_(pos).m_60713_(ChangedBlocks.DUCT.get()) ? pos : null;
    }

    static void openHatchAhead(ServerPlayer player, ServerLevel level) {
        if (player.m_20089_() != Pose.SWIMMING || !Lockdown.survivorVentCrawl(player)) return;
        var center = player.m_20191_().m_82399_();
        var pos = BlockPos.m_274446_(center);
        var look = player.m_20154_();
        for (var direction : Direction.values()) {
            var toward = Vec3.m_82528_(direction.m_122436_());
            if (look.m_82526_(toward) < 0.35) continue;
            var hatch = pos.m_121945_(direction);
            var hatchCenter = Vec3.m_82512_(hatch);
            var offset = hatchCenter.m_82546_(center);
            double distance = offset.m_82526_(toward);
            if (distance > 0.95 || offset.m_82546_(toward.m_82490_(distance)).m_82556_() > 0.25) continue;

            var state = level.m_8055_(hatch);
            if (!state.m_60713_(ChangedBlocks.VENT_HATCH.get()) || state.m_61143_(TrapDoorBlock.f_57514_)) continue;
            var duct = VentNetwork.connectedDuct(level, hatch);
            if (duct == null || !duct.equals(pos) && !duct.equals(hatch.m_121945_(direction))) continue;

            ChangedBlocks.VENT_HATCH.get().m_6227_(state, level, hatch, player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(hatchCenter, direction.m_122424_(), hatch, false));
            return;
        }
    }

    public static boolean canShrink(Player player) {
        return player instanceof PlayerDataExtension data && data.getPlayerMover() == null
                && occupiedDuct(player) != null;
    }
}
