package lockdown.mixin;

import com.google.common.collect.ImmutableMap;
import lockdown.ClassAbility;
import lockdown.HunterSkins;
import net.ltxprogrammer.changed.entity.ChangedEntity;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import org.spongepowered.asm.mixin.injection.Redirect;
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
    @Unique
    private ChangedEntity lockdown$baseEntity;
    @Unique
    private TransfurVariant<?> lockdown$base;

    @Shadow @Final
    protected TransfurVariant<?> parent;

    @Shadow
    public net.ltxprogrammer.changed.entity.variant.TransfurVariant.BreatheMode breatheMode;

    @Shadow
    public net.ltxprogrammer.changed.entity.UseItemMode itemUseMode;

    @Shadow
    public net.ltxprogrammer.changed.entity.MiningStrength miningStrength;

    @Redirect(method = {"getTransfurDimensions", "getTransfurEyeHeight"}, at = @At(value = "INVOKE",
            target = "Lnet/ltxprogrammer/changed/entity/variant/TransfurVariantInstance;getChangedEntity()Lnet/ltxprogrammer/changed/entity/ChangedEntity;"))
    private ChangedEntity lockdown$collision(TransfurVariantInstance<?> variant) {
        return lockdown$baseEntity == null ? variant.getChangedEntity() : lockdown$baseEntity;
    }

    @Redirect(method = {"tick", "load"}, at = @At(value = "INVOKE",
            target = "Lnet/ltxprogrammer/changed/entity/ChangedEntity;m_21204_()Lnet/minecraft/world/entity/ai/attributes/AttributeMap;"))
    private AttributeMap lockdown$attributes(ChangedEntity entity) {
        return (lockdown$baseEntity == null ? entity : lockdown$baseEntity).m_21204_();
    }

    @Redirect(method = {"tick", "canElytraGlide", "canCreativeFly"}, at = @At(value = "FIELD",
            target = "Lnet/ltxprogrammer/changed/entity/variant/TransfurVariantInstance;parent:Lnet/ltxprogrammer/changed/entity/variant/TransfurVariant;"))
    private TransfurVariant<?> lockdown$movement(TransfurVariantInstance<?> variant) {
        return lockdown$base == null ? parent : lockdown$base;
    }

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
        lockdown$base = HunterSkins.base(role, parent);
        if (lockdown$base != null) {
            lockdown$baseEntity = lockdown$base.getEntityType().m_20615_(getHost().m_9236_());
            breatheMode = lockdown$base.breatheMode;
            itemUseMode = lockdown$base.itemUseMode;
            miningStrength = lockdown$base.miningStrength;
            visionType = lockdown$base.visionType;
            ((TransfurVariantInstance<?>) (Object) this).refreshAttributes();
        }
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
            var instances = ImmutableMap.<AbstractAbility<?>, AbstractAbilityInstance>builder();
            instances.put(ability, ability.makeInstance(entity)).put(grab, grab.makeInstance(entity))
                    .put(strike, strike.makeInstance(entity)).put(passage, passage.makeInstance(entity));
            if (!role.equals("possessed")) instances.put(scent, scent.makeInstance(entity));
            var soften = net.ltxprogrammer.changed.init.ChangedRegistry.ABILITY.get()
                    .getValue(new net.minecraft.resources.ResourceLocation("changed_addon", "soften"));
            if (soften != null) instances.put(soften, soften.makeInstance(entity));
            abilityInstances = instances.build();
        }
        selectedAbility = ability;
        menuAbility = null;
    }
}
