package lockdown.mixin;

import lockdown.HealthSync;
import net.ltxprogrammer.changed.entity.beast.LatexHuman;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LatexHuman.class, remap = false)
abstract class MimicSkinMixin {
    @Inject(method = "getSkinTextureLocation", at = @At("HEAD"), cancellable = true)
    private void lockdown$copyAppearance(CallbackInfoReturnable<ResourceLocation> result) {
        var player = ((LatexHuman) (Object) this).getUnderlyingPlayer();
        if (player == null) return;
        var id = HealthSync.disguiseSkin(player.m_20148_());
        if (id == null) return;
        var connection = Minecraft.m_91087_().m_91403_();
        var info = connection == null ? null : connection.m_104949_(id);
        result.setReturnValue(info == null ? DefaultPlayerSkin.m_118627_(id) : info.m_105337_());
    }
}
