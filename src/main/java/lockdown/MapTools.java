package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.DustParticleOptions;
import org.joml.Vector3f;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.BlockHitResult;

final class MapTools {
    private static final String MODE = "LockdownMapTool";
    private static final String CORNER = "LockdownBuildCorner";
    private static final int MAX_FILL = 4096;
    static final DustParticleOptions SURVIVOR_MARKER = new DustParticleOptions(new Vector3f(0.35f, 0.9f, 0.45f), 1.4f);
    static final DustParticleOptions HUNTER_MARKER = new DustParticleOptions(new Vector3f(1, 0.32f, 0.28f), 1.4f);
    static final DustParticleOptions LOBBY_MARKER = new DustParticleOptions(new Vector3f(0.42f, 0.67f, 1), 1.4f);
    static final DustParticleOptions EXIT_MARKER = new DustParticleOptions(new Vector3f(1, 0.82f, 0.28f), 1.4f);


    enum Tool {
        SURVIVOR("survivor", "Спавн выживших", "ПКМ — добавить точку · Shift + ПКМ — убрать её"),
        HUNTER("hunter", "Спавн охотников", "ПКМ — добавить точку · Shift + ПКМ — убрать её"),
        LOBBY("lobby", "Точка лобби", "ПКМ по полу · Shift + ПКМ — убрать"),
        EXIT("exit", "Выход", "Радиус 1,5 блока · Shift + ПКМ по центру — убрать"),
        CARGO("cargo", "Грузовой лифт", "ПКМ по полу — поставить зону грузового лифта"),
        EMERGENCY("emergency", "Служебный лифт", "ПКМ по полу — поставить зону служебного лифта"),
        GATE("gate", "Главный выход 1", "ПКМ по полу — поставить зону главного выхода 1"),
        DECON("decon", "Главный выход 2", "ПКМ по полу — поставить зону главного выхода 2"),
        LOOT("loot", "Лут на полу", "Предмет во второй руке · Shift + ПКМ — убрать лут"),
        BOX("box", "Коробка с припасами", "ПКМ по полу · Shift + ПКМ по коробке — убрать"),
        PUMP("pump", "Насос с вентилем", "ПКМ по полу · стандартный маршрут"),
        PANEL("panel", "Щиток водной зоны", "ПКМ по полу · стандартный маршрут"),
        RUPTURE("rupture", "Выход через разлом", "ПКМ по полу — зона разлома и блок для реагента"),
        GENERATOR("generator", "Генератор", "ПКМ по полу · нужно место 3×3"),
        DOOR("door", "Дверь 3×3", "ПКМ по полу · нужно место 3×3"),
        READER("reader", "Кейпад", "ПКМ по стене · ПКМ по кейпаду, затем по двери"),
        ACCESS("access", "Доступ к двери", "Карта во второй руке · ПКМ по двери"),
        MICROPHONE("microphone", "Микрофон", "ПКМ по опоре · устанавливает микрофон"),
        SPEAKER("speaker", "Громкоговоритель", "ПКМ по опоре · устанавливает громкоговоритель"),
        VENT("vent", "Люк вентиляции", "ПКМ по люку Changed — назвать · Shift + ПКМ — убрать название"),
        INTERCOM("intercom", "Связь интеркома", "ПКМ по микрофону, затем по громкоговорителям"),
        FILL("fill", "Заполнить область", "Блок во второй руке · отметьте два угла · Shift — сброс"),
        LIGHT("light", "Освещение", "ПКМ по грани · ставит морской фонарь"),
        INSPECT("inspect", "Проверка карты", "ПКМ по блоку · координаты и настроенные точки"),
        EXIT_WIDE("exit_wide", "Широкий выход", "Радиус 4 блока · Shift + ПКМ по центру — убрать"),
        MARKERS("markers", "Показать метки карты", "Зелёные — выжившие, красные — охотники, синие — лобби, жёлтые — выходы"),
        REMOVE_SURVIVOR("remove_survivor", "Удалить спавн выживших", SURVIVOR),
        REMOVE_HUNTER("remove_hunter", "Удалить спавн охотников", HUNTER),
        REMOVE_EXIT("remove_exit", "Удалить выход", EXIT),
        POWER("power", "Распределение питания", "ПКМ: щиток → генератор → два устройства · Shift + ПКМ — сброс"),
        DOOR_SMALL("door_small", "Раздвижная дверь 2×2", "ПКМ по полу · две створки"),
        VENT_PLACE("vent_place", "Поставить люк Changed", "ПКМ по опоре · ставит штатный люк");

