package lockdown.mixin;

import lockdown.ArenaLights;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.BlockLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlockLightEngine.class, remap = false)
abstract class ArenaLightEngineMixin {
    @Unique private LightChunkGetter lockdown$chunks;

    @Inject(method = "<init>(Lnet/minecraft/world/level/chunk/LightChunkGetter;)V", at = @At("RETURN"))
    private void lockdown$init(LightChunkGetter chunks, CallbackInfo ci) {
        lockdown$chunks = chunks;
    }

    @Unique private boolean lockdown$off(BlockPos pos) {
        return lockdown$chunks != null && lockdown$chunks.m_7653_() instanceof Level level
                && ArenaLights.dark(level.m_5518_(), pos);
    }

    @Inject(method = "m_284436_", at = @At("RETURN"), cancellable = true)
    private void lockdown$emission(long pos, BlockState state, CallbackInfoReturnable<Integer> cir) {
        if (cir.getReturnValue() > 0 && lockdown$off(BlockPos.m_122022_(pos))) cir.setReturnValue(0);
    }

    @Inject(method = "m_284140_", at = @At("HEAD"), cancellable = true)
    private void lockdown$chunkLight(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (lockdown$off(pos)) ci.cancel();
    }
}
