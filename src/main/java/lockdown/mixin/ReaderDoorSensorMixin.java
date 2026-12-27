package lockdown.mixin;

import lockdown.Lockdown;
import net.ltxprogrammer.changed.block.entity.LabDoorOpenerEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LabDoorOpenerEntity.class, remap = false)
abstract class ReaderDoorSensorMixin {
    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true)
    private static void lockdown$skipProximity(Level level, BlockPos position, BlockState state,
            LabDoorOpenerEntity opener, CallbackInfo callback) {
        if (Lockdown.readerControlsDoor(level, position)) callback.cancel();
    }
}
