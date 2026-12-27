package lockdown.mixin;

import lockdown.Lockdown;
import net.ltxprogrammer.changed.block.AbstractLabDoor;
import net.ltxprogrammer.changed.block.AbstractLargeLabDoor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {AbstractLabDoor.class, AbstractLargeLabDoor.class}, remap = false)
abstract class ReaderDoorPowerMixin {
    @Inject(method = "checkIfPowered", at = @At("HEAD"), cancellable = true)
    private void lockdown$keepReaderInControl(BlockState state, Level level, BlockPos position, CallbackInfo callback) {
        if (Lockdown.readerControlsDoor(level, position)) callback.cancel();
    }
}
