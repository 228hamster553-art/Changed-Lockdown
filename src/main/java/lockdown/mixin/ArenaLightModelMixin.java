package lockdown.mixin;

import lockdown.ArenaLightVisual;
import lockdown.ArenaLights;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = ModelBlockRenderer.class, remap = false)
abstract class ArenaLightModelMixin {
    @ModifyVariable(method = "m_111023_", at = @At("HEAD"), argsOnly = true)
    private BakedQuad lockdown$offTexture(BakedQuad quad, BlockAndTintGetter level, BlockState state, BlockPos pos) {
        return state.m_60791_() > 0 && ArenaLights.dark(level.m_5518_(), pos) ? ArenaLightVisual.off(quad) : quad;
    }
}
