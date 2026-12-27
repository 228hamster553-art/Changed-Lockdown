package lockdown;

import java.util.UUID;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

final class RoundItems {
    private static final String BATON_TOKEN = "LockdownBaton";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "lockdown");
    static final RegistryObject<Item> MED_GEL = ITEMS.register("med_gel", () -> new Consumable(true));
    static final RegistryObject<Item> STIMULANT = ITEMS.register("stimulant", () -> new Consumable(false));
    static final RegistryObject<Item> ACCESS_CARD = ITEMS.register("access_card", () -> new Item(new Item.Properties().m_41487_(16)));
    static final Map<AccessZone, RegistryObject<Item>> ACCESS_CARDS = accessCards();
    static final RegistryObject<Item> LIFT_CARD = ITEMS.register("lift_card", () -> new Item(new Item.Properties().m_41487_(1)));
    static final RegistryObject<Item> REAGENT = ITEMS.register("reagent", () -> new Item(new Item.Properties().m_41487_(1)));
    static final RegistryObject<Item> SUPPLY_BOX = ITEMS.register("supply_box",
            () -> new BlockItem(StandardObjectives.BOX.get(), new Item.Properties()));
    static final RegistryObject<Item> MAP_TOOL = ITEMS.register("map_tool", () -> new Item(new Item.Properties().m_41487_(1)) {
        @Override
        public net.minecraft.network.chat.Component m_7626_(ItemStack stack) {
            var tool = MapTools.selected(stack);
            return net.minecraft.network.chat.Component.m_237113_(tool == null ? "Инструмент строителя" : "Строительство · " + tool.label);
        }
    });
    static final RegistryObject<Item> BATON = ITEMS.register("baton", Baton::new);
    static final RegistryObject<Item> READER = ITEMS.register("card_reader",
            () -> new BlockItem(AccessControl.READER.get(), new Item.Properties()));

    static final RegistryObject<Item> INTERCOM_MICROPHONE = ITEMS.register("intercom_microphone",
            () -> new BlockItem(Intercom.MICROPHONE.get(), new Item.Properties()));
    static final RegistryObject<Item> INTERCOM_SPEAKER = ITEMS.register("intercom_speaker",
            () -> new BlockItem(Intercom.SPEAKER.get(), new Item.Properties()));

    static void register(IEventBus bus) {
        ITEMS.register(bus);
    }

    private static Map<AccessZone, RegistryObject<Item>> accessCards() {
        Map<AccessZone, RegistryObject<Item>> cards = new EnumMap<>(AccessZone.class);
        for (AccessZone zone : AccessZone.values()) {
            cards.put(zone, ITEMS.register("access_card_" + zone.id,
                    () -> new Item(new Item.Properties().m_41487_(1))));
        }
        return Map.copyOf(cards);
    }

    static ItemStack accessCard(AccessZone zone) {
        return new ItemStack(ACCESS_CARDS.get(zone).get());
    }

    static AccessZone accessZone(ItemStack stack) {
        for (var entry : ACCESS_CARDS.entrySet()) {
            if (stack.m_41720_() == entry.getValue().get()) return entry.getKey();
        }
        return null;
    }

    static boolean isLocationCard(ItemStack stack) {
        return accessZone(stack) != null;
    }

    static ItemStack baton(UUID token) {
        var stack = new ItemStack(BATON.get());
        stack.m_41784_().m_128362_(BATON_TOKEN, token);
        return stack;
    }

    static boolean matchesBaton(ItemStack stack, UUID token) {
        var tag = stack.m_41783_();
        return token != null && isBaton(stack) && tag != null && tag.m_128403_(BATON_TOKEN)
                && token.equals(tag.m_128342_(BATON_TOKEN));
    }

    static boolean isBaton(ItemStack stack) {
        return stack.m_41720_() == BATON.get();
    }

    private static final class Consumable extends Item {
        private final boolean healing;

        Consumable(boolean healing) {
            super(new Item.Properties().m_41487_(8));
            this.healing = healing;
        }

        @Override
        public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.m_21120_(hand);
            if (player instanceof ServerPlayer serverPlayer && !Lockdown.useConsumable(serverPlayer, healing)) {
                return InteractionResultHolder.m_19098_(stack);
            }
            if (!level.f_46443_) stack.m_41774_(1);
            return InteractionResultHolder.m_19092_(stack, level.f_46443_);
        }
    }

    private static final class Baton extends Item {
        Baton() {
            super(new Item.Properties().m_41487_(1));
        }

        public boolean onDroppedByPlayer(ItemStack stack, Player player) {
            return false;
        }

        @Override
        public void m_6883_(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
            if (entity instanceof ServerPlayer player && !Lockdown.validBaton(player, stack)) stack.m_41774_(1);
        }
    }

    private RoundItems() {}
}
