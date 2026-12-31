package lockdown;

import java.util.UUID;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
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
import net.minecraftforge.registries.MissingMappingsEvent;
import net.minecraftforge.registries.RegistryObject;

final class RoundItems {
    private static final String BATON_TOKEN = "LockdownBaton";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "lockdown");
    static final RegistryObject<Item> STIMULANT = ITEMS.register("stimulant", Stimulant::new);
    static final RegistryObject<Item> MEDIC_SYRINGE = ITEMS.register("medic_syringe", MedicSyringe::new);
    static final RegistryObject<Item> EMPTY_SYRINGE = ITEMS.register("empty_syringe",
            () -> new Item(new Item.Properties().m_41487_(8)));
    static final RegistryObject<Item> EMPTY_STIMULANT = ITEMS.register("empty_stimulant",
            () -> new Item(new Item.Properties().m_41487_(8)));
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
    static final RegistryObject<Item> KNIFE = ITEMS.register("survivor_knife",
            () -> new Item(new Item.Properties().m_41499_(2)));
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

    static void removeLegacyItem(MissingMappingsEvent event) {
        for (var mapping : event.getMappings(Registries.f_256913_, "lockdown")) {
            if (mapping.getKey().m_135815_().equals("med_gel")) mapping.ignore();
        }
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

    private static final String BATON_HITS = "LockdownBatonHits";

    static void setBatonHits(ItemStack stack, int hits) {
        stack.m_41784_().m_128405_(BATON_HITS, hits);
    }

    static int batonCharge(ItemStack stack) {
        if (!isBaton(stack)) return 0;
        var tag = stack.m_41783_();
        return tag == null ? 4 : Math.max(0, 4 - tag.m_128451_(BATON_HITS));
    }

    static boolean matchesBaton(ItemStack stack, UUID token) {
        var tag = stack.m_41783_();
        return token != null && isBaton(stack) && tag != null && tag.m_128403_(BATON_TOKEN)
                && token.equals(tag.m_128342_(BATON_TOKEN));
    }

    static boolean isKnife(ItemStack stack) {
        return stack.m_41720_() == KNIFE.get();
    }

    static void spendKnifeHit(ItemStack stack) {
        int damage = stack.m_41773_() + 1;
        if (damage >= 2) stack.m_41774_(1);
        else stack.m_41721_(damage);
    }

    static boolean isBaton(ItemStack stack) {
        return stack.m_41720_() == BATON.get();
    }

    private static final class Stimulant extends Item {
        Stimulant() {
            super(new Item.Properties().m_41487_(1));
        }

        @Override
        public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.m_21120_(hand);
            if (level.f_46443_) return InteractionResultHolder.m_19092_(stack, true);
            return player instanceof ServerPlayer serverPlayer && Lockdown.startStimItem(serverPlayer, hand)
                    ? InteractionResultHolder.m_19092_(stack, false) : InteractionResultHolder.m_19098_(stack);
        }
    }

    private static final class MedicSyringe extends Item {
        MedicSyringe() { super(new Item.Properties().m_41487_(1)); }

        public boolean onDroppedByPlayer(ItemStack stack, Player player) { return false; }

        @Override
        public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
            var stack = player.m_21120_(hand);
            if (level.f_46443_) return InteractionResultHolder.m_19092_(stack, true);
            return player instanceof ServerPlayer server && Lockdown.startMedicInjection(server, server, hand)
                    ? InteractionResultHolder.m_19092_(stack, false) : InteractionResultHolder.m_19098_(stack);
        }
    }

    static ItemStack emptyStimulantInHand(ServerPlayer player, InteractionHand hand) {
        var stack = player.m_21120_(hand);
        boolean medical = stack.m_41720_() == MEDIC_SYRINGE.get();
        if (!medical && stack.m_41720_() != STIMULANT.get()) return stack;

        var empty = new ItemStack(medical ? EMPTY_SYRINGE.get() : EMPTY_STIMULANT.get());
        player.m_21008_(hand, empty);
        if (stack.m_41613_() > 1) {
            var remaining = stack.m_255036_(stack.m_41613_() - 1);
            if (!Lockdown.storeRoundItem(player, remaining)) {
                var drop = player.m_7197_(remaining, false, true);
                if (drop != null) Lockdown.trackRoundDrop(player, drop);
            }
        }
        player.m_150109_().m_6596_();
        return empty;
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
