package lockdown;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

final class FloorLoot extends ItemEntity {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "lockdown");
    static final RegistryObject<EntityType<FloorLoot>> TYPE = ENTITIES.register("floor_loot",
            () -> EntityType.Builder.<FloorLoot>m_20704_(FloorLoot::new, MobCategory.MISC)
                    .m_20699_(0.35F, 0.18F).m_20702_(5).m_20712_("lockdown:floor_loot"));

    private FloorLoot(EntityType<? extends ItemEntity> type, Level level) {
        super(type, level);
        m_20242_(true);
        m_149678_();
    }

    static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }

    static FloorLoot spawn(ServerLevel level, BlockPos position, ItemStack stack) {
        FloorLoot drop = new FloorLoot(TYPE.get(), level);
        String identity = "lockdown:floor_loot/" + level.m_46472_().m_135782_() + "/" + position.m_121878_();
        drop.m_20084_(UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)));
        drop.m_6034_(position.m_123341_() + 0.5, position.m_123342_() + 0.025, position.m_123343_() + 0.5);
        drop.m_32045_(stack.m_41777_());
        drop.m_20334_(0, 0, 0);
        return level.m_7967_(drop) ? drop : null;
    }

    @Override
    public boolean m_6087_() {
        return m_6084_();
    }

    @Override
    public void m_6123_(Player player) {}

    @Override
    public boolean m_6469_(DamageSource source, float damage) {
        return false;
    }
}
