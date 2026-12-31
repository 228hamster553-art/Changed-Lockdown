package lockdown.mixin;

import lockdown.Lockdown;
import net.ltxprogrammer.changed.block.entity.LabDoorOpenerEntity;
import net.ltxprogrammer.changed.block.entity.OpenableDoor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LabDoorOpenerEntity.class, remap = false)
abstract class ReaderDoorSensorMixin {
    @Unique
    private long lockdown$closeAfter;

    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true)
    private static void lockdown$skipProximity(Level level, BlockPos position, BlockState state,
            LabDoorOpenerEntity opener, CallbackInfo callback) {
        if (!Lockdown.readerControlsDoor(level, position)) return;
        callback.cancel();
        if (Lockdown.publicKeypadDoor(level, position) && state.m_60734_() instanceof OpenableDoor door) {
            ((ReaderDoorSensorMixin) (Object) opener).lockdown$closeWhenClear(level, position, state, door);
        }
    }

    @Unique
    private void lockdown$closeWhenClear(Level level, BlockPos position, BlockState state, OpenableDoor door) {
        if (!door.isOpen(state, level, position)) {
            lockdown$closeAfter = 0;
            return;
        }
        long now = level.m_46467_();
        if (lockdown$closeAfter == 0 || !level.m_6443_(LivingEntity.class,
                door.getDetectionSize(state, level, position), LabDoorOpenerEntity::canOpenDoor).isEmpty()) {
            lockdown$closeAfter = now + 60;
        } else if (now >= lockdown$closeAfter) {
            door.closeDoor(state, level, position);
            lockdown$closeAfter = 0;
        }
    }
}
