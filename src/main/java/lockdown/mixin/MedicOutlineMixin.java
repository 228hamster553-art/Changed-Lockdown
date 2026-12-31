package lockdown.mixin;

import lockdown.HealthSync;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = LevelRenderer.class, remap = false)
abstract class MedicOutlineMixin {
    @Redirect(method = "m_109599_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;m_19876_()I"))
    private int lockdown$medicalOutline(Entity player) {
        return HealthSync.medicOutline(player.m_20148_(), player.m_19876_());
    }
}
