package lockdown.mixin;

import lockdown.HealthSync;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = LocalPlayer.class, remap = false)
abstract class LungeClientMixin {
    @ModifyVariable(method = "m_6478_", at = @At("HEAD"), argsOnly = true)
    private Vec3 lockdown$animateLunge(Vec3 delta, MoverType type) {
        return type == MoverType.SELF ? HealthSync.lungeStep(delta, ((LocalPlayer) (Object) this).f_19797_) : delta;
    }
}