        final String id;
        final String label;
        final String hint;
        final Tool removalTarget;

        Tool(String id, String label, Tool target) {
            this.id = id;
            this.label = label;
            this.hint = "ПКМ по полу под центром метки · удаляется одна точка";
            this.removalTarget = target;
        }

        boolean showsMarkers() {
            return this == MARKERS || removalTarget != null;
        }

        Tool(String id, String label, String hint) {
            this.id = id;
            this.label = label;
            this.hint = hint;
            this.removalTarget = null;
        }
    }

    private MapTools() {}

    static List<ItemStack> kit() {
        var items = new ArrayList<ItemStack>();
        items.add(new ItemStack(RoundItems.MAP_TOOL.get()));
        for (AccessZone zone : AccessZone.values()) items.add(RoundItems.accessCard(zone));
        items.add(new ItemStack(RoundItems.REAGENT.get()));
        return items;
    }

    static boolean isToolkit(ItemStack stack) {
        return stack.m_41720_() == RoundItems.MAP_TOOL.get();
    }

    static Tool selected(ItemStack stack) {
        var tag = stack.m_41783_();
        if (tag == null) return null;
        String id = tag.m_128461_(MODE);
        for (var tool : Tool.values()) if (tool.id.equals(id)) return tool;
        return null;
    }

    static boolean isTool(ItemStack stack) {
        return isToolkit(stack) || selected(stack) != null;
    }

    static void configureVent(ServerPlayer player, int index, String name) {
        var zones = AccessZone.values();
        name = name.strip();
        if (!Lockdown.canEdit(player) || !Lockdown.editing(player) || !isToolkit(player.m_21205_())
                || index < 0 || index >= zones.length || name.isEmpty() || name.length() > VentNetwork.NAME_LENGTH
                || name.chars().anyMatch(Character::isISOControl)) return;
        var tag = player.m_21205_().m_41784_();
        tag.m_128359_("VentZone", zones[index].id);
        tag.m_128359_("VentName", name);
        select(player, Tool.VENT.ordinal());
    }

    static void select(ServerPlayer player, int index) {
        var tools = Tool.values();
        ItemStack stack = player.m_21205_();
        if (!Lockdown.canEdit(player) || !Lockdown.editing(player) || !isToolkit(stack)
                || index < 0 || index >= tools.length) return;
        Tool tool = tools[index];
        var tag = stack.m_41784_();
        if (selected(stack) != tool) tag.m_128473_(CORNER);
        tag.m_128359_(MODE, tool.id);
        player.m_150109_().m_6596_();
        player.m_5661_(Component.m_237113_(tool.label + " · " + tool.hint), true);
    }

