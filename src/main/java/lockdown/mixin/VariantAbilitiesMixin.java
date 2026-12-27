package lockdown.mixin;

import com.google.common.collect.ImmutableMap;
import lockdown.ClassAbility;
import lockdown.HunterAbility;
import lockdown.Lockdown;
import net.ltxprogrammer.changed.ability.AbstractAbility;
import net.ltxprogrammer.changed.ability.AbstractAbilityInstance;
import net.ltxprogrammer.changed.ability.IAbstractChangedEntity;
import net.ltxprogrammer.changed.init.ChangedAbilities;
import net.ltxprogrammer.changed.entity.VisionType;
import net.ltxprogrammer.changed.entity.variant.TransfurVariant;
import net.ltxprogrammer.changed.entity.variant.TransfurVariantInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = TransfurVariantInstance.class, remap = false)
abstract class VariantAbilitiesMixin {
    @Shadow @Final @Mutable
    public ImmutableMap<AbstractAbility<?>, AbstractAbilityInstance> abilityInstances;

    @Shadow
    public AbstractAbility<?> selectedAbility;

    @Shadow
    public AbstractAbility<?> menuAbility;

    @Shadow
    public VisionType visionType;

    @Shadow
    public abstract Player getHost();

    @Unique
    private String lockdown$role;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void lockdown$configureServer(TransfurVariant<?> variant, Player host, CallbackInfo callback) {
        if (host instanceof ServerPlayer player) {
            lockdown$replace(Lockdown.wheelRole(player));
        }
    }

    @Inject(method = "save", at = @At("RETURN"))
    private void lockdown$saveRole(CallbackInfoReturnable<CompoundTag> callback) {
        if (lockdown$role != null) {
            callback.getReturnValue().m_128359_("LockdownWheelRole", lockdown$role);
        }
    }

    @Inject(method = "load", at = @At("HEAD"))
    private void lockdown$applyNetworkRole(CompoundTag tag, CallbackInfo callback) {
        if (!(getHost() instanceof ServerPlayer) && tag.m_128425_("LockdownWheelRole", 8)) {
            lockdown$replace(tag.m_128461_("LockdownWheelRole"));
        }
    }

    @Unique
    private void lockdown$replace(String role) {
        if (role == null || role.equals(lockdown$role)) {
            return;
        }

        lockdown$role = role;
        ClassAbility ability = ClassAbility.forRole(role);
        if (ability == null) {
            abilityInstances = ImmutableMap.of();
        } else {
            if (visionType == VisionType.NIGHT_VISION) visionType = VisionType.NORMAL;
            var variant = (TransfurVariantInstance<?>) (Object) this;
            var entity = IAbstractChangedEntity.forPlayerWithVariant(getHost(), variant);
            var grab = ChangedAbilities.GRAB_ENTITY_ABILITY.get();
            var strike = HunterAbility.get(HunterAbility.Skill.STRIKE);
            var scent = HunterAbility.get(HunterAbility.Skill.SCENT);
            var passage = HunterAbility.get(HunterAbility.Skill.PASSAGE);
            abilityInstances = ImmutableMap.of(ability, ability.makeInstance(entity), grab, grab.makeInstance(entity),
                    strike, strike.makeInstance(entity), scent, scent.makeInstance(entity), passage, passage.makeInstance(entity));
        }
        selectedAbility = ability;
        menuAbility = null;
    }
}
