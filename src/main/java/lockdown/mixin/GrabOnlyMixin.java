package lockdown.mixin;

import lockdown.Lockdown;
import lockdown.HunterAbility;
import net.ltxprogrammer.changed.ability.AbstractAbilityInstance;
import net.ltxprogrammer.changed.ability.GrabEntityAbilityInstance;
import net.ltxprogrammer.changed.ability.IAbstractChangedEntity;
import net.ltxprogrammer.changed.entity.ai.LatexAssimilationDecision;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GrabEntityAbilityInstance.class, remap = false)
abstract class GrabOnlyMixin {
    @Shadow public boolean suited;
    @Shadow public boolean grabbedHasControl;
    @Shadow public float suitTransition;
    @Shadow public float suitTransitionO;

    @Unique
    private IAbstractChangedEntity lockdown$owner() {
        return ((AbstractAbilityInstance) (Object) this).entity;
    }

    @Inject(method = "startUsing", at = @At("HEAD"))
    private void lockdown$lunge(CallbackInfo callback) {
        var owner = lockdown$owner();
        if (Lockdown.isLockdownGrab(owner) && owner.getEntity() instanceof ServerPlayer hunter) {
            Lockdown.hunterSkill(hunter, HunterAbility.Skill.GRAB);
        }
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void lockdown$noVanillaActivation(CallbackInfo callback) {
        if (Lockdown.isLockdownGrab(lockdown$owner())) callback.cancel();
    }

    @Inject(method = "grabEntity", at = @At("HEAD"), cancellable = true)
    private void lockdown$validTarget(LivingEntity victim, CallbackInfoReturnable<Boolean> callback) {
        var owner = lockdown$owner();
        if (!Lockdown.isLockdownGrab(owner)) return;
        if (owner.getEntity() instanceof ServerPlayer hunter) {
            if (!Lockdown.canGrab(hunter, victim)) callback.setReturnValue(false);
        } else if (!(victim instanceof Player)) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "suitEntity", at = @At("HEAD"), cancellable = true)
    private void lockdown$noSuit(LivingEntity victim, CallbackInfoReturnable<Boolean> callback) {
        if (Lockdown.isLockdownGrab(lockdown$owner())) callback.setReturnValue(false);
    }

    @Inject(method = "makeAssimilationDecision", at = @At("HEAD"), cancellable = true)
    private void lockdown$noAssimilation(CallbackInfoReturnable<LatexAssimilationDecision<?>> callback) {
        if (Lockdown.isLockdownGrab(lockdown$owner())) callback.setReturnValue(null);
    }

    @Inject(method = "tickIdle", at = @At("HEAD"))
    private void lockdown$grabOnly(CallbackInfo callback) {
        if (Lockdown.isLockdownGrab(lockdown$owner())) {
            suited = false;
            grabbedHasControl = false;
            suitTransition = 0;
            suitTransitionO = 0;
        }
    }

    @Inject(method = "handleInstructions", at = @At("HEAD"), cancellable = true)
    private void lockdown$hideAssimilationInstructions(Level level, CallbackInfo callback) {
        if (Lockdown.isLockdownGrab(lockdown$owner())) callback.cancel();
    }

    @Inject(method = "applyReleaseDebuff", at = @At("HEAD"), cancellable = true)
    private void lockdown$noExtraDamage(float strength, LivingEntity victim, CallbackInfo callback) {
        if (Lockdown.isLockdownGrab(lockdown$owner())) callback.cancel();
    }
}

