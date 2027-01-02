package lockdown;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

final class StandardObjectives {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "lockdown");
    static final net.minecraft.world.level.block.state.properties.IntegerProperty ANGLE =
            net.minecraft.world.level.block.state.properties.IntegerProperty.m_61631_("angle", 0, 7);
    private static final net.minecraft.world.phys.shapes.VoxelShape STRAIGHT = Block.m_49796_(3, 0, 3, 13, 10, 13);
    private static final net.minecraft.world.phys.shapes.VoxelShape DIAGONAL = diagonal();

    private static net.minecraft.world.phys.shapes.VoxelShape diagonal() {
        var shape = net.minecraft.world.phys.shapes.Shapes.m_83040_();
        for (int x = 1; x < 15; x++) {
            int radius = (int)Math.ceil(7.071 - Math.abs(x + .5 - 8));
            if (radius > 0) shape = net.minecraft.world.phys.shapes.Shapes.m_83110_(shape,
                    Block.m_49796_(x, 0, 8 - radius, x + 1, 10, 8 + radius));
        }
        return shape;
    }

    static boolean box(net.minecraft.world.level.block.state.BlockState state) {
        return state.m_60713_(BOX.get()) || state.m_60713_(OPEN_BOX.get());
    }

    static net.minecraft.world.level.block.state.BlockState boxState(net.minecraft.world.level.block.state.BlockState state, boolean open) {
        return (open ? OPEN_BOX : BOX).get().m_49966_().m_61124_(ANGLE, state.m_61143_(ANGLE));
    }

    static final RegistryObject<Block> BOX = BLOCKS.register("supply_box", SupplyBox::new);
    static final RegistryObject<Block> OPEN_BOX = BLOCKS.register("supply_box_open", SupplyBox::new);

    private static final class SupplyBox extends Block {
        SupplyBox() {
            super(properties("oak_planks").m_60955_());
            m_49959_(m_49966_().m_61124_(ANGLE, 0));
        }

        @Override protected void m_7926_(net.minecraft.world.level.block.state.StateDefinition.Builder<Block, net.minecraft.world.level.block.state.BlockState> builder) {
            builder.m_61104_(ANGLE);
        }

        @Override public net.minecraft.world.phys.shapes.VoxelShape m_5939_(net.minecraft.world.level.block.state.BlockState state,
                net.minecraft.world.level.BlockGetter level, BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context) {
            return m_5940_(state, level, pos, context);
        }

        @Override
        public net.minecraft.world.phys.shapes.VoxelShape m_5940_(net.minecraft.world.level.block.state.BlockState state,
                net.minecraft.world.level.BlockGetter level, BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context) {
            return state.m_61143_(ANGLE) % 2 == 0 ? STRAIGHT : DIAGONAL;
        }
    }
    static final RegistryObject<Block> PUMP = BLOCKS.register("water_pump", () -> new Block(properties("iron_block")));
    static final RegistryObject<Block> PANEL = BLOCKS.register("water_panel", () -> new Block(properties("iron_block")));
    static final RegistryObject<Block> FISSURE = BLOCKS.register("fissure", () -> new Block(properties("deepslate")));

    private final Set<GlobalPos> pumps = new HashSet<>();
    private final Set<GlobalPos> panels = new HashSet<>();
    private final Set<GlobalPos> boxes = new HashSet<>();
    private final Set<BlockPos> unopened = new HashSet<>();
    private final Set<AccessZone> requiredCards = java.util.EnumSet.noneOf(AccessZone.class);
    private final Set<AccessZone> remainingCards = java.util.EnumSet.noneOf(AccessZone.class);
    private int generators, pumpsPlaced, panelsPlaced;
    private boolean fissurePlaced;
    private int pouredAt = -1;

    private static BlockBehaviour.Properties properties(String block) {
        return BlockBehaviour.Properties.m_60926_(ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", block)));
    }

    static void register(IEventBus bus) { BLOCKS.register(bus); }

    void reset(ServerLevel level) {
        for (var point : boxes) {
            BlockPos pos = point.m_122646_();
            if (point.m_122640_().equals(level.m_46472_()) && level.m_8055_(pos).m_60713_(OPEN_BOX.get())) {
                var state = level.m_8055_(pos);
                var config = MapLayout.get(level).boxLoot.get(Lockdown.arena(level, pos).original(pos));
                if (config == null || config.refill() || !config.spent()) level.m_7731_(pos, boxState(state, false), 3);
            }
        }
        pumps.clear();
        panels.clear();
        boxes.clear();
        unopened.clear();
        requiredCards.clear();
        remainingCards.clear();
        generators = pumpsPlaced = panelsPlaced = 0;
        fissurePlaced = false;
        pouredAt = -1;
    }

    void inspectArena(ServerLevel level, ArenaInstance arena, RoundRules rules) {
        var setup = ArenaSetup.get(level.m_7654_());
        requiredCards.addAll(AccessControl.get(level).linkedZones(level, arena));
        if (!rules.standard()) {
            for (var exit : setup.exits()) {
                if (exit.kind().card != null) requiredCards.add(exit.kind().card);
            }
        }
        remainingCards.addAll(java.util.EnumSet.allOf(AccessZone.class));
        var bounds = setup.bounds(level);
        for (var pos : BlockPos.m_121940_(arena.at(bounds[0]), arena.at(bounds[1]))) {
            var state = level.m_8055_(pos);
            if (state.m_60713_(PUMP.get())) pumpsPlaced++;
            if (state.m_60713_(PANEL.get())) panelsPlaced++;
            if (state.m_60713_(FISSURE.get())) fissurePlaced = true;
            if (state.m_60713_(net.ltxprogrammer.changed.init.ChangedBlocks.GENERATOR.get())
                    && pos.equals(GeneratorObjective.center(level, pos)) && GeneratorObjective.valid(level, pos)) {
                generators++;
            }
            if (box(state)) {
                var loot = MapLayout.get(level).boxLoot.get(arena.original(pos));
                boolean open = loot != null && !loot.refill() && loot.spent();
                if (open != state.m_60713_(OPEN_BOX.get())) level.m_7731_(pos, boxState(state, open), 3);
                if (!open && loot == null) unopened.add(pos.m_7949_());
            }
        }
    }

    boolean hasPower(int needed) { return generators >= needed; }
    boolean hasWaterRoute() { return pumpsPlaced >= 2 && panelsPlaced >= 2; }
    boolean hasBoxes() { return !unopened.isEmpty(); }
    boolean canUseRupture(int elapsed, RoundRules rules) {
        return fissurePlaced && (pouredAt >= 0 || elapsed <= rules.pouringDeadline());
    }

    int repairedPumps() { return pumps.size(); }
    int repairedPanels() { return panels.size(); }
    boolean reagentPoured() { return pouredAt >= 0; }
    boolean ruptureReady(int elapsed, RoundRules rules) { return pouredAt >= 0 && elapsed >= pouredAt + rules.reactionTime(); }

    private static boolean near(ServerPlayer player, GlobalPos pos) {
        BlockPos at = pos.m_122646_();
        return player.m_9236_().m_46472_().equals(pos.m_122640_())
                && player.m_20275_(at.m_123341_() + 0.5, at.m_123342_() + 0.5, at.m_123343_() + 0.5) <= 16;
    }

    boolean use(ServerPlayer player, ServerLevel level, BlockPos pos, RoundRules rules, int elapsed) {
        var state = level.m_8055_(pos);
        boolean box = state.m_60713_(BOX.get()) || state.m_60713_(OPEN_BOX.get());
        boolean pump = state.m_60713_(PUMP.get());
        boolean panel = state.m_60713_(PANEL.get());
        boolean fissure = state.m_60713_(FISSURE.get());
        if (!box && !pump && !panel && !fissure) return false;
        var point = GlobalPos.m_122643_(level.m_46472_(), pos.m_7949_());
        if (!near(player, point)) return true;
        if (box && player.m_20161_()) {
            double bonus = Lockdown.labCardBonus(player, elapsed);
            String chances = "Карта зоны 100% · карта лифта 0,5%";
            if (bonus > 0) chances += " · доп. карта " + String.format(java.util.Locale.forLanguageTag("ru"), "%.1f%%", bonus);
            message(player, chances);
            return true;
        }
        if (!Lockdown.canWorkObjective(player)) return true;
        if (box) {
            if (boxes.contains(point) || state.m_60713_(OPEN_BOX.get())) {
                message(player, "Коробка уже обыскана.");
            } else if (level.m_7731_(pos, boxState(state, true), 3)) {
                boxes.add(point);
                unopened.remove(pos);
                var round = Lockdown.round(player);
                var original = round.arena.original(pos);
                var map = MapLayout.get(level);
                var loot = map.boxLoot.get(original);
                if (loot == null) search(player, level, elapsed);
                else {
                    if (!loot.refill() && !round.practice) {
                        map.boxLoot.put(original, loot.spent(true));
                        map.m_77762_();
                    }
                    var found = new java.util.ArrayList<String>();
                    if (!loot.stack().m_41619_() && level.m_213780_().m_188503_(100) < loot.chance()) {
                        giveCard(player, level, loot.stack().m_41777_(), found);
                    }
                    message(player, found.isEmpty() ? "Коробка пуста." : "Найдено · " + String.join(" · ", found));
                }
            }
        } else if (!rules.standard()) {
            message(player, "Объект доступен в стандартном режиме.");
        } else if (panel && !Lockdown.round(player).facility.grid(pos)) {
            message(player, "Щиток обесточен.");
        } else if (fissure) {
            if (pouredAt >= 0) message(player, "Реагент залит. Разлом откроется на " + rules.opensAt(ExitSite.Kind.RUPTURE) / RoundRules.MINUTE + "-й минуте.");
            else if (elapsed > rules.pouringDeadline()) message(player, "Поздно заливать реагент.");
            else {
                int slot = find(player, RoundItems.REAGENT.get());
                if (slot < 0) message(player, "Нужен реагент из газовой или водной зоны.");
                else {
                    player.m_150109_().m_8020_(slot).m_41774_(1);
                    player.m_150109_().m_6596_();
                    pouredAt = elapsed;
                    Lockdown.objectiveCompleted(player, RoundPoints.Task.REAGENT);
                    message(player, "Реагент залит. Разлом откроется на " + rules.opensAt(ExitSite.Kind.RUPTURE) / RoundRules.MINUTE + "-й минуте.");
                }
            }
        } else if ((pump ? pumps : panels).contains(point)) {
            message(player, "Устройство уже работает.");
        } else {
            var kind = pump ? DeviceGame.Kind.VALVE : DeviceGame.Kind.PANEL;
            Lockdown.devices(player).start(player, kind, pos, worker -> completeRepair(worker, pump ? pumps : panels, point));
        }
        return true;
    }

    private void completeRepair(ServerPlayer player, Set<GlobalPos> devices, GlobalPos point) {
        if (!devices.add(point)) return;
        Lockdown.objectiveCompleted(player, devices == pumps ? RoundPoints.Task.VALVE : RoundPoints.Task.PANEL);
        message(player, "Водная зона · вентили " + pumps.size() + "/2 · щитки " + panels.size() + "/2");
    }

    private void search(ServerPlayer player, ServerLevel level, int elapsed) {
        var random = level.m_213780_();
        int boxesLeft = unopened.size() + 1;
        int count = Math.max(1, (requiredCards.size() + boxesLeft - 1) / boxesLeft);
        var found = new java.util.ArrayList<String>();
        for (int i = 0; i < count; i++) {
            giveCard(player, level, nextCard(level), found);
        }
        if (random.m_188500_() < 0.005f) {
            giveCard(player, level, new ItemStack(RoundItems.LIFT_CARD.get()), found);
        }
        if (random.m_188500_() * 100 < Lockdown.labCardBonus(player, elapsed)) {
            giveCard(player, level, nextCard(level), found);
            RoundExtras.event(player, "lab_card");
        }
        message(player, "Найдено · " + String.join(" · ", found));
    }

    private ItemStack nextCard(ServerLevel level) {
        if (remainingCards.isEmpty()) remainingCards.addAll(java.util.EnumSet.allOf(AccessZone.class));
        var choices = requiredCards.isEmpty() ? remainingCards : requiredCards;
        int index = level.m_213780_().m_188503_(choices.size());
        var zone = choices.stream().skip(index).findFirst().orElseThrow();
        requiredCards.remove(zone);
        remainingCards.remove(zone);
        return RoundItems.accessCard(zone);
    }

    private static void giveCard(ServerPlayer player, ServerLevel level, ItemStack item, java.util.List<String> found) {
        found.add(item.m_41786_().getString());
        if (Lockdown.storeRoundItem(player, item)) return;
        var drop = new net.minecraft.world.entity.item.ItemEntity(level, player.m_20185_(), player.m_20186_() + 0.15,
                player.m_20189_(), item);
        drop.m_20334_(0, 0, 0);
        drop.m_20049_("LockdownPlayerDrop");
        if (level.m_7967_(drop)) Lockdown.trackRoundDrop(player, drop);
    }

    static int find(ServerPlayer player, net.minecraft.world.item.Item item) {
        for (int i = 0; i < Lockdown.HOTBAR_SLOTS; i++) {
            if (player.m_150109_().m_8020_(i).m_41720_() == item) return i;
        }
        return -1;
    }

    private static void message(ServerPlayer player, String text) {
        player.m_5661_(Component.m_237113_(text), true);
    }
}
