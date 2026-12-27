package lockdown;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.ltxprogrammer.changed.ability.AbstractAbility;
import net.ltxprogrammer.changed.ability.IAbstractChangedEntity;
import net.ltxprogrammer.changed.ability.SimpleAbility;
import net.ltxprogrammer.changed.init.ChangedRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class ClassAbility extends SimpleAbility {
    private static final DeferredRegister<AbstractAbility<?>> ABILITIES =
            ChangedRegistry.ABILITY.createDeferred("lockdown");
    private static final Map<Lockdown.Role, RegistryObject<ClassAbility>> BY_ROLE =
            new EnumMap<>(Lockdown.Role.class);

    static {
        for (Lockdown.Role role : Lockdown.Role.values()) {
            if (role.hunter) {
                BY_ROLE.put(role, ABILITIES.register(role.id(), () -> new ClassAbility(role)));
            }
        }
    }

    private final Lockdown.Role role;

    private ClassAbility(Lockdown.Role role) {
        this.role = role;
    }

    static void register(IEventBus modBus) {
        ABILITIES.register(modBus);
    }

    public static ClassAbility forRole(String id) {
        for (var entry : BY_ROLE.entrySet()) {
            if (entry.getKey().id().equals(id)) {
                return entry.getValue().get();
            }
        }
        return null;
    }

    @Override
    public Component getAbilityName(IAbstractChangedEntity entity) {
        return Component.m_237113_(role.abilityName());
    }

    @Override
    public Collection<Component> getAbilityDescription(IAbstractChangedEntity entity) {
        return List.of(Component.m_237113_(role.ability));
    }

    @Override
    public boolean canUse(IAbstractChangedEntity entity) {
        return !(entity.getEntity() instanceof ServerPlayer player) || !Lockdown.abilitiesLocked(player);
    }

    @Override
    public void startUsing(IAbstractChangedEntity entity) {
        if (entity.getEntity() instanceof ServerPlayer player && role.id().equals(Lockdown.wheelRole(player))) {
            Lockdown.ability(player.m_20203_());
        }
    }
}