    static String use(ServerPlayer player, ServerLevel level, BlockHitResult hit) {
        if (level != player.m_20194_().m_129783_()) return "Настраивайте карту в основном мире.";
        Tool tool = selected(player.m_21205_());
        if (tool == null) return "ПКМ в воздухе — выбрать инструмент.";
        BlockPos clicked = hit.m_82425_();
        Direction face = hit.m_82434_();

        return switch (tool) {
            case BOX, PUMP, PANEL -> {
                var block = switch (tool) {
                    case BOX -> StandardObjectives.BOX.get();
                    case PUMP -> StandardObjectives.PUMP.get();
                    default -> StandardObjectives.PANEL.get();
                };
                if (player.m_20161_() && (level.m_8055_(clicked).m_60713_(block)
                        || tool == Tool.BOX && level.m_8055_(clicked).m_60713_(StandardObjectives.OPEN_BOX.get()))) {
                    level.m_46961_(clicked, false);
                    if (tool == Tool.BOX) MapLayout.get(level).boxLoot.remove(clicked);
                    MapLayout.get(level).m_77762_();
                    yield "Убрано.";
                }
                BlockPos at = clicked.m_7494_();
                if (face != Direction.UP || !FloorLootSpawns.hasSpace(level, at)) yield "Нужно свободное место над полом.";
                var state = block.m_49966_();
                if (tool == Tool.BOX) state = state.m_61124_(StandardObjectives.ANGLE, MapEditor.angle(player));
                yield level.m_7731_(at, state, 3) ? "Установлено." : "Не удалось поставить блок.";
            }
            case RUPTURE -> buildRupture(player, level, clicked, face);
            case READER -> AccessControl.get(level).placeOrLink(player, level, clicked, face);
            case ACCESS -> configureAccess(player, level, clicked);
            case POWER -> FacilityWiring.get(level).edit(player, level, clicked);
            case MICROPHONE -> placeBlock(player, hit, new ItemStack(RoundItems.INTERCOM_MICROPHONE.get()));
            case SPEAKER -> placeBlock(player, hit, new ItemStack(RoundItems.INTERCOM_SPEAKER.get()));
            case VENT_PLACE -> placeBlock(player, hit, new ItemStack(net.ltxprogrammer.changed.init.ChangedBlocks.VENT_HATCH.get()));
            case VENT -> VentNetwork.get(level).edit(player, level, clicked);
            case INTERCOM -> Intercom.use(player, level, clicked) ? null : "Выберите микрофон или громкоговоритель.";
            case FILL -> fill(player, level, clicked.m_121945_(face));
            case LIGHT -> placeBlock(player, hit, new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("minecraft", "sea_lantern"))));
            case MARKERS -> null;
            case INSPECT -> clicked.m_123341_() + " " + clicked.m_123342_() + " " + clicked.m_123343_()
                    + " · " + ArenaSetup.get(player.m_20194_()).summary();
            default -> face == Direction.UP ? useOnFloor(player, level, clicked.m_7494_(), tool)
                    : "Наведитесь на верхнюю грань пола.";
        };
    }

    private static String configureAccess(ServerPlayer player, ServerLevel level, BlockPos clicked) {
        AccessZone zone = RoundItems.accessZone(player.m_21206_());
        if (zone == null) return "Возьмите карту локации во вторую руку.";
        String result = AccessControl.get(level).setZone(level, clicked, zone);
        return result != null ? result : "Выберите запертую дверь Changed.";
    }

    private static String placeBlock(ServerPlayer player, BlockHitResult hit, ItemStack stack) {
        var block = (BlockItem) stack.m_41720_();
        return block.m_40576_(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit)).m_19077_()
                ? "Установлено." : "Нужны свободное место и подходящая опора.";
    }

    private static String fill(ServerPlayer player, ServerLevel level, BlockPos at) {
        var tag = player.m_21205_().m_41784_();
        if (player.m_20161_()) {
            tag.m_128473_(CORNER);
            return "Выбор области сброшен.";
        }
        if (!(player.m_21206_().m_41720_() instanceof BlockItem block)) return "Возьмите блок во вторую руку.";
        var state = block.m_40614_().m_49966_();
        if (state.m_155947_() || !state.m_60804_(level, at)) return "Нужен обычный цельный блок, например бетон.";
        if (!tag.m_128441_(CORNER)) {
            tag.m_128356_(CORNER, at.m_121878_());
            return "Первый угол отмечен. Выберите второй.";
        }
        BlockPos first = BlockPos.m_122022_(tag.m_128454_(CORNER));
        int minX = Math.min(first.m_123341_(), at.m_123341_()), maxX = Math.max(first.m_123341_(), at.m_123341_());
        int minY = Math.min(first.m_123342_(), at.m_123342_()), maxY = Math.max(first.m_123342_(), at.m_123342_());
        int minZ = Math.min(first.m_123343_(), at.m_123343_()), maxZ = Math.max(first.m_123343_(), at.m_123343_());
        if ((long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1) > MAX_FILL) {
            return "Область слишком большая · максимум " + MAX_FILL + " блоков.";
        }
        var positions = BlockPos.m_121976_(minX, minY, minZ, maxX, maxY, maxZ);
        for (BlockPos pos : positions) {
            if (level.m_151570_(pos) || !level.m_6857_().m_61937_(pos) || !level.m_46805_(pos)) {
                return "Вся область должна быть в загруженной части мира.";
            }
        }
        int placed = 0;
        for (BlockPos pos : positions) {
            if (level.m_8055_(pos).m_60795_() && state.m_60710_(level, pos) && level.m_7731_(pos, state, 3)) placed++;
        }
        tag.m_128473_(CORNER);
        return "Поставлено блоков: " + placed + ".";
    }

    private static String useOnFloor(ServerPlayer player, ServerLevel level, BlockPos at, Tool tool) {
        boolean remove = player.m_20161_() || tool.removalTarget != null;
        if (tool.removalTarget != null) tool = tool.removalTarget;
        if (tool == Tool.CARGO || tool == Tool.EMERGENCY || tool == Tool.GATE || tool == Tool.DECON) {
            var setup = ArenaSetup.get(player.m_20194_());
            var point = new ArenaSetup.Point(level.m_46472_().m_135782_(), at.m_123341_() + 0.5,
                    at.m_123342_(), at.m_123343_() + 0.5, player.m_6350_().m_122435_(), 0);
            if (remove) return setup.markPoint(Tool.EXIT, point, true);
            return setup.placeExit(level, point, ExitSite.Kind.valueOf(tool.name()));
        }
        if (tool == Tool.LOOT) {
            var loot = FloorLootSpawns.get(level);
            if (remove) return loot.remove(level, at) ? "Точка лута удалена." : "Здесь нет лута.";
            ItemStack item = player.m_21206_().m_41777_();
            if (item.m_41619_() || isTool(item)) return "Возьмите предмет во вторую руку.";
            item.m_41764_(1);
            if (!loot.add(level, at, item)) return "Место занято.";
            FloorLootSpawns.refresh(level, at, item, true);
            return "Лут · " + item.m_41786_().getString();
        }
        if (tool == Tool.DOOR || tool == Tool.DOOR_SMALL || tool == Tool.GENERATOR) {
            if (remove) return "Для удаления двери или генератора сломайте блок в творческом режиме.";
            Direction facing = player.m_6350_().m_122424_();
            if (tool == Tool.DOOR_SMALL) {
                return AccessControl.placeSmall(level, at, facing) ? "Дверь 2×2 установлена." : "Освободите проём и карманы створок.";
            }
            boolean placed = tool == Tool.DOOR ? AccessControl.placeDoor(level, at.m_7494_(), facing)
                    : GeneratorObjective.place(level, at.m_7494_(), facing);
            return placed ? "Установлено." : "Нужно свободное место 3×3 и твёрдый пол.";
        }
        if (!remove && (!FloorLootSpawns.hasSpace(level, at) || !level.m_8055_(at.m_7494_()).m_60795_())) {
            return "Нужно два свободных блока над полом.";
        }
        return ArenaSetup.get(player.m_20194_()).markPoint(tool, new ArenaSetup.Point(
                level.m_46472_().m_135782_(), at.m_123341_() + 0.5, at.m_123342_(),
                at.m_123343_() + 0.5, player.m_146908_(), 0), remove);
    }

    private static String buildRupture(ServerPlayer player, ServerLevel level, BlockPos clicked, Direction face) {
        var block = StandardObjectives.FISSURE.get();
        var setup = ArenaSetup.get(player.m_20194_());
        var point = new ArenaSetup.Point(level.m_46472_().m_135782_(), clicked.m_123341_() + 0.5,
                clicked.m_123342_() + 1, clicked.m_123343_() + 0.5, 0, 0);
        if (player.m_20161_()) {
            if (level.m_8055_(clicked).m_60713_(block)) {
                level.m_7731_(clicked, ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", "gray_concrete")).m_49966_(), 3);
            }
            return setup.markPoint(Tool.EXIT, point, true);
        }
        if (face != Direction.UP || !FloorLootSpawns.hasSpace(level, clicked.m_7494_())) return "Нужен свободный пол.";
        String result = setup.placeExit(level, point, ExitSite.Kind.RUPTURE);
        if (setup.exits().stream().anyMatch(exit -> exit.kind() == ExitSite.Kind.RUPTURE && exit.point().equals(point))) {
            level.m_7731_(clicked, block.m_49966_(), 3);
        }
        return result;
    }

    static void link(ServerLevel level, BlockPos reader, Direction face, BlockPos door, AccessZone zone) {
        var state = AccessControl.READER.get().m_49966_().m_61124_(HorizontalDirectionalBlock.f_54117_, face);
        if (!state.m_60710_(level, reader)) throw new IllegalStateException("Нет опоры для считывателя");
        level.m_7731_(reader, state, 3);
        var access = AccessControl.get(level);
        String error = access.changeLink(level, reader, door, true);
        if (error != null) throw new IllegalStateException(error);
        access.setZone(level, door, zone);
    }
}
