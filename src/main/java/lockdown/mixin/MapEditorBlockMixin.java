package lockdown.mixin;

import lockdown.MapEditor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class MapEditorBlockMixin {
    @Inject(method = "m_6933_", at = @At("HEAD"), remap = false)
    private void lockdown$rememberBlock(BlockPos pos, BlockState state, int flags, int recursion, CallbackInfoReturnable<Boolean> callback) {
        MapEditor.capture((Level) (Object) this, pos, state);
    }
}
