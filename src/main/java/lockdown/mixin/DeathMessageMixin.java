package lockdown.mixin;

import lockdown.Lockdown;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ServerPlayer.class, remap = false)
abstract class DeathMessageMixin {
    @Redirect(method = "m_6667_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/GameRules;m_46207_(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean lockdown$hideRoundDeaths(GameRules rules, GameRules.Key<GameRules.BooleanValue> key) {
        return rules.m_46207_(key) && (key != GameRules.f_46142_
                || !Lockdown.hideDeathMessage((ServerPlayer) (Object) this));
    }
}
