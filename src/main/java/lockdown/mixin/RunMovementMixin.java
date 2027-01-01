package lockdown.mixin;

import lockdown.RunClient;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = LivingEntity.class, remap = false)
abstract class RunMovementMixin {
    @ModifyVariable(method = "m_7023_", at = @At("HEAD"), argsOnly = true)
    private Vec3 lockdown$steerSprint(Vec3 input) {
        return (Object) this instanceof LocalPlayer player ? RunClient.steer(player, input) : input;
    }
}
