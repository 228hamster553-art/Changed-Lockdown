package lockdown.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ServerGamePacketListenerImpl.class, remap = false)
public interface SpawnTeleportAccessor {
    @Accessor("f_9766_")
    Vec3 lockdown$pendingPosition();
}
