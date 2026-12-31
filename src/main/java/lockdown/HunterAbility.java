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

public final class HunterAbility extends SimpleAbility {
    public enum Skill {
        GRAB(15), STRIKE(10), SCENT(150), PASSAGE(20), SHARD(20), SOFTEN(0);

        final int cooldownSeconds;

        Skill(int cooldownSeconds) {
            this.cooldownSeconds = cooldownSeconds;
        }
    }

    private static final DeferredRegister<AbstractAbility<?>> ABILITIES = ChangedRegistry.ABILITY.createDeferred("lockdown");
    private static final Map<Skill, RegistryObject<HunterAbility>> BY_SKILL = new EnumMap<>(Skill.class);

    static {
        BY_SKILL.put(Skill.STRIKE, ABILITIES.register("hunter_strike", () -> new HunterAbility(Skill.STRIKE, "Удар",
                "Выпад на два блока. Снимает одно деление ХП. Промах замедляет на секунду.")));
        BY_SKILL.put(Skill.SCENT, ABILITIES.register("hunter_scent", () -> new HunterAbility(Skill.SCENT, "Обоняние",
                "Личная подсветка выживших на 15 секунд и расстояние до ближайшего.")));
        BY_SKILL.put(Skill.PASSAGE, ABILITIES.register("hunter_passage", () -> new HunterAbility(Skill.PASSAGE, "Проникновение",
                "Наведитесь на закрытую дверь и оставайтесь рядом 3 секунды.")));
    }

    private final Skill skill;
    private final String name;
    private final String description;

    private HunterAbility(Skill skill, String name, String description) {
        this.skill = skill;
        this.name = name;
        this.description = description;
    }

    static void register(IEventBus bus) {
        ABILITIES.register(bus);
    }

    public static HunterAbility get(Skill skill) {
        return BY_SKILL.get(skill).get();
    }

    @Override
    public Component getAbilityName(IAbstractChangedEntity entity) {
        return Component.m_237113_(name);
    }

    @Override
    public Collection<Component> getAbilityDescription(IAbstractChangedEntity entity) {
        return List.of(Component.m_237113_(description + " Перезарядка: " + skill.cooldownSeconds + " с."));
    }

    @Override
    public UseType getUseType(IAbstractChangedEntity entity) {
        return UseType.INSTANT;
    }

    @Override
    public int getCoolDown(IAbstractChangedEntity entity) {
        return 0;
    }

    @Override
    public void startUsing(IAbstractChangedEntity entity) {
        if (entity.getEntity() instanceof ServerPlayer player) Lockdown.hunterSkill(player, skill);
    }
}
