package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.ltxprogrammer.changed.process.ProcessTransfur;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class LootPuddle {
    static final String TITLE = "Предметы из лужи";
    static final String TAG = "lockdown_round_puddle";
    private final SimpleContainer items = new SimpleContainer(54);
    private final List<Entity> displays = new ArrayList<>();
    private final Interaction hitbox;
    private final java.util.UUID victim;
    private boolean open = true;

    private LootPuddle(Interaction hitbox, java.util.UUID victim) {
        this.hitbox = hitbox;
        this.victim = victim;
    }

    static LootPuddle create(ServerPlayer victim, Entity killer) {
        ServerLevel level = (ServerLevel) victim.m_9236_();
        double x = victim.m_20185_();
        double z = victim.m_20189_();
        var floor = level.m_45547_(new ClipContext(new Vec3(x, victim.m_20186_() + 0.15, z),
                new Vec3(x, Math.min(victim.m_20186_() - 0.5, level.m_141937_()), z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, victim));
        double y = (floor.m_6662_() == HitResult.Type.BLOCK ? floor.m_82450_().f_82480_ : victim.m_20186_()) + 0.015;
        var hitbox = EntityType.f_271243_.m_20615_(level);
        if (hitbox == null) return null;

        var hitboxTag = new CompoundTag();
        hitboxTag.m_128350_("width", 1.12F);
        hitboxTag.m_128350_("height", 0.24F);
        hitboxTag.m_128379_("response", true);
        hitbox.m_20258_(hitboxTag);
        hitbox.m_6034_(x, y, z);
        hitbox.m_20049_(TAG);
        if (!level.m_7967_(hitbox)) return null;

        var puddle = new LootPuddle(hitbox, victim.m_20148_());
        String color = matchingColor(killer).m_41065_();
        puddle.addDisplay(level, color, x - 0.48, y, z - 0.16, 0.97F, 0.39F);
        puddle.addDisplay(level, color, x - 0.34, y, z - 0.42, 0.63F, 0.26F);
        puddle.addDisplay(level, color, x - 0.27, y, z + 0.23, 0.69F, 0.22F);

        Inventory inventory = victim.m_150109_();
        for (int i = 0; i < inventory.m_6643_(); i++) {
            puddle.items.m_6836_(i, inventory.m_8020_(i));
            inventory.m_6836_(i, ItemStack.f_41583_);
        }
        inventory.m_6596_();
        return puddle;
    }

    private void addDisplay(ServerLevel level, String color, double x, double y, double z, float width, float depth) {
        Display.BlockDisplay display = EntityType.f_268573_.m_20615_(level);
        if (display == null) return;

        var tag = new CompoundTag();
        var block = new CompoundTag();
        block.m_128359_("Name", "minecraft:" + color + "_concrete");
        tag.m_128365_("block_state", block);
        var transform = new CompoundTag();
        transform.m_128365_("translation", floats(0, 0, 0));
        transform.m_128365_("scale", floats(width, 0.035F, depth));
        transform.m_128365_("left_rotation", floats(0, 0, 0, 1));
        transform.m_128365_("right_rotation", floats(0, 0, 0, 1));
        tag.m_128365_("transformation", transform);
        tag.m_128350_("width", 2);
        tag.m_128350_("height", 1);
        display.m_20258_(tag);
        display.m_6034_(x, y, z);
        display.m_20049_(TAG);
        if (level.m_7967_(display)) displays.add(display);
    }

    private static ListTag floats(float... values) {
        var list = new ListTag();
        for (float value : values) list.add(FloatTag.m_128566_(value));
        return list;
    }

    private static DyeColor matchingColor(Entity killer) {
        if (killer instanceof Player player) {
            var form = ProcessTransfur.getPlayerTransfurVariant(player);
            if (form == null) return DyeColor.RED;
            var color = form.getTransfurColor();
            DyeColor closest = DyeColor.GRAY;
            double distance = Double.POSITIVE_INFINITY;
            for (DyeColor dye : DyeColor.values()) {
                float[] rgb = dye.m_41068_();
                double red = color.red() - rgb[0];
                double green = color.green() - rgb[1];
                double blue = color.blue() - rgb[2];
                double difference = red * red + green * green + blue * blue;
                if (difference < distance) {
                    closest = dye;
                    distance = difference;
                }
            }
            return closest;
        }
        return DyeColor.GRAY;
    }

    double targetDistance(ServerPlayer player, Vec3 eye, Vec3 end) {
        if (!open || player.m_9236_() != hitbox.m_9236_()) return Double.POSITIVE_INFINITY;
        return hitbox.m_20191_().m_82400_(0.16).m_82371_(eye, end).map(eye::m_82557_)
                .orElse(Double.POSITIVE_INFINITY);
    }

    java.util.UUID absorb(ServerPlayer player) {
        for (int i = 0; i < items.m_6643_(); i++) {
            ItemStack stack = items.m_8020_(i);
            if (stack.m_41619_()) continue;
            if (Lockdown.storeRoundItem(player, stack)) continue;
            var level = (ServerLevel) player.m_9236_();
            var drop = new net.minecraft.world.entity.item.ItemEntity(level, hitbox.m_20185_(), hitbox.m_20186_() + 0.1,
                    hitbox.m_20189_(), stack.m_41777_());
            drop.m_20334_(0, 0, 0);
            drop.m_20049_("LockdownPlayerDrop");
            if (level.m_7967_(drop)) {
                Lockdown.trackRoundDrop(player, drop);
                items.m_6836_(i, ItemStack.f_41583_);
            }
        }
        if (!items.m_7983_()) return null;
        remove();
        return victim;
    }

    boolean contains(net.minecraft.world.item.Item item) {
        for (int i = 0; i < items.m_6643_(); i++) {
            if (items.m_8020_(i).m_41720_() == item) return true;
        }
        return false;
    }

    int entityId() {
        return hitbox.m_19879_();
    }

    void open(ServerPlayer viewer) {
        if (open && Lockdown.canLootPuddle(viewer, this)) {
            viewer.m_5893_(new SimpleMenuProvider((id, inventory, player) -> new LootMenu(id, inventory),
                    Component.m_237113_(TITLE)));
        }
    }

    void remove() {
        open = false;
        hitbox.m_146870_();
        displays.forEach(Entity::m_146870_);
        items.m_6211_();
    }

    private final class LootMenu extends ChestMenu {
        LootMenu(int id, Inventory inventory) {
            super(MenuType.f_39962_, id, inventory, items, 6);
        }

        @Override
        public boolean m_6875_(Player player) {
            return open && player instanceof ServerPlayer viewer && Lockdown.canLootPuddle(viewer, LootPuddle.this)
                    && player.m_9236_() == hitbox.m_9236_() && player.m_20270_(hitbox) <= 6;
        }

        @Override
        public void m_150399_(int slot, int button, ClickType click, Player player) {
            if (slot < 0 || slot >= items.m_6643_() || !m_6875_(player)) return;
            if ((click == ClickType.PICKUP && button == 0) || click == ClickType.QUICK_MOVE) {
                take(slot, player.m_150109_());
            }
        }

        @Override
        public ItemStack m_7648_(Player player, int slot) {
            return ItemStack.f_41583_;
        }

        private void take(int slot, Inventory inventory) {
            ItemStack remaining = items.m_8020_(slot);
            if (remaining.m_41619_()) return;
            for (int i = 0; i < Lockdown.HOTBAR_SLOTS && !remaining.m_41619_(); i++) {
                ItemStack held = inventory.m_8020_(i);
                if (held.m_41619_()) {
                    inventory.m_6836_(i, remaining.m_41777_());
                    remaining.m_41764_(0);
                } else if (ItemStack.m_150942_(remaining, held)) {
                    int moved = Math.min(remaining.m_41613_(), Math.max(0, held.m_41741_() - held.m_41613_()));
                    held.m_41769_(moved);
                    remaining.m_41774_(moved);
                }
            }
            if (remaining.m_41619_()) items.m_6836_(slot, ItemStack.f_41583_);
            items.m_6596_();
            inventory.m_6596_();
        }
    }
}
