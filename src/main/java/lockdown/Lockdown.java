package lockdown;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.ltxprogrammer.changed.entity.variant.TransfurVariant;
import net.ltxprogrammer.changed.Changed;
import net.ltxprogrammer.changed.ability.GrabEntityAbilityInstance;
import net.ltxprogrammer.changed.init.ChangedSounds;
import net.ltxprogrammer.changed.network.packet.GrabEntityPacket;
import net.minecraftforge.network.PacketDistributor;
import net.ltxprogrammer.changed.ability.IAbstractChangedEntity;
import net.ltxprogrammer.changed.entity.ChangedEntity;
import net.ltxprogrammer.changed.init.ChangedAbilities;
import net.ltxprogrammer.changed.init.ChangedRegistry;
import net.ltxprogrammer.changed.process.TransfurEvents;
import net.minecraft.world.entity.LivingEntity;
import net.ltxprogrammer.changed.init.ChangedTransfurVariants;
import net.ltxprogrammer.changed.process.ProcessTransfur;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/** Forge 1.20.1 runtime SRG mappings. No Changed assets are bundled. */
@Mod("lockdown")
public final class Lockdown {
    enum Role {

        LAB_ASSISTANT("Лаборант", false, "4 ХП. Медгель и стимуляторы действуют дольше, чаще попадаются карты. Активный стимулятор: 40 с, затем интоксикация."),
        GUARD("Охранник", false, "5 ХП и 1 защита, окно 3,5 с, устойчивость к падению. Дубинка на 50 с и подсветка союзников."),
        STALKER("Сталкер", true, "Почти невидим на 6 секунд. Та же маскировка включается после 5 секунд приседа."),
        RUNNER("Бегун", true, "Ускорение"),
        CONDUIT("Проводник", true, "Обнаружение ближайших выживших"),
        BRUTE("Громила", true, "На 7 секунд убирает отбрасывание от ударов");

        final String label;
        final boolean hunter;
        final String ability;

        Role(String label, boolean hunter, String ability) {
            this.label = label;
            this.hunter = hunter;
            this.ability = ability;
        }

        int maxHealth() {
            return hunter ? 8 : this == GUARD ? 5 : 4;
        }

        String defaultForm() {
            var form = switch (this) {
                case STALKER -> ChangedTransfurVariants.LATEX_SNOW_LEOPARD_MALE.getId();
                case RUNNER -> ChangedTransfurVariants.DARK_LATEX_WOLF_MALE.getId();
                case CONDUIT -> ChangedTransfurVariants.LATEX_CROCODILE.getId();
                case BRUTE -> ChangedTransfurVariants.WHITE_LATEX_KNIGHT.getId();
                default -> throw new IllegalStateException("Only hunters have a default Changed form");
            };
            return form.toString();
        }
        String id(){return name().toLowerCase(Locale.ROOT);}

        String abilityName() {
            return switch (this) {
                case LAB_ASSISTANT -> "Мобилизирующий стимулятор";
                case GUARD -> "Дубинка";
                case STALKER -> "Скрытность";
                case RUNNER -> "Рывок";
                case CONDUIT -> "Отметка цели";
                case BRUTE -> "Стойкость";
            };
        }

        String icon() {
            return id();
        }
    }
    public static final int HOTBAR_SLOTS = 5;
    private static final int START_DELAY = 3 * 20;
    enum Phase { LOBBY, COUNTDOWN, RUNNING, FINAL, WRAP_UP }
    private static final Pattern FORM=Pattern.compile("changed:[a-z0-9_./-]+");
    private static final Map<MinecraftServer, Games> GAMES = new WeakHashMap<>();

    private static final class Games {
        final Round common = new Round(new LobbyRoom());
        final Map<Integer, Round> rooms = new LinkedHashMap<>();
        int nextId = 1;

        Round of(UUID id) {
            for (var round : rooms.values()) {
                if (round.room.contains(id) || round.roles.containsKey(id)
                        || round.returnOnRespawn.containsKey(id) || round.lobbyOnRespawn.contains(id)) return round;
            }
            return common;
        }

        void prune() {
            rooms.values().removeIf(round -> !round.room.exists() && round.phase == Phase.LOBBY
                    && round.returnOnRespawn.isEmpty() && round.lobbyOnRespawn.isEmpty());
        }

        List<Round> all() {
            var result = new ArrayList<Round>(rooms.values());
            result.add(common);
            return result;
        }
    }

    private static Games games(MinecraftServer server) {
        return GAMES.computeIfAbsent(server, ignored -> new Games());
    }

    private static Round round(ServerPlayer player) {
        return games(player.m_20194_()).of(player.m_20148_());
    }

    private static Round round(CommandSourceStack source) {
        var player = source.m_230896_();
        return player == null ? games(source.m_81377_()).common : round(player);
    }

    static List<LobbyProtocol.RoomInfo> directory(MinecraftServer server) {
        var list = new ArrayList<LobbyProtocol.RoomInfo>();
        games(server).rooms.forEach((id, round) -> {
            if (round.room.exists()) list.add(round.room.info(id, round.phase != Phase.LOBBY));
        });
        return list;
    }

    static void sendLobby(ServerPlayer player, boolean open, String notice) {
        round(player).room.send(player, open, notice);
    }

    static Phase phase(ServerPlayer player) { return round(player).phase; }

    static ArenaInstance arena(ServerPlayer player) { return round(player).arena; }

    static ArenaInstance arena(ServerLevel level, BlockPos pos) {
        for (var round : games(level.m_7654_()).all()) {
            if (round.arena.contains(pos)) return round.arena;
        }
        return ArenaInstance.BASE;
    }

    static boolean sameGame(ServerPlayer first, ServerPlayer second) {
        return round(first) == round(second);
    }

    static boolean inGame(ServerPlayer player, GeneratorObjective objective) {
        return round(player).generators == objective;
    }

    static boolean inGame(ServerPlayer player, ExitObjective objective) {
        return round(player).exits == objective;
    }
    private static final System.Logger LOG=System.getLogger("Lockdown");
    public Lockdown() {
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ClassAbility.register(modBus);
        HunterAbility.register(modBus);
        RoundItems.register(modBus);
        AccessControl.register(modBus);
        ExitSite.register(modBus);
        Intercom.register(modBus);
        FloorLoot.register(modBus);
        StandardObjectives.register(modBus);
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, CombatConfig.SPEC);
        HealthSync.register();
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(B01Map.class);
    }

    /** Null leaves ordinary Changed forms alone. An empty role disables the wheel on the test map. */
    public static String wheelRole(ServerPlayer player) {
        MinecraftServer server = player.m_20194_();
        if (server == null) {
            return null;
        }
        Round round = round(player);
        Role role = round.roles.get(player.m_20148_());
        if (role != null && role.hunter) {
            return role.id();
        }
        return TestArena.get(server).ready() || round.room.exists() ? "" : null;
    }
    private static MutableComponent text(String s){return Component.m_237113_(s);}
    private static void tell(ServerPlayer p,String s){
        if (phase(p) != Phase.LOBBY) p.m_5661_(text(s), true);
        else p.m_213846_(text("[LOCKDOWN] "+s));
    }
    private static int reply(CommandSourceStack src,String s,boolean ok){if(ok)src.m_288197_(() -> text("[LOCKDOWN] "+s),false);else src.m_81352_(text("[LOCKDOWN] "+s));return ok?1:0;}
    static List<ServerPlayer> online(MinecraftServer s){return s.m_6846_().m_11314_();}
    static ServerPlayer find(MinecraftServer s,UUID id){for(ServerPlayer p:online(s))if(p.m_20148_().equals(id))return p;return null;}
    private static void broadcast(MinecraftServer s,Round r,String message){for(ServerPlayer p:online(s))if(r.roles.containsKey(p.m_20148_()))tell(p,message);}
    private static boolean admin(CommandSourceStack s){return s.m_6761_(2);}
    private static LiteralArgumentBuilder<CommandSourceStack> literal(String s){return LiteralArgumentBuilder.literal(s);}
    private static final class Round {
        Phase phase=Phase.LOBBY;
        int ticks, duration=25*60*20;
        int spawnWait;
        String startError;
        final Map<UUID, ArenaSetup.Point> spawnPoints = new HashMap<>();
        RoundRules rules = RoundRules.FREE;
        final DeviceGame devices = new DeviceGame();
        final StandardObjectives objectives = new StandardObjectives();
        final Set<ItemEntity> looseDrops = new HashSet<>();
        final Map<UUID,Role> roles=new LinkedHashMap<>();
        final LobbyRoom room;
        ArenaInstance arena = ArenaInstance.BASE;

        Round(LobbyRoom room) { this.room = room; }
        final Map<UUID, EditorSession> editors = new HashMap<>();
        final EnumSet<LobbyProtocol.Modifier> modifiers = EnumSet.noneOf(LobbyProtocol.Modifier.class);
        final EnumMap<Role,String> forms=new EnumMap<>(Role.class);
        final Map<UUID,String> resolved=new HashMap<>();
        final Set<UUID> transformed=new HashSet<>(), eliminated=new HashSet<>(), escaped=new HashSet<>();
        final Set<UUID> abandoned = new HashSet<>();
        final Map<UUID, Integer> kills = new HashMap<>();
        final Map<UUID, Integer> tasks = new HashMap<>();
        final GeneratorObjective generators = new GeneratorObjective();
        final ExitObjective exits = new ExitObjective();
        final Map<UUID,Integer> cooldown=new HashMap<>();
        final Map<UUID, Vitals> vitals = new HashMap<>();
        final Set<UUID> lobbyOnRespawn = new HashSet<>();
        final Map<UUID, ArenaSetup.Point> returnPoints = new HashMap<>();
        final Map<UUID, ArenaSetup.Point> returnOnRespawn = new HashMap<>();
        boolean checkWinAfterDeath;
        final Set<UUID> approvedTransformations = new HashSet<>();
        final Map<Integer, LootPuddle> puddles = new HashMap<>();
        final Set<UUID> pendingReset=new HashSet<>();
        final Map<UUID,GameType> previousModes=new HashMap<>(), pendingModes=new HashMap<>();

    }
    private static final class Vitals {
        final int maximum;
        final Stamina stamina;
        final Adrenaline adrenaline = new Adrenaline();
        final CombatState combat;
        final Set<GlobalPos> searchedCrates = new HashSet<>();
        final Set<UUID> searchedDrops = new HashSet<>();
        GlobalPos openingCrate;
        long openingCrateAt;
        final EnumMap<HunterAbility.Skill, Long> hunterCooldowns = new EnumMap<>(HunterAbility.Skill.class);
        long scentUntil;
        long hunterReadyAt;
        ArenaSetup.Point lastSafe;
        UUID pendingGrab;
        HunterLunge lunge;
        DoorPassage passage;
        int current;
        long nextHeal;
        long nextEnvironmentalHit;
        long braceUntil;
        long fadeUntil;
        int crouchTicks;
        int camouflage;
        ServerPlayer grabbedPlayer;
        int grabTicks;

        Vitals(int maximum, Role role) {
            this.maximum = maximum;
            this.current = maximum;
            stamina = new Stamina(role.hunter, role != Role.GUARD);
            combat = new CombatState(role == Role.GUARD);
        }

        void sync(ServerPlayer player) {
            HealthSync.send(player, current, maximum, combat.shield, combat.maxShield, combat.unstable);
        }
    }

    @SubscribeEvent public void register(RegisterCommandsEvent e){
        var root=literal("lockdown").executes(c->menu(c.getSource()))
            .then(literal("status").executes(c->status(c.getSource())))
            .then(literal("unstuck").executes(c -> {
                ServerPlayer player = c.getSource().m_230896_();
                return player != null && unstuck(player) ? 1 : 0;
            }))
            .then(literal("leave").requires(Lockdown::admin).executes(c->leave(c.getSource())))
            .then(literal("ability").executes(c->ability(c.getSource())))
            .then(literal("map").requires(Lockdown::admin).executes(c->buildMap(c.getSource())))
            .then(literal("lobby").executes(c->menu(c.getSource())))
            .then(literal("edit").requires(Lockdown::admin)
                .then(literal("on").executes(c->edit(c.getSource(), true)))
                .then(literal("off").executes(c->edit(c.getSource(), false))))
            .then(literal("exit").requires(Lockdown::admin)
                .then(literal("add").executes(c->configureExit(c.getSource(), false)))
                .then(literal("clear").executes(c->configureExit(c.getSource(), true))));
        var join=literal("join").requires(Lockdown::admin); var form=literal("form").requires(Lockdown::admin);
        for(Role r:Role.values()){
            join.then(literal(r.id()).executes(c->choose(c.getSource(),r)));
            if(r.hunter)form.then(literal(r.id()).then(net.minecraft.commands.Commands.m_82129_("variant",StringArgumentType.greedyString())
                .suggests((c,b)->{ServerPlayer p=c.getSource().m_230896_();if(p==null)return b.buildFuture();for(String v:variants(p))if(v.startsWith(b.getRemaining().toLowerCase(Locale.ROOT)))b.suggest(v);return b.buildFuture();})
                .executes(c->setForm(c.getSource(),r,StringArgumentType.getString(c,"variant")))));
        }
        root.then(join).then(form).then(literal("start").requires(Lockdown::admin)
            .executes(c->startLegacy(c.getSource(),25)).then(net.minecraft.commands.Commands.m_82129_("minutes",IntegerArgumentType.integer(1,60)).executes(c->startLegacy(c.getSource(),IntegerArgumentType.getInteger(c,"minutes")))))
            .then(literal("stop").requires(Lockdown::admin).executes(c -> stop(c.getSource())))
            .then(literal("spawn").requires(Lockdown::admin).then(literal("survivor").executes(c->setSpawn(c.getSource(),false))).then(literal("hunter").executes(c->setSpawn(c.getSource(),true))))
            .then(literal("escape").requires(Lockdown::admin).then(net.minecraft.commands.Commands.m_82129_("player",net.minecraft.commands.arguments.EntityArgument.m_91466_()).executes(c->escape(c.getSource(),net.minecraft.commands.arguments.EntityArgument.m_91474_(c,"player"),null))))
            .then(literal("forms").requires(Lockdown::admin).executes(c->listForms(c.getSource())));
        root.then(literal("access").requires(Lockdown::admin)
                .then(accessCommand("link", true))
                .then(accessCommand("unlink", false))
                .then(literal("cache").then(net.minecraft.commands.Commands.m_82129_("position", BlockPosArgument.m_118239_())
                        .executes(c -> placeLoot(c.getSource(), BlockPosArgument.m_118242_(c, "position"),
                                new ItemStack(RoundItems.ACCESS_CARD.get()))))));
        root.then(literal("loot").requires(Lockdown::admin)
                .then(literal("add").then(net.minecraft.commands.Commands.m_82129_("position", BlockPosArgument.m_118239_())
                        .then(net.minecraft.commands.Commands.m_82129_("item", ItemArgument.m_235279_(e.getBuildContext()))
                                .executes(c -> placeLoot(c.getSource(), BlockPosArgument.m_118242_(c, "position"),
                                        ItemArgument.m_120963_(c, "item").m_120980_(1, false))))))
                .then(literal("remove").then(net.minecraft.commands.Commands.m_82129_("position", BlockPosArgument.m_118239_())
                        .executes(c -> removeLoot(c.getSource(), BlockPosArgument.m_118242_(c, "position"))))));
        root.then(literal("tools").requires(Lockdown::admin)
                .executes(c -> tools(c.getSource()))
                .then(literal("go").then(literal("survivor").executes(c -> visitPoint(c.getSource(), false)))
                        .then(literal("hunter").executes(c -> visitPoint(c.getSource(), true))))
                .then(literal("check").executes(c -> reply(c.getSource(),
                        ArenaSetup.get(c.getSource().m_81377_()).summary(), true)))
                .then(literal("points").executes(c -> showMapPoints(c.getSource())))
                .then(literal("remove")
                        .then(removePointCommand(MapTools.Tool.SURVIVOR))
                        .then(removePointCommand(MapTools.Tool.HUNTER))
                        .then(removePointCommand(MapTools.Tool.EXIT))));
        e.getDispatcher().register(root);
    }

    private static int menu(CommandSourceStack source) {
        ServerPlayer player = source.m_230896_();
        if (player == null) return reply(source, "Меню доступно игроку в мире.", false);
        if (editing(player)) return edit(source, false);
        round(player).room.send(player, true, "");
        return 1;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> accessCommand(String name, boolean add) {
        return literal(name).then(net.minecraft.commands.Commands.m_82129_("reader", BlockPosArgument.m_118239_())
                .then(net.minecraft.commands.Commands.m_82129_("door", BlockPosArgument.m_118239_())
                        .executes(c -> configureAccess(c.getSource(), BlockPosArgument.m_118242_(c, "reader"),
                                BlockPosArgument.m_118242_(c, "door"), add))));
    }

    private static int configureAccess(CommandSourceStack source, BlockPos position, BlockPos door, boolean add) {
        if (phase(source.m_81377_()) != Phase.LOBBY) return reply(source, "Доступ настраивается между раундами.", false);
        var level = source.m_81372_();
        String error = AccessControl.get(level).changeLink(level, position, door, add);
        return error == null
                ? reply(source, add ? "Дверь привязана к считывателю." : "Дверь отвязана от считывателя.", true)
                : reply(source, error, false);
    }

    private static int placeLoot(CommandSourceStack source, BlockPos position, ItemStack item) {
        if (phase(source.m_81377_()) != Phase.LOBBY) return reply(source, "Точки лута настраиваются между раундами.", false);
        var level = source.m_81372_();
        if (!FloorLootSpawns.get(level).add(level, position, item)) {
            return reply(source, "Укажите свободный блок над твёрдым полом.", false);
        }
        FloorLootSpawns.refresh(level, position, item, true);
        return reply(source, "Точка лута на полу добавлена.", true);
    }

    private static int removeLoot(CommandSourceStack source, BlockPos position) {
        if (phase(source.m_81377_()) != Phase.LOBBY) return reply(source, "Точки лута настраиваются между раундами.", false);
        var level = source.m_81372_();
        return FloorLootSpawns.get(level).remove(level, position)
                ? reply(source, "Точка лута удалена.", true)
                : reply(source, "В этих координатах нет точки лута.", false);
    }

    public static boolean manualPickup(ServerPlayer player) {
        return inCombat(round(player));
    }

    static boolean canUseReader(ServerPlayer player) {
        return activeVitals(player) != null || editing(player);
    }

    static boolean canSabotage(ServerPlayer player) {
        var round = round(player);
        var role = round.roles.get(player.m_20148_());
        return role != null && role.hunter && activeVitals(player) != null && !abilitiesLocked(player)
                && !lunging(player) && round.vitals.get(player.m_20148_()).passage == null;
    }

    static boolean tracksExits(ServerPlayer player) {
        Round round = round(player);
        Role role = round.roles.get(player.m_20148_());
        return role != null && !role.hunter && inCombat(round) && active(round, player.m_20148_());
    }

    static boolean canWorkObjective(ServerPlayer player) {
        Round round = round(player);
        Role role = round.roles.get(player.m_20148_());
        return role != null && !role.hunter && activeVitals(player) != null && player.m_6084_()
                && !abilitiesLocked(player) && net.ltxprogrammer.changed.ability.GrabEntityAbility.getGrabberSafe(player).isEmpty();
    }

    static void evacuate(ServerPlayer player, ExitSite.Kind exit) {
        escape(player.m_20203_(), player, exit);
    }

    static DeviceGame devices(ServerPlayer player) { return round(player).devices; }

    static int elapsed(ServerPlayer player) {
        var round = round(player);
        return round.duration - round.ticks;
    }

    static void deviceInput(ServerPlayer player, String id, int action) {
        try {
            devices(player).input(player, Integer.parseInt(id), action);
        } catch (NumberFormatException ignored) {
            // Ignore malformed session identifiers.
        }
    }

    static void generatorInput(ServerPlayer player, int action, int check, int step) {
        if (!devices(player).active(player)) round(player).generators.input(player, action, check, step);
    }

    static void generatorNoise(ServerLevel level, BlockPos center, boolean failed) {
        for (ServerPlayer other : online(level.m_7654_())) {
            Round round = round(other);
            UUID id = other.m_20148_();
            if (other.m_9236_() == level && active(round, id) && round.roles.get(id).hunter
                    && other.m_20238_(net.minecraft.world.phys.Vec3.m_82512_(center)) <= 48 * 48) {
                tell(other, failed ? "Слышен хлопок у генератора." : "Слышен запуск генератора неподалёку.");
            }
        }
    }

    static void generatorStarted(ServerPlayer player, BlockPos center, int count, Map<UUID, Integer> work) {
        MinecraftServer server = player.m_20194_();
        Round round = round(player);
        round.tasks.merge(player.m_20148_(), 1, Integer::sum);
        RoundPoints.generatorShares(work).forEach((id, points) ->
                award(server, id, points, RoundPoints.Task.GENERATOR.label));
        generatorNoise(player.m_20194_().m_129783_(), center, false);
        for (ServerPlayer other : online(server)) {
            UUID id = other.m_20148_();
            if (!active(round, id)) continue;
            if (!round.roles.get(id).hunter) {
                tell(other, count == round.rules.generators() ? "Питание восстановлено. Найдите зону выхода!"
                        : "Генераторы · " + count + "/" + round.rules.generators());
                syncProfile(other, round);
            }
        }
    }

    public static boolean readerControlsDoor(net.minecraft.world.level.Level level, BlockPos position) {
        return level instanceof ServerLevel serverLevel && AccessControl.get(serverLevel).isLockedDoor(serverLevel, position);
    }

    static Phase phase(MinecraftServer server) {
        return games(server).all().stream().map(r -> r.phase).filter(p -> p != Phase.LOBBY).findFirst().orElse(Phase.LOBBY);
    }

    static int countdown(ServerPlayer player) {
        Round round = round(player);
        return round.phase == Phase.COUNTDOWN ? (round.ticks + 19) / 20 : 0;
    }

    static boolean editing(ServerPlayer player) {
        return round(player).editors.containsKey(player.m_20148_());
    }

    static boolean lobbyLocked(ServerPlayer player) {
        MinecraftServer server = player.m_20194_();
        Round round = round(player);
        boolean managed = round.room.exists() || TestArena.get(server).ready() || ArenaSetup.get(server).complete(server);
        return managed && !editing(player) && (round.phase == Phase.LOBBY || round.phase == Phase.COUNTDOWN
                || !round.roles.containsKey(player.m_20148_()));
    }

    static boolean canEdit(ServerPlayer player) {
        return phase(player.m_20194_()) == Phase.LOBBY && admin(player.m_20203_());
    }

    static void editorRequest(ServerPlayer player, int action) {
        if (action == 0 && canEdit(player)) edit(player.m_20203_(), true);
        if (action == 1 && editing(player)) edit(player.m_20203_(), false);
    }

    static void lobbyRequest(ServerPlayer player, LobbyProtocol.Request request) {
        var games = games(player.m_20194_());
        Round current = round(player);
        if (request.action() == LobbyProtocol.Action.CREATE || request.action() == LobbyProtocol.Action.JOIN) {
            if (editing(player) || current != games.common || current.roles.containsKey(player.m_20148_())) return;
            if (request.action() == LobbyProtocol.Action.CREATE) {
                if (games.rooms.size() >= LobbyProtocol.CAPACITY) {
                    sendLobby(player, false, "Достигнут лимит комнат.");
                    return;
                }
                current = new Round(new LobbyRoom(games.common.room));
                current.forms.putAll(games.common.forms);
                games.rooms.put(games.nextId++, current);
            } else {
                current = games.rooms.get(request.value());
                if (current == null || current.phase != Phase.LOBBY || !current.room.exists()) {
                    sendLobby(player, false, "Комната закрыта или матч уже начался.");
                    return;
                }
            }
        }
        current.room.handle(player, request);
        games.prune();
    }

    static boolean canWatch(ServerPlayer player) {
        Round round = round(player);
        UUID id = player.m_20148_();
        return round.phase != Phase.LOBBY && player.m_5833_()
                && (round.eliminated.contains(id) || round.escaped.contains(id));
    }

    static List<String> watchable(ServerPlayer spectator) {
        if (!canWatch(spectator)) return List.of();
        Round round = round(spectator);
        return online(spectator.m_20194_()).stream()
                .filter(target -> target.m_6084_() && active(round, target.m_20148_()))
                .limit(LobbyProtocol.CAPACITY)
                .map(target -> target.m_36316_().getName())
                .toList();
    }

    static void watch(ServerPlayer spectator, String name) {
        if (!canWatch(spectator)) return;
        if (name.isEmpty()) {
            spectator.m_9213_(spectator);
            return;
        }
        Round round = round(spectator);
        for (ServerPlayer target : online(spectator.m_20194_())) {
            if (!target.m_36316_().getName().equals(name) || !target.m_6084_()
                    || !active(round, target.m_20148_())) continue;
            if (target.m_9236_() != spectator.m_9236_()) {
                spectator.m_8999_((ServerLevel) target.m_9236_(), target.m_20185_(), target.m_20186_(),
                        target.m_20189_(), target.m_146908_(), target.m_146909_());
            }
            spectator.m_9213_(target);
            return;
        }
        round.room.send(spectator, false, "Этот игрок больше не участвует в раунде.");
    }

    @SubscribeEvent
    public void routeChat(net.minecraftforge.event.ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (phase(player) != Phase.LOBBY) {
            event.setCanceled(true);
        } else if (lobbyLocked(player)) {
            event.setCanceled(true);
            round(player).room.message(player, event.getRawText(), true);
        }
    }

    static String startLobby(ServerPlayer host, Map<UUID, Role> assignments,
            EnumSet<LobbyProtocol.Modifier> modifiers, int minutes, RoundRules rules) {
        MinecraftServer server = host.m_20194_();
        Round round = round(host);
        ArenaSetup setup = ArenaSetup.get(server);
        if (!TestArena.get(server).ready() && !setup.complete(server)) {
            return "Для раунда нужны обе точки появления и выход. Администратор может настроить их или вызвать /lockdown map.";
        }
        for (var entry : assignments.entrySet()) {
            ServerPlayer player = find(server, entry.getKey());
            if (player == null || editing(player)) return "Один из участников покинул лобби.";
            Role role = entry.getValue();
            if (role.hunter && form(round.forms.getOrDefault(role, role.defaultForm())) == null) {
                return "Не найдена форма Changed для класса «" + role.label + "».";
            }
        }

        for (UUID id : round.transformed) {
            ServerPlayer player = find(server, id);
            if (player != null) reset(player);
        }
        round.transformed.clear();
        round.roles.clear();
        round.roles.putAll(assignments);
        round.modifiers.clear();
        round.modifiers.addAll(modifiers);
        round.rules = rules;
        if (start(host.m_20203_(), minutes) == 0) {
            round.roles.clear();
            return round.startError == null ? "Не удалось запустить раунд. Проверьте спавны и свободное место для арены." : round.startError;
        }
        return null;
    }

    private record EditorSession(GameType mode, ArenaSetup.Point origin, List<ItemStack> inventory, int slot) {
        void restore(ServerPlayer player) {
            var target = player.m_150109_();
            target.m_6211_();
            for (int i = 0; i < inventory.size(); i++) target.m_6836_(i, inventory.get(i));
            target.f_35977_ = slot;
            target.m_6596_();
        }
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> removePointCommand(MapTools.Tool tool) {
        return literal(tool.id).then(net.minecraft.commands.Commands.m_82129_("position", BlockPosArgument.m_118239_())
                .executes(c -> {
                    var source = c.getSource();
                    if (phase(source.m_81377_()) != Phase.LOBBY) {
                        return reply(source, "Удаляйте точки между раундами.", false);
                    }
                    var pos = BlockPosArgument.m_264582_(c, "position");
                    var point = new ArenaSetup.Point(source.m_81372_().m_46472_().m_135782_(),
                            pos.m_123341_() + 0.5, pos.m_123342_(), pos.m_123343_() + 0.5, 0, 0);
                    var setup = ArenaSetup.get(source.m_81377_());
                    if (!setup.removePoint(tool, point)) return reply(source, "Здесь нет такой точки.", false);
                    return reply(source, "Точка удалена · " + setup.summary(), true);
                }));
    }

    private static int showMapPoints(CommandSourceStack source) {
        ArenaSetup setup = ArenaSetup.get(source.m_81377_());
        reply(source, setup.summary(), true);
        for (String line : setup.pointList()) reply(source, line, true);
        return 1;
    }

    private static int visitPoint(CommandSourceStack source, boolean hunter) {
        ServerPlayer player = source.m_230896_();
        if (player == null || !editing(player)) return reply(source, "Сначала включите строительство.", false);
        var point = ArenaSetup.get(player.m_20194_()).spawn(hunter);
        if (point == null || !point.teleport(player)) return reply(source, "Нет точки появления.", false);
        return 1;
    }

    private static int tools(CommandSourceStack source) {
        ServerPlayer player = source.m_230896_();
        if (player == null || !editing(player)) return reply(source, "Сначала включите строительство.", false);
        var inventory = player.m_150109_();
        for (ItemStack stack : MapTools.kit()) {
            boolean present = false;
            for (int slot = 0; slot < inventory.m_6643_(); slot++) {
                if (inventory.m_8020_(slot).m_41720_() == stack.m_41720_()) {
                    present = true;
                    break;
                }
            }
            if (!present) inventory.m_36054_(stack);
        }
        for (int slot = 0; slot < 9; slot++) {
            if (MapTools.isToolkit(inventory.m_8020_(slot))) {
                inventory.f_35977_ = slot;
                player.f_8906_.m_9829_(new ClientboundSetCarriedItemPacket(slot));
                break;
            }
        }
        inventory.m_6596_();
        return reply(source, "Инструмент строителя: ПКМ в воздухе — меню, ПКМ по блоку — действие. Карты доступа в инвентаре.", true);
    }

    private static int edit(CommandSourceStack source, boolean enabled) {
        ServerPlayer player = source.m_230896_();
        if (player == null) return reply(source, "Выполните команду в игре.", false);
        Round round = round(player);
        if (enabled && phase(player.m_20194_()) != Phase.LOBBY) {
            return reply(source, "Редактирование доступно между раундами.", false);
        }
        UUID id = player.m_20148_();
        if (enabled && !round.editors.containsKey(id)) {
            var inventory = player.m_150109_();
            var saved = new ArrayList<ItemStack>();
            for (int i = 0; i < inventory.m_6643_(); i++) saved.add(inventory.m_8020_(i).m_41777_());
            EditorSession session = new EditorSession(player.f_8941_.m_9290_(), ArenaSetup.Point.at(player), saved, inventory.f_35977_);
            round.room.remove(player);
            leave(source);
            round = games(player.m_20194_()).common;
            round.editors.put(id, session);
            player.m_143403_(GameType.CREATIVE);
            tools(source);
            if (ArenaSetup.get(player.m_20194_()).training()) visitPoint(source, false);
        } else if (!enabled) {
            EditorSession session = round.editors.remove(id);
            AccessControl.clearSelection(player);
            Intercom.clear(player);
            if (session != null) {
                session.restore(player);
                player.m_143403_(session.mode());
                returnFromEditor(player, session.origin());
            }
        }
        HealthSync.hide(player);
        syncProfile(player, round);
        round.room.send(player, !enabled, "");
        return reply(source, enabled ? "Режим строительства включён." : "Режим строительства завершён.", true);
    }

    private static void returnFromEditor(ServerPlayer player, ArenaSetup.Point origin) {
        MinecraftServer server = player.m_20194_();
        ArenaSetup.Point lobby = ArenaSetup.get(server).lobby();
        ArenaSetup.Point destination = lobby == null ? null : lobby.safeFor(player);
        player.m_20334_(0, 0, 0);
        if (destination != null) destination.teleport(player);
        else if (TestArena.get(server).ready()) TestArena.lobby(player);
        else {
            ArenaSetup.Point safeOrigin = origin.safeFor(player);
            (safeOrigin == null ? origin : safeOrigin).teleport(player);
        }
    }

    private static int configureExit(CommandSourceStack source, boolean clear) {
        ServerPlayer player = source.m_230896_();
        if (player == null || phase(source.m_81377_()) != Phase.LOBBY) {
            return reply(source, "Настройте выход из игры между раундами.", false);
        }
        ArenaSetup setup = ArenaSetup.get(source.m_81377_());
        if (clear) setup.clearExits();
        else if (!setup.addExit(player)) return reply(source, "Такой выход уже есть или достигнут лимит выходов.", false);
        return reply(source, clear ? "Пользовательские выходы удалены." : "Точка эвакуации сохранена.", true);
    }

    private static int choose(CommandSourceStack source, Role role) {
        ServerPlayer player = source.m_230896_();
        if (player == null) return reply(source, "Только игрок может выбрать роль.", false);
        Round round = round(source);
        if (round.phase != Phase.LOBBY) return reply(source, "Выбор закрыт до конца раунда.", false);

        if (round.room.exists()) return reply(source, "Выберите класс в меню лобби.", false);

        String form = null;
        if (role.hunter) {
            form = round.forms.getOrDefault(role, role.defaultForm());
            if (form(form) == null) return reply(source, "Для этого класса не найдена форма Changed.", false);
        }
        UUID id = player.m_20148_();
        Role previous = round.roles.put(id, role);
        if (role.hunter) {
            if (!transform(player, form)) {
                if (previous == null) round.roles.remove(id);
                else round.roles.put(id, previous);
                return reply(source, "Changed не удалось применить форму.", false);
            }
            round.transformed.add(id);
        } else if (round.transformed.remove(id)) {
            reset(player);
        }
        syncProfile(player, round);
        tell(player, "Класс: " + role.label + ". Способность: " + role.abilityName() + ".");
        return 1;
    }

    private static int leave(CommandSourceStack source) {
        ServerPlayer player = source.m_230896_();
        if (player == null) return 0;
        Round round = round(source);
        if (round.phase != Phase.LOBBY) return reply(source, "Нельзя сменить класс во время раунда.", false);
        UUID id = player.m_20148_();
        round.roles.remove(id);
        if (round.transformed.remove(id)) reset(player);
        syncProfile(player, round);
        return reply(source, "Выбор класса снят.", true);
    }

    private static int buildMap(CommandSourceStack source) {
        MinecraftServer server = source.m_81377_();
        if (phase(server) != Phase.LOBBY) {
            return reply(source, "Карту можно подготовить между раундами.", false);
        }
        ArenaSetup setup = ArenaSetup.get(server);
        if (setup.complete(server)) {
            for (ServerPlayer player : online(server)) {
                if (editing(player)) continue;
                if (setup.lobby() != null) setup.lobby().teleport(player);
                HealthSync.hide(player);
                syncProfile(player, round(player));
                round(player).room.send(player, true, "");
            }
            return reply(source, "Основная карта готова.", true);
        }
        if (!TestArena.get(server).build(server.m_129783_())) {
            return reply(source, "Место тестовой карты занято блоками. Выберите отдельный тестовый мир.", false);
        }
        for (ServerPlayer player : online(server)) {
            if (editing(player)) continue;
            player.m_143403_(GameType.ADVENTURE);
            TestArena.lobby(player);
            HealthSync.hide(player);
            syncProfile(player, round(player));
            round(player).room.send(player, true, "");
        }
        return reply(source, "Лобби, спавны команд и два выхода готовы.", true);
    }

    private static int status(CommandSourceStack source) {
        Round round = round(source);
        String status = "Фаза: " + round.phase + " · Игроков онлайн: " + online(source.m_81377_()).size();
        if (round.phase != Phase.LOBBY) status += " · " + Math.max(0, round.ticks / 20) + " сек.";
        return reply(source, status, true);
    }
    private static CommandDispatcher<CommandSourceStack> dispatcher(MinecraftServer s){return s.m_129892_().m_82094_();}
    private static CommandSourceStack elevated(ServerPlayer p){return p.m_20203_().m_81325_(4).m_81324_();}

    private static int run(ServerPlayer p,String command){try{return dispatcher(p.m_20194_()).execute(command,elevated(p));}catch(Exception e){LOG.log(System.Logger.Level.WARNING,"Command failed: "+command+": "+e.getMessage());return 0;}}

    private static TransfurVariant<?> form(String id) {
        return ChangedRegistry.TRANSFUR_VARIANT.getValue(new ResourceLocation(id));
    }

    private static boolean transform(ServerPlayer player, String id) {
        TransfurVariant<?> variant = form(id);
        if (variant == null) return false;
        reset(player);
        var context = net.ltxprogrammer.changed.entity.TransfurContext.hazard(net.ltxprogrammer.changed.entity.TransfurCause.DEFAULT);
        var round = round(player);
        UUID playerId = player.m_20148_();
        round.approvedTransformations.add(playerId);
        try {
            return ProcessTransfur.setPlayerTransfurVariant(player, variant, context, 1.0F) != null;
        } finally {
            round.approvedTransformations.remove(playerId);
        }
    }

    private static void reset(ServerPlayer player) {
        if (ProcessTransfur.getPlayerTransfurVariant(player) != null) {
            ProcessTransfur.setPlayerTransfurVariant(player, null, null, 1.0F);
        }
        ProcessTransfur.setPlayerTransfurProgress(player, 0);
    }

    private static List<String> variants(ServerPlayer player) {
        return TransfurVariant.getPublicTransfurVariants()
                .map(TransfurVariant::getFormId)
                .filter(Objects::nonNull)
                .map(ResourceLocation::toString)
                .filter(id -> FORM.matcher(id).matches() && !id.contains("human"))
                .distinct()
                .sorted()
                .toList();
    }

    private static int setForm(CommandSourceStack s,Role role,String id){Round r=games(s.m_81377_()).common;if(r.phase!=Phase.LOBBY)return reply(s,"Настройка форм доступна только в лобби.",false);if(!FORM.matcher(id).matches()||form(id)==null)return reply(s,"Неверный ID Changed. Используйте /lockdown forms.",false);r.forms.put(role,id);return reply(s,role.label+" → "+id,true);}
    private static int listForms(CommandSourceStack s){ServerPlayer p=s.m_230896_();if(p==null)return reply(s,"Выполните команду в игре.",false);List<String> ids=variants(p);tell(p,ids.isEmpty()?"Формы Changed не найдены.":"Доступные формы Changed: "+String.join(", ",ids));return 1;}
    private static int setSpawn(CommandSourceStack source, boolean hunter) {
        ServerPlayer player = source.m_230896_();
        if (player == null || phase(source.m_81377_()) != Phase.LOBBY) {
            return reply(source, "Настройте спавн из игры между раундами.", false);
        }
        ArenaSetup setup = ArenaSetup.get(source.m_81377_());
        return reply(source, setup.addSpawn(player, hunter), true);
    }

    private static int stop(CommandSourceStack source) {
        var server = source.m_81377_();
        var current = round(source);
        if (current.phase == Phase.LOBBY && source.m_230896_() == null) {
            for (var round : games(server).all()) finish(server, round, "Раунд остановлен администратором.");
        } else {
            finish(server, current, "Раунд остановлен администратором.");
        }
        return 1;
    }

    private static int startLegacy(CommandSourceStack source, int minutes) {
        if (round(source).room.exists()) return reply(source, "Раунд запускает ведущий через меню.", false);
        round(source).rules = RoundRules.FREE;
        return start(source, minutes);
    }
    private static int start(CommandSourceStack s,int minutes){
        MinecraftServer server=s.m_81377_();Round r=round(s);if(r.phase!=Phase.LOBBY)return reply(s,"Раунд уже запущен.",false);
        List<ServerPlayer> enrolled=new ArrayList<>();int survivors=0,hunters=0;for(ServerPlayer p:online(server)){Role role=r.roles.get(p.m_20148_());if(role!=null){enrolled.add(p);if(role.hunter)hunters++;else survivors++;}}
        if(survivors<1||hunters<1)return reply(s,"Нужен минимум один выживший и один охотник онлайн.",false);
        r.resolved.clear();for(ServerPlayer p:enrolled){Role role=r.roles.get(p.m_20148_());if(!role.hunter)continue;String id=r.forms.getOrDefault(role,role.defaultForm());if(id==null||form(id)==null){r.resolved.clear();return reply(s,"Не найдена форма для "+role.label+". Настройте /lockdown form "+role.id()+" <ID Changed>.",false);}r.resolved.put(p.m_20148_(),id);}
        r.startError = null;
        if (!reserveArena(server, r)) return reply(s, "Не удалось создать копию арены. Проверьте границы и свободное место.", false);
        r.duration = minutes * RoundRules.MINUTE;
        r.objectives.reset(server.m_129783_());
        r.objectives.inspectArena(server.m_129783_(), r.arena, r.rules);
        if (!hasEscapeRoute(server, r, 0)) {
            r.arena.release(server.m_129783_());
            r.arena = ArenaInstance.BASE;
            r.objectives.reset(server.m_129783_());
            r.startError = "Нет доступного выхода. Проверьте время открытия, генераторы и предметы на карте.";
            return reply(s, r.startError, false);
        }
        r.roles.keySet().removeIf(id->find(server,id)==null);r.eliminated.clear();r.escaped.clear();r.cooldown.clear();r.phase=Phase.COUNTDOWN;r.ticks=START_DELAY;
        syncProfiles(server, r);
        r.room.sync(server, false);
        prepareSpawns(server, r);
        if (r.phase != Phase.COUNTDOWN) return 0;
        broadcast(server,r,"Раунд начнётся через 3 секунды.");return 1;
    }

    private static boolean hasEscapeRoute(MinecraftServer server, Round round, int elapsed) {
        var floor = FloorLootSpawns.get(server.m_129783_());
        boolean card = floor.hasItem(RoundItems.LIFT_CARD.get());
        boolean reagent = ArenaSetup.get(server).training() || floor.hasItem(RoundItems.REAGENT.get());
        if (round.rules.standard()) {
            for (var player : online(server)) {
                if (!active(round, player.m_20148_()) || round.roles.get(player.m_20148_()).hunter) continue;
                card |= StandardObjectives.find(player, RoundItems.LIFT_CARD.get()) >= 0
                        || player.m_21206_().m_41720_() == RoundItems.LIFT_CARD.get();
                reagent |= StandardObjectives.find(player, RoundItems.REAGENT.get()) >= 0;
            }
            for (var item : round.looseDrops) {
                if (!item.m_6084_()) continue;
                card |= item.m_32055_().m_41720_() == RoundItems.LIFT_CARD.get();
                reagent |= item.m_32055_().m_41720_() == RoundItems.REAGENT.get();
            }
            for (var puddle : round.puddles.values()) {
                card |= puddle.contains(RoundItems.LIFT_CARD.get());
                reagent |= puddle.contains(RoundItems.REAGENT.get());
            }
        }
        return round.exits.hasRoute(server, round.rules, round.duration, elapsed, round.objectives, card, reagent);
    }

    private static boolean reserveArena(MinecraftServer server, Round round) {
        var occupied = new HashSet<Integer>();
        for (var other : games(server).all()) {
            if (other != round && other.phase != Phase.LOBBY) occupied.add(other.arena.slot());
        }
        int slot = 0;
        while (occupied.contains(slot)) slot++;
        if (slot == 0) return true;
        round.arena = ArenaInstance.copy(server.m_129783_(), slot);
        if (round.arena != null) return true;
        round.arena = ArenaInstance.BASE;
        return false;
    }

    private static void begin(MinecraftServer server, Round round) {
        for (var entry : round.roles.entrySet()) {
            ServerPlayer player = find(server, entry.getKey());
            if (player == null || !player.m_6084_()) {
                finish(server, round, "Запуск отменён: " + (player == null ? "игрок отключился." : "участник ещё не возродился."));
                return;
            }
        }
        for (UUID id : round.roles.keySet()) {
            ServerPlayer player = find(server, id);
            if (((lockdown.mixin.SpawnTeleportAccessor) player.f_8906_).lockdown$pendingPosition() == null) continue;
            if (--round.spawnWait <= 0) {
                finish(server, round, "Запуск отменён: " + player.m_36316_().getName() + " не загрузил точку появления.");
            } else {
                round.ticks = 1;
            }
            return;
        }
        launchRound(server, round);
    }

    private static void prepareSpawns(MinecraftServer server, Round round) {
        boolean testMap = TestArena.get(server).ready();
        ArenaSetup setup = ArenaSetup.get(server);
        Map<UUID, ArenaSetup.Point> destinations = new LinkedHashMap<>();
        var survivorSpawns = setup.shuffledSpawns(false);
        var hunterSpawns = setup.shuffledSpawns(true);
        for (var entry : round.roles.entrySet()) {
            UUID id = entry.getKey();
            ServerPlayer player = find(server, id);
            if (player == null || !player.m_6084_()) {
                finish(server, round, "Запуск отменён: участник отключился или ещё не возродился.");
                return;
            }
            Role role = entry.getValue();
            round.returnPoints.put(id, ArenaSetup.Point.at(player));
            round.previousModes.putIfAbsent(id, player.f_8941_.m_9290_());
            if (role.hunter) {
                round.transformed.add(id);
                if (!transform(player, round.resolved.get(id))) {
                    finish(server, round, "Запуск отменён: Changed не применил форму " + role.label + ".");
                    return;
                }
            } else {
                reset(player);
            }
            player.m_20124_(net.minecraft.world.entity.Pose.STANDING);
            player.m_6210_();
            List<ArenaSetup.Point> points = role.hunter ? hunterSpawns : survivorSpawns;
            if (points.isEmpty()) {
                points = List.of(testMap ? TestArena.teamSpawn(player, role.hunter) : ArenaSetup.Point.at(player));
            }
            points = points.stream().map(round.arena::at).toList();
            ArenaSetup.Point safe = ArenaSetup.chooseSpawn(player, points, destinations.values());
            if (safe == null) {
                finish(server, round, "Запуск отменён: точка появления " + role.label + " заблокирована или без пола.");
                return;
            }
            destinations.put(id, safe);
            round.spawnPoints.put(id, safe);
        }

        destinations.forEach((id, destination) -> {
            ServerPlayer player = find(server, id);
            player.m_143403_(GameType.ADVENTURE);
            player.m_20334_(0, 0, 0);
            player.f_19789_ = 0;
            destination.teleport(player);
        });
        round.spawnWait = 100;
        round.room.sync(server, false);
    }

    private static void launchRound(MinecraftServer server, Round round) {
        AccessControl.closeDoors(server, round.arena);
        FloorLootSpawns.reset(server, true, round.arena);
        round.generators.required(round.rules.generators());
        round.generators.reset(server.m_129783_());
        round.exits.reset();
        if (round.rules.standard() && ArenaSetup.get(server).training()) {
            var reagent = TrainingMap.reagent(server.m_129783_(), round.arena);
            if (reagent != null) round.looseDrops.add(reagent);
        }
        round.phase = Phase.RUNNING;
        round.ticks = round.duration;
        for (var entry : round.roles.entrySet()) {
            ServerPlayer player = find(server, entry.getKey());
            int extraHealth = !entry.getValue().hunter && round.modifiers.contains(LobbyProtocol.Modifier.EXTRA_HEALTH) ? 1 : 0;
            Role role = entry.getValue();
            Vitals vitals = new Vitals(role.maxHealth() + extraHealth, role);
            vitals.lastSafe = round.spawnPoints.get(entry.getKey());
            player.m_20334_(0, 0, 0);
            player.f_19789_ = 0;
            player.m_21153_(player.m_21233_());
            if (role.hunter && round.rules.hunterDelay() > 0) {
                int delay = round.rules.hunterDelay() * 20;
                vitals.hunterReadyAt = player.m_9236_().m_46467_() + delay;
                player.m_7292_(new net.minecraft.world.effect.MobEffectInstance(blindness(), delay, 4, false, false));
            }
            round.vitals.put(entry.getKey(), vitals);
            vitals.sync(player);
            vitals.stamina.sync(player, 0);
        }
        syncProfiles(server, round);
        round.room.sync(server, false);
        for (var entry : round.roles.entrySet()) {
            tell(find(server, entry.getKey()), "Раунд начался · " + entry.getValue().label + " · " + entry.getValue().abilityName());
        }
    }

    private static void finish(MinecraftServer server, Round round, String reason) {
        if (round.phase == Phase.LOBBY) return;
        if (!reason.isEmpty()) broadcast(server, round, reason + " Эвакуировано: " + round.escaped.size() + ".");
        releaseRoundGrabs(server, round);
        round.puddles.values().forEach(LootPuddle::remove);
        round.puddles.clear();
        for (var entry : round.vitals.entrySet()) {
            setCamouflage(server, entry.getKey(), entry.getValue(), 0);
            ServerPlayer player = find(server, entry.getKey());
            if (player != null) {
                cancelLunge(player, entry.getValue());
                if (waiting(player, entry.getValue())) player.m_21195_(blindness());
                Stamina.clearEffects(player);
                CombatState.clear(player);
                clearRoundInventory(player);
            }
        }
        for (UUID id : round.transformed) {
            ServerPlayer player = find(server, id);
            if (player != null) reset(player);
            else round.pendingReset.add(id);
        }
        for (var entry : round.previousModes.entrySet()) {
            ServerPlayer player = find(server, entry.getKey());
            if (player != null) {
                if (player.m_5833_()) player.m_9213_(player);
                player.m_143403_(entry.getValue());
            }
            else round.pendingModes.put(entry.getKey(), entry.getValue());
        }
        if (TestArena.get(server).ready()) {
            for (ServerPlayer player : online(server)) {
                if (round.roles.containsKey(player.m_20148_())) {
                    if (player.m_6084_()) TestArena.lobby(player);
                    else round.lobbyOnRespawn.add(player.m_20148_());
                }
            }
        } else {
            for (var entry : round.returnPoints.entrySet()) {
                ServerPlayer player = find(server, entry.getKey());
                if (player != null && player.m_6084_()) entry.getValue().teleport(player);
                else round.returnOnRespawn.put(entry.getKey(), entry.getValue());
            }
        }
        round.returnPoints.clear();
        round.spawnPoints.clear();
        AccessControl.closeDoors(server, round.arena);
        round.looseDrops.forEach(Entity::m_146870_);
        round.looseDrops.clear();
        FloorLootSpawns.reset(server, false, round.arena);
        round.generators.reset(server.m_129783_());
        round.objectives.reset(server.m_129783_());
        round.devices.reset(server);
        round.exits.reset();
        round.arena.release(server.m_129783_());
        round.arena = ArenaInstance.BASE;
        for (ServerPlayer player : online(server)) {
            if (round.vitals.containsKey(player.m_20148_())) HealthSync.hide(player);
        }
        round.vitals.clear();
        round.checkWinAfterDeath = false;
        round.previousModes.clear();
        round.transformed.clear();
        round.resolved.clear();
        round.eliminated.clear();
        round.escaped.clear();
        round.abandoned.clear();
        round.kills.clear();
        round.tasks.clear();
        round.cooldown.clear();
        round.phase = Phase.LOBBY;
        round.ticks = 0;
        round.roles.clear();
        round.modifiers.clear();
        syncProfiles(server, round);
        round.room.sync(server, true, reason);
    }
    private static boolean active(Round r,UUID id){return r.roles.containsKey(id)&&!r.eliminated.contains(id)&&!r.escaped.contains(id);}

    private static void checkWin(MinecraftServer server, Round round) {
        if (!inCombat(round)) return;
        int survivors = 0;
        int hunters = 0;
        for (ServerPlayer player : online(server)) {
            UUID id = player.m_20148_();
            if (!active(round, id)) continue;
            if (round.roles.get(id).hunter) hunters++;
            else survivors++;
        }

        if (survivors == 0) conclude(server, round, round.escaped.isEmpty(), "");
        else if (hunters == 0) conclude(server, round, false, "");
    }

    private static void conclude(MinecraftServer server, Round round, boolean huntersWon, String reason) {
        if (!inCombat(round)) return;
        round.phase = Phase.WRAP_UP;
        round.devices.reset(server);
        round.exits.reset();
        var stats = WorldStats.get(server);
        round.roles.forEach((id, role) -> stats.recordRound(id, role.hunter,
                role.hunter == huntersWon && !round.abandoned.contains(id),
                round.kills.getOrDefault(id, 0), round.tasks.getOrDefault(id, 0) + (round.escaped.contains(id) ? 1 : 0)));

        String winner = huntersWon ? "Образцы победили." : "Выжившие победили.";
        releaseRoundGrabs(server, round);
        round.ticks = 6 * 20;
        for (var entry : round.vitals.entrySet()) {
            setCamouflage(server, entry.getKey(), entry.getValue(), 0);
            ServerPlayer player = find(server, entry.getKey());
            if (player != null) {
                if (waiting(player, entry.getValue())) player.m_21195_(blindness());
                Stamina.clearEffects(player);
                CombatState.clear(player);
                removeBaton(player);
                HealthSync.stamina(player, HealthSync.StaminaHud.HIDDEN);
                HealthSync.hunter(player, HealthSync.HunterHud.HIDDEN);
                cancelLunge(player, entry.getValue());
            }
        }
        broadcast(server, round, reason + winner + " До возвращения в лобби 6 секунд.");
        syncProfiles(server, round);
        round.room.sync(server, false);
    }
    private static void spectate(ServerPlayer p,Round r){r.previousModes.putIfAbsent(p.m_20148_(),p.f_8941_.m_9290_());p.m_143403_(GameType.SPECTATOR);r.room.send(p,true,"");}
    private static void returnKeys(ServerPlayer player, Round round) {
        var inventory = player.m_150109_();
        var point = round.vitals.get(player.m_20148_()).lastSafe;
        if (point == null) return;
        var level = (ServerLevel) player.m_9236_();
        for (int i = 0; i < inventory.m_6643_(); i++) {
            var stack = inventory.m_8020_(i);
            if (!RoundItems.isLocationCard(stack) && stack.m_41720_() != RoundItems.LIFT_CARD.get()
                    && stack.m_41720_() != RoundItems.REAGENT.get()) continue;
            var drop = new ItemEntity(level, point.x(), point.y() + 0.1, point.z(), stack.m_41777_());
            drop.m_20334_(0, 0, 0);
            drop.m_20049_("LockdownPlayerDrop");
            if (level.m_7967_(drop)) {
                trackRoundDrop(player, drop);
                inventory.m_6836_(i, ItemStack.f_41583_);
            }
        }
        inventory.m_6596_();
    }

    private static int escape(CommandSourceStack source, ServerPlayer target, ExitSite.Kind exit) {
        MinecraftServer server = source.m_81377_();
        Round round = round(target);
        UUID id = target.m_20148_();
        if (!inCombat(round) || !active(round,id) || round.roles.get(id).hunter) {
            return reply(source,"Игрок не является активным выжившим.",false);
        }
        round.devices.interrupt(target);
        returnKeys(target, round);
        round.escaped.add(id);
        if (exit != null) {
            award(server, id, RoundPoints.escape(exit, round.rules.standard(), round.duration, round.ticks), "Побег");
        }
        Stamina.clearEffects(target);
        CombatState.clear(target);
        removeBaton(target);
        HealthSync.hide(target);
        spectate(target,round);
        round.room.sync(server,false);
        broadcast(server,round,target.m_36316_().getName()+" эвакуировался.");
        checkWin(server,round);
        return 1;
    }
    private static ServerPlayer nearest(ServerPlayer p,Round r,boolean hunter,double range){ServerPlayer found=null;double best=range;for(ServerPlayer q:online(p.m_20194_())){UUID id=q.m_20148_();if(q==p||q.m_9236_()!=p.m_9236_()||!active(r,id)||r.roles.get(id).hunter!=hunter)continue;double dist=p.m_20270_(q);if(dist<best){best=dist;found=q;}}return found;}

    static int ability(CommandSourceStack source) {
        ServerPlayer player = source.m_230896_();
        if (player == null) return 0;
        Round round = round(source);
        UUID id = player.m_20148_();
        if (!inCombat(round) || !active(round, id)) {
            return reply(source, "Способность доступна только активному участнику.", false);
        }
        if (round.devices.active(player) || round.generators.repairing(player) || round.vitals.get(id).passage != null) return 0;
        if (abilitiesLocked(player)) {
            return reply(source, "Сначала отдышитесь.", false);
        }
        if (round.cooldown.getOrDefault(id, 0) > 0) {
            return reply(source, "Перезарядка: " + ((round.cooldown.get(id) + 19) / 20) + " сек.", false);
        }

        ServerPlayer target;
        int result = 1;
        switch (round.roles.get(id)) {
            case LAB_ASSISTANT -> {
                long now = player.m_9236_().m_46467_();
                var combat = round.vitals.get(id).combat;
                combat.mobilizedUntil = now + 800;
                combat.intoxicatedUntil = combat.mobilizedUntil + 900;
                startCooldown(round, player, 150);
                tell(player, "Мобилизирующий стимулятор · 40 с");
                return 1;
            }
            case GUARD -> {
                var combat = round.vitals.get(id).combat;
                if (combat.batonToken != null) return reply(source, "Дубинка уже активна.", false);
                int slot = availableHotbarSlot(player);
                if (slot < 0) return reply(source, "Освободите одно место на панели быстрого доступа.", false);
                combat.batonToken = UUID.randomUUID();
                combat.batonHits = 0;
                combat.contacts.clear();
                combat.batonSwingAt = 0;
                combat.batonUntil = player.m_9236_().m_46467_() + 1000;
                var inventory = player.m_150109_();
                inventory.m_6836_(slot, RoundItems.baton(combat.batonToken));
                inventory.f_35977_ = slot;
                inventory.m_6596_();
                player.f_8906_.m_9829_(new ClientboundSetCarriedItemPacket(slot));
                tell(player, "Дубинка · 50 с · 4 попадания");
                return 1;
            }
            case STALKER -> {
                Vitals vitals = round.vitals.get(id);
                vitals.fadeUntil = player.m_9236_().m_46467_() + 6 * 20;
                if (vitals.camouflage == 0) setCamouflage(player.m_20194_(), id, vitals, 1);
            }
            case RUNNER -> result = run(player, "effect give @s minecraft:speed 7 2 true");
            case CONDUIT -> {
                target = nearest(player, round, false, 24);
                if (target == null) return reply(source, "Нет выживших в пределах 24 блоков.", false);
                result = run(target, "effect give @s minecraft:glowing 4 0 true");
            }
            case BRUTE -> round.vitals.get(id).braceUntil = player.m_9236_().m_46467_() + 7 * 20;
        }

        if (result <= 0) return reply(source, "Не удалось применить эффект.", false);
        int cooldown = round.modifiers.contains(LobbyProtocol.Modifier.FAST_ABILITIES) ? 15 : 30;
        round.cooldown.put(id, cooldown * 20);
        syncProfile(player, round);
        tell(player, "Способность активирована. Перезарядка: " + cooldown + " сек.");
        return 1;
    }

    private static boolean inCombat(Round round) {
        return round.phase == Phase.RUNNING || round.phase == Phase.FINAL;
    }

    private static void startCooldown(Round round, ServerPlayer player, int seconds) {
        int ticks = seconds * (round.modifiers.contains(LobbyProtocol.Modifier.FAST_ABILITIES) ? 10 : 20);
        round.cooldown.put(player.m_20148_(), ticks);
        syncProfile(player, round);
    }

    static int availableHotbarSlot(ServerPlayer player) {
        var inventory = player.m_150109_();
        int selected = Math.min(HOTBAR_SLOTS - 1, inventory.f_35977_);
        for (int i = 0; i < HOTBAR_SLOTS; i++) {
            int slot = (selected+i) % HOTBAR_SLOTS;
            if (inventory.m_8020_(slot).m_41619_()) return slot;
        }
        return -1;
    }

    private static boolean intoxicated(ServerPlayer player, CombatState combat, long now) {
        if (now < combat.mobilizedUntil || now >= combat.intoxicatedUntil) return false;
        combat.invertedUntil = now + 500;
        player.m_7292_(new MobEffectInstance(MobEffects.f_19604_,500,0,false,false));
        tell(player, "Интоксикация · тошнота и обратное управление на 25 с");
        return true;
    }

    static boolean useConsumable(ServerPlayer player, boolean healing) {
        Vitals vitals = activeVitals(player);
        if (vitals == null) return false;
        Round round = round(player);
        Role role = round.roles.get(player.m_20148_());
        if (role.hunter || (!healing && role != Role.LAB_ASSISTANT)) return false;
        long now = player.m_9236_().m_46467_();
        var combat = vitals.combat;
        if (intoxicated(player,combat,now)) return false;
        int multiplier = role == Role.LAB_ASSISTANT ? 5 : 4;
        if (healing) {
            if (vitals.current >= vitals.maximum || now < combat.healingUntil) return false;
            combat.healingUntil = now + 160L * multiplier / 4;
            combat.nextHealing = now + 65;
            tell(player, "Медгель постепенно восстанавливает здоровье.");
        } else {
            if (now < combat.itemStimUntil) return false;
            combat.itemStimUntil = now + 240L * multiplier / 4;
            tell(player, "Стимулятор · +10% скорости");
        }
        return true;
    }

    static boolean validBaton(ServerPlayer player, ItemStack stack) {
        Vitals vitals = activeVitals(player);
        return vitals != null && player.m_9236_().m_46467_() < vitals.combat.batonUntil
                && RoundItems.matchesBaton(stack, vitals.combat.batonToken);
    }

    private static void removeBaton(ServerPlayer guard) {
        removeItem(guard, RoundItems.BATON.get());
    }

    private static void removeItem(ServerPlayer player, net.minecraft.world.item.Item item) {
        var inventory = player.m_150109_();
        for (int i=0;i<inventory.m_6643_();i++) {
            if (inventory.m_8020_(i).m_41720_() == item) inventory.m_6836_(i, ItemStack.f_41583_);
        }
        inventory.m_6596_();
    }

    private static void clearRoundInventory(ServerPlayer player) {
        player.f_36096_.m_142503_(ItemStack.f_41583_);
        player.f_36095_.m_39730_().m_6211_();
        var inventory = player.m_150109_();
        inventory.m_6211_();
        if (player.f_36096_ != player.f_36095_) {
            player.m_6915_();
            inventory.m_6211_();
        }
        inventory.m_6596_();
        player.f_36095_.m_38946_();
    }

    private static void endBaton(ServerPlayer guard, Round round, CombatState combat, boolean broken) {
        combat.batonToken = null;
        combat.batonUntil = 0;
        combat.contacts.clear();
        removeBaton(guard);
        startCooldown(round, guard, broken ? 325 : 180);
        int seconds = round.cooldown.get(guard.m_20148_())/20;
        tell(guard, (broken ? "Дубинка сломалась" : "Дубинка убрана") + " · откат " + seconds + " с");
    }

    private static void batonAttack(ServerPlayer guard, ServerPlayer hunter, Round round) {
        Vitals attacker = activeVitals(guard);
        Vitals defender = activeVitals(hunter);
        if (attacker == null || defender == null || !attacksHunter(round,guard,hunter)
                || !validBaton(guard,guard.m_21205_()) || abilitiesLocked(guard)) return;
        var baton = attacker.combat;
        long now = guard.m_9236_().m_46467_();
        if (now < baton.batonSwingAt || !guard.m_142582_(hunter)) return;
        baton.batonSwingAt = now + 15;
        baton.personalBoostUntil = baton.dutyUntil = now + 60;
        int stage = baton.contacts.merge(hunter.m_20148_(),1,Integer::sum);
        if (defender.current > 0) {
            var concussion = defender.combat;
            long targetTime = hunter.m_9236_().m_46467_();
            concussion.strikeLockedUntil = Math.max(concussion.strikeLockedUntil,targetTime+25);
            concussion.concussion = stage;
            concussion.concussionUntil = targetTime + (stage == 4 ? 200 : stage == 3 ? 100 : 25);
            if (stage == 3) {
                concussion.crawl = false;
                concussion.blurredUntil = targetTime + 90;
            } else if (stage == 4) {
                concussion.crawl = false;
                concussion.knockedOutUntil = targetTime + 200;
                defender.stamina.addFatigue(25);
                releaseGrab(hunter);
                cancelLunge(hunter, defender);
            }
            tell(hunter, stage == 4 ? "Нокаут" : "Контузия " + switch (stage) {
                case 1 -> "I"; case 2 -> "II"; default -> "III";
            });
        }
        if (++baton.batonHits == 4) endBaton(guard,round,baton,true);
    }


    private static void eliminate(ServerPlayer player, Round round, Entity killer) {
        UUID id = player.m_20148_();
        if (round.eliminated.add(id)) {
            if (killer instanceof ChangedEntity form) killer = form.getUnderlyingPlayer();
            if (killer instanceof ServerPlayer attacker) {
                UUID attackerId = attacker.m_20148_();
                Role attacking = round.roles.get(attackerId);
                Role victim = round.roles.get(id);
                if (attacking != null && victim != null && attacking.hunter != victim.hunter) {
                    round.kills.merge(attackerId, 1, Integer::sum);
                    award(player.m_20194_(), attackerId, RoundPoints.kill(attacking.hunter), "Убийство");
                }
            }
            round.devices.interrupt(player);
            removeBaton(player);
            LootPuddle puddle = LootPuddle.create(player, killer);
            if (puddle != null) round.puddles.put(puddle.entityId(), puddle);
            Vitals vitals = round.vitals.get(id);
            if (vitals != null) {
                setCamouflage(player.m_20194_(), id, vitals, 0);
                cancelLunge(player, vitals);
            }
            releaseGrab(player);
            Stamina.clearEffects(player);
            CombatState.clear(player);
            HealthSync.hide(player);
            broadcast(player.m_20194_(), round, player.m_36316_().getName() + " выбыл.");
            round.checkWinAfterDeath = true;
            round.room.sync(player.m_20194_(), false);
        }
    }

    private static void setCamouflage(MinecraftServer server, UUID id, Vitals vitals, int level) {
        if (vitals.camouflage == level) return;
        vitals.camouflage = level;
        for (ServerPlayer viewer : online(server)) HealthSync.camouflage(viewer, id, level);
    }

    private static void updateStalkers(MinecraftServer server, Round round) {
        for (ServerPlayer player : online(server)) {
            UUID id = player.m_20148_();
            if (round.roles.get(id) != Role.STALKER || !active(round, id)) continue;
            Vitals vitals = round.vitals.get(id);
            if (vitals == null) continue;
            vitals.crouchTicks = player.m_6144_() ? Math.min(100, vitals.crouchTicks + 1) : 0;
            boolean camouflaged = vitals.crouchTicks >= 100
                    || player.m_9236_().m_46467_() < vitals.fadeUntil;
            int camouflage = camouflaged ? 1 : 0;
            setCamouflage(server, id, vitals, camouflage);
        }
    }

    private static void syncProfile(ServerPlayer player, Round round) {
        Role role = round.roles.get(player.m_20148_());
        boolean enabled = !editing(player) && (role != null || TestArena.get(player.m_20194_()).ready() || round.room.exists());
        String team = role == null ? "" : role.hunter ? "Образец" : "Выживший";
        String task = switch (round.phase) {
            case LOBBY -> role == null ? "Выберите класс в /lockdown." : "Подготовьтесь к началу раунда.";
            case COUNTDOWN -> "Дождитесь открытия сектора.";
            case RUNNING, FINAL -> role == null ? "Наблюдайте за раундом."
                    : role.hunter ? "Не дайте выжившим покинуть комплекс." : round.generators.complete() ? "Найдите выход из комплекса."
                    : "Служебный лифт или генераторы · " + round.generators.activeCount() + "/" + round.rules.generators();
            case WRAP_UP -> "Скоро возвращение в лобби.";
        };
        int seconds = round.phase == Phase.LOBBY || round.phase == Phase.COUNTDOWN ? -1 : (round.ticks + 19) / 20;
        HealthSync.profile(player, new HealthSync.Profile(enabled, role == null ? "Класс не выбран" : role.label,
                team, role == null ? "" : role.abilityName(), task, seconds, role == null ? "" : role.icon(),
                (round.cooldown.getOrDefault(player.m_20148_(), 0) + 19) / 20,
                role != null && !role.hunter && inCombat(round) ? round.generators.activeCount() : -1,
                round.rules.generators(), remainingHunterWait(player, round.vitals.get(player.m_20148_()))));
    }

    private static void syncProfiles(MinecraftServer server, Round round) {
        for (ServerPlayer player : online(server)) if (round(player) == round) syncProfile(player, round);
    }
    public static boolean suppressInfection(ServerPlayer player) {
        MinecraftServer server = player.m_20194_();
        return server != null && !editing(player)
                && (round(player).roles.containsKey(player.m_20148_()) || round(player).room.exists() || TestArena.get(server).ready());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void denyInfection(TransfurEvents.AssimilationDecisionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && suppressInfection(player)) {
            event.setCanceled(true);
        } else if (event.getEntity() instanceof net.minecraft.world.entity.player.Player player
                && player.m_9236_().f_46443_ && HealthSync.clientProfile().enabled()) {
            event.setCanceled(true);
        }
    }

    public static boolean allowFormChange(ServerPlayer player) {
        return !suppressInfection(player)
                || round(player).approvedTransformations.contains(player.m_20148_());
    }

    public static boolean redirectChangedMelee(ServerPlayer hunter, Entity target) {
        MinecraftServer server = hunter.m_20194_();
        if (server == null || !(target instanceof ServerPlayer victim)) return false;
        Round round = round(hunter);
        Role role = round.roles.get(hunter.m_20148_());
        if (role == null || !role.hunter) return false;
        return true;
    }

    public static boolean hunterSkill(ServerPlayer hunter, HunterAbility.Skill skill) {
        MinecraftServer server = hunter.m_20194_();
        if (server == null) return false;
        Round round = round(hunter);
        UUID id = hunter.m_20148_();
        Role role = round.roles.get(id);
        Vitals vitals = round.vitals.get(id);
        if (!inCombat(round) || !active(round, id) || role == null || !role.hunter || vitals == null
                || abilitiesLocked(hunter)) return false;
        if (round.devices.active(hunter) || vitals.passage != null || skill == HunterAbility.Skill.STRIKE && strikeLocked(hunter)) return false;
        var grab = grab(hunter);
        if (skill != HunterAbility.Skill.SCENT && (vitals.lunge != null
                || ((lockdown.mixin.SpawnTeleportAccessor) hunter.f_8906_).lockdown$pendingPosition() != null)) return false;
        if (grab != null && grab.grabbedEntity != null && skill != HunterAbility.Skill.SCENT) {
            if (skill == HunterAbility.Skill.GRAB) {
                releaseGrab(hunter);
                return true;
            }
            return false;
        }

        long now = hunter.m_9236_().m_46467_();
        if (vitals.hunterCooldowns.getOrDefault(skill, 0L) > now) return false;
        if (skill == HunterAbility.Skill.PASSAGE) {
            vitals.passage = DoorPassage.start(hunter, now);
            if (vitals.passage == null) {
                hunter.m_5661_(text("Наведитесь на закрытую дверь в пределах 3 блоков."), true);
                return false;
            }
            hunter.m_5661_(text("Проникновение · 3 с"), true);
            return true;
        }
        vitals.hunterCooldowns.put(skill, now + 20L * skill.cooldownSeconds);
        if (skill == HunterAbility.Skill.SCENT) {
            vitals.scentUntil = now + 15 * 20;
        } else {
            vitals.lunge = new HunterLunge(hunter, skill);
            hunter.m_6858_(false);
            hunter.m_21011_(InteractionHand.MAIN_HAND, true);
            HealthSync.lunge(hunter, vitals.lunge.motion());
        }
        syncHunter(hunter, round, vitals, now);
        return true;
    }

    public static boolean lunging(ServerPlayer player) {
        MinecraftServer server = player.m_20194_();
        if (server == null) return false;
        var round = round(player);
        var vitals = round.vitals.get(player.m_20148_());
        return inCombat(round) && vitals != null && vitals.lunge != null;
    }

    private static void updateLunges(MinecraftServer server, Round round) {
        for (ServerPlayer hunter : online(server)) {
            var id = hunter.m_20148_();
            Vitals vitals = round.vitals.get(id);
            if (vitals == null || vitals.lunge == null || !active(round, id)) continue;
            if (abilitiesLocked(hunter) || (vitals.lunge.skill == HunterAbility.Skill.STRIKE && strikeLocked(hunter))) {
                cancelLunge(hunter, vitals);
                continue;
            }
            HunterLunge lunge = vitals.lunge;
            List<ServerPlayer> targets = lunge.hit || lunge.grabTarget != null ? List.of() : activeSurvivors(hunter, round);
            if (lunge.skill == HunterAbility.Skill.GRAB) {
                targets = targets.stream().filter(target -> net.ltxprogrammer.changed.ability.GrabEntityAbility
                        .getGrabberSafe(target).isEmpty()).toList();
            }
            ServerPlayer target = lunge.advance(hunter, targets);
            if (target != null) {
                if (lunge.skill == HunterAbility.Skill.STRIKE) {
                    takeSegment(target, round, hunter.m_269291_().m_269075_(hunter), hunter, true);
                    lunge.hit = true;
                } else {
                    lunge.grabTarget = target;
                }
            }
            if (lunge.finished()) {
                if (lunge.grabTarget != null) lunge.hit = attachGrab(hunter, lunge.grabTarget, vitals);
                if (!lunge.hit) hunter.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20, 0, false, false));
                cancelLunge(hunter, vitals);
            }
        }
    }

    private static boolean attachGrab(ServerPlayer hunter, ServerPlayer target, Vitals vitals) {
        var grab = grab(hunter);
        if (grab == null || !Changed.config.server.isGrabEnabled.get() || !isGrabPair(hunter, target)
                || hunter.m_20270_(target) > 1.7 || !hunter.m_142582_(target)) return false;
        vitals.pendingGrab = target.m_20148_();
        try {
            if (!grab.grabEntity(target)) return false;
        } finally {
            vitals.pendingGrab = null;
        }
        sendGrab(hunter, GrabEntityPacket.initialGrab(hunter, target));
        ChangedSounds.broadcastSound(hunter, ChangedSounds.LATEX_GRAB_ENTITY, 1, 1);
        return true;
    }

    private static void cancelLunge(ServerPlayer hunter, Vitals vitals) {
        if (vitals.lunge == null) return;
        vitals.lunge = null;
        HealthSync.lunge(hunter, HealthSync.LungeMotion.STOPPED);
        hunter.f_8906_.m_9780_(hunter.m_20185_(), hunter.m_20186_(), hunter.m_20189_(),
                hunter.m_146908_(), hunter.m_146909_(), Set.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT));
    }

    private static List<ServerPlayer> activeSurvivors(ServerPlayer hunter, Round round) {
        return online(hunter.m_20194_()).stream()
                .filter(p -> p.m_9236_() == hunter.m_9236_() && p.m_6084_() && active(round, p.m_20148_()))
                .filter(p -> !round.roles.get(p.m_20148_()).hunter)
                .toList();
    }

    private static void updatePassage(ServerPlayer hunter, Vitals vitals, long now) {
        var passage = vitals.passage;
        if (passage == null) return;
        if (abilitiesLocked(hunter) || !passage.valid(hunter)) {
            vitals.passage = null;
            hunter.m_5661_(text("Проникновение отменено."), true);
            return;
        }
        long remaining = passage.endsAt() - now;
        if (remaining > 0) {
            if (remaining % 20 == 0) hunter.m_5661_(text("Проникновение · " + remaining / 20 + " с"), true);
            return;
        }
        vitals.passage = null;
        if (!passage.cross(hunter)) {
            hunter.m_5661_(text("За дверью нет безопасного места."), true);
            return;
        }
        var skill = HunterAbility.Skill.PASSAGE;
        vitals.hunterCooldowns.put(skill, now + 20L * skill.cooldownSeconds);
        hunter.m_5661_(text("Проникновение завершено."), true);
    }

    private static void syncHunter(ServerPlayer hunter, Round round, Vitals vitals, long now) {
        List<UUID> marked = List.of();
        int closest = -1;
        if (vitals.scentUntil > now) {
            var survivors = activeSurvivors(hunter, round);
            marked = survivors.stream().limit(LobbyProtocol.CAPACITY).map(ServerPlayer::m_20148_).toList();
            closest = survivors.stream().mapToInt(p -> Math.round(hunter.m_20270_(p))).min().orElse(-1);
        }
        HealthSync.hunter(hunter, new HealthSync.HunterHud(
                skillSeconds(vitals, HunterAbility.Skill.GRAB, now), skillSeconds(vitals, HunterAbility.Skill.STRIKE, now),
                skillSeconds(vitals, HunterAbility.Skill.SCENT, now), skillSeconds(vitals, HunterAbility.Skill.PASSAGE, now), closest, marked));
    }

    private static int skillSeconds(Vitals vitals, HunterAbility.Skill skill, long now) {
        return (int) (Math.max(0, vitals.hunterCooldowns.getOrDefault(skill, 0L) - now + 19) / 20);
    }

    private static void sendGrab(ServerPlayer hunter, GrabEntityPacket packet) {
        Changed.PACKET_HANDLER.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> hunter), packet);
    }

    public static boolean isLockdownGrab(IAbstractChangedEntity owner) {
        var variant = owner.getTransfurVariantInstance();
        return variant != null && variant.abilityInstances.keySet().stream().anyMatch(ClassAbility.class::isInstance);
    }

    public static boolean canGrab(ServerPlayer hunter, LivingEntity target) {
        if (!(target instanceof ServerPlayer survivor) || !isGrabPair(hunter, survivor)) return false;
        Vitals vitals = round(hunter).vitals.get(hunter.m_20148_());
        return vitals != null && survivor.m_20148_().equals(vitals.pendingGrab);
    }

    private static boolean isGrabPair(ServerPlayer hunter, ServerPlayer survivor) {
        MinecraftServer server = hunter.m_20194_();
        if (server == null || hunter.m_9236_() != survivor.m_9236_()
                || !hunter.m_6084_() || !survivor.m_6084_()
                || find(server, survivor.m_20148_()) != survivor) return false;
        Round round = round(hunter);
        Role hunterRole = round.roles.get(hunter.m_20148_());
        Role survivorRole = round.roles.get(survivor.m_20148_());
        return inCombat(round) && hunterRole != null && hunterRole.hunter && survivorRole != null && !survivorRole.hunter
                && active(round, hunter.m_20148_()) && active(round, survivor.m_20148_());
    }

    private static GrabEntityAbilityInstance grab(ServerPlayer hunter) {
        var variant = ProcessTransfur.getPlayerTransfurVariant(hunter);
        return variant == null ? null : variant.getAbilityInstance(ChangedAbilities.GRAB_ENTITY_ABILITY.get());
    }

    private static boolean isHolding(ServerPlayer hunter, ServerPlayer victim) {
        GrabEntityAbilityInstance grab = grab(hunter);
        return grab != null && grab.grabbedEntity == victim;
    }

    private static void releaseGrab(ServerPlayer hunter) {
        GrabEntityAbilityInstance grab = grab(hunter);
        if (grab == null || grab.grabbedEntity == null) return;
        var target = grab.grabbedEntity;
        grab.releaseEntity(false);
        sendGrab(hunter, GrabEntityPacket.release(hunter, target));
    }

    private static void releaseRoundGrabs(MinecraftServer server, Round round) {
        for (ServerPlayer player : online(server)) {
            Role role = round.roles.get(player.m_20148_());
            if (role != null && role.hunter) releaseGrab(player);
        }
    }

    private static void updateGrabs(MinecraftServer server, Round round) {
        for (ServerPlayer hunter : online(server)) {
            UUID id = hunter.m_20148_();
            Role role = round.roles.get(id);
            if (role == null || !role.hunter || !active(round, id)) continue;
            Vitals hunterVitals = round.vitals.get(id);
            GrabEntityAbilityInstance grab = grab(hunter);
            if (hunter.m_20161_() || abilitiesLocked(hunter) || grab == null
                    || !(grab.grabbedEntity instanceof ServerPlayer victim) || !isGrabPair(hunter, victim)) {
                releaseGrab(hunter);
                hunterVitals.grabbedPlayer = null;
                hunterVitals.grabTicks = 0;
                continue;
            }
            if (hunterVitals.grabbedPlayer != victim) {
                hunterVitals.grabbedPlayer = victim;
                hunterVitals.grabTicks = 0;
            }
            if (++hunterVitals.grabTicks < 5 * 20) continue;

            hunterVitals.grabTicks = 0;
            if (round.vitals.get(victim.m_20148_()).current == 1) releaseGrab(hunter);
            takeSegment(victim, round, hunter.m_269291_().m_269075_(hunter), hunter, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void roundHit(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer target)) return;
        if (lobbyLocked(target)) {
            event.setCanceled(true);
            return;
        }
        Round round = round(target);
        DamageSource source = event.getSource();
        var attacker = source.m_7639_();
        if (attacker instanceof ChangedEntity form && form.getUnderlyingPlayer() instanceof ServerPlayer player) {
            attacker = player;
        }
        if (attacker instanceof ServerPlayer player && blocked(player, target)) {
            event.setCanceled(true);
            return;
        }
        UUID id = target.m_20148_();
        if (!round.roles.containsKey(id) || round.phase == Phase.LOBBY) return;

        event.setCanceled(true);
        Vitals vitals = round.vitals.get(id);
        if (!inCombat(round) || !active(round, id) || vitals == null || event.getAmount() <= 0
                || (attacker instanceof ServerPlayer player && isHolding(player, target))) return;

        long now = target.m_9236_().m_46467_();
        if (attacker == null) {
            if (now < vitals.nextEnvironmentalHit) return;
            vitals.nextEnvironmentalHit = now + 20;
        }
        if (attacker instanceof ServerPlayer hunter && isHunterVersusSurvivor(round, hunter, target)) return;
        if (attacker instanceof ServerPlayer player && attacksHunter(round, player, target)
                && (source.m_7640_() != player || !holdsSword(player))) return;

        takeSegment(target, round, source, attacker, true);
    }

    private static boolean takeSegment(ServerPlayer target, Round round, DamageSource source, Entity attacker, boolean knockback) {
        Vitals vitals = round.vitals.get(target.m_20148_());
        if (vitals == null || vitals.current <= 0 || !active(round, target.m_20148_())) return false;
        Role role = round.roles.get(target.m_20148_());
        long now = target.m_9236_().m_46467_();
        boolean playerHit = attacker != null && attacker != target;
        var combat = vitals.combat;
        if (playerHit && now < combat.invulnerableUntil) return false;
        Role attacking = attacker instanceof ServerPlayer player ? round.roles.get(player.m_20148_()) : null;
        if (knockback && !role.hunter && attacking != null && attacking.hunter && vitals.adrenaline.resists(now)) {
            target.m_5661_(text("Адреналин помог избежать потери ХП"), true);
            return false;
        }
        if (playerHit) {
            double window = (role == Role.GUARD ? CombatConfig.GUARD_WINDOW : CombatConfig.HIT_WINDOW).get();
            combat.invulnerableUntil = now + CombatConfig.ticks(window);
        }
        round.generators.interrupt(target);
        round.devices.interrupt(target);
        if (combat.shield > 0) {
            combat.shield--;
        } else {
            vitals.current--;
            if (playerHit && combat.unstable > 0) combat.unstable--;
            else combat.unstable = Math.min(combat.unstable,vitals.current);
            if (role.hunter) vitals.nextHeal = now + 60 * 20;
        }
        vitals.sync(target);
        if (!role.hunter && vitals.current > 0) combat.escapeUntil = now + CombatConfig.ticks(CombatConfig.ESCAPE_SECONDS.get());
        if (knockback && attacker instanceof ServerPlayer player && attacksHunter(round, player, target)) {
            Vitals attackerVitals = round.vitals.get(player.m_20148_());
            if (attackerVitals != null) {
                attackerVitals.stamina.penalize(player, attackerVitals.adrenaline.strength(now));
                player.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 3 * 20, 0, false, false));
            }
        }

        var level = (ServerLevel) target.m_9236_();
        level.m_269196_(target, source);
        if (vitals.current == 0) {
            eliminate(target, round, attacker);
            target.m_21231_().m_289194_(source, target.m_21223_());
            target.m_21153_(0);
            target.m_6667_(source);
        } else if (knockback && attacker != null && attacker != target && target.m_9236_().m_46467_() >= vitals.braceUntil) {
            target.m_147240_(0.4, attacker.m_20185_() - target.m_20185_(), attacker.m_20189_() - target.m_20189_());
            target.f_19811_ = true;
        }
        return true;
    }

    private static Vitals activeVitals(ServerPlayer player) {
        MinecraftServer server = player.m_20194_();
        if (server == null) return null;
        Round round = round(player);
        UUID id = player.m_20148_();
        return inCombat(round) && active(round, id) ? round.vitals.get(id) : null;
    }

    private static Stamina activeStamina(ServerPlayer player) {
        Vitals vitals = activeVitals(player);
        return vitals == null ? null : vitals.stamina;
    }

    static boolean unstuck(ServerPlayer player) {
        var vitals = activeVitals(player);
        if (vitals == null || !player.m_6084_() || !player.m_5830_()) {
            tell(player, "Освобождение доступно, когда вы застряли в блоке.");
            return false;
        }
        if (abilitiesLocked(player) || vitals.passage != null || vitals.lunge != null
                || net.ltxprogrammer.changed.ability.GrabEntityAbility.getGrabberSafe(player).isPresent()) {
            tell(player, "Дождитесь окончания захвата или действия способности.");
            return false;
        }
        var round = round(player);
        var level = (ServerLevel) player.m_9236_();
        var safe = vitals.lastSafe;
        if (safe == null || !safe.isSafe(player, level)) {
            var spawn = round.spawnPoints.get(player.m_20148_());
            safe = spawn == null ? null : spawn.safeFor(player);
        }
        if (safe == null) {
            tell(player, "Свободная точка не найдена.");
            return false;
        }
        round.generators.interrupt(player);
        round.devices.interrupt(player);
        player.m_20334_(0, 0, 0);
        player.f_19789_ = 0;
        safe.teleport(player);
        tell(player, "Вы вернулись на безопасную точку.");
        return true;
    }

    static void toggleCrawl(ServerPlayer player) {
        var vitals = activeVitals(player);
        if (vitals == null || devices(player).active(player) || round(player).generators.repairing(player)
                || movementLocked(player) || lunging(player)
                || forcedCrouch(player) || net.ltxprogrammer.changed.ability.GrabEntityAbility.getGrabberSafe(player).isPresent()) return;
        vitals.combat.crawl = !vitals.combat.crawl;
        if (vitals.combat.crawl) player.m_6858_(false);
    }

    public static boolean crawling(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && vitals.combat.crawl;
    }

    public static boolean forcedCrouch(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && vitals.combat.crouched(player.m_9236_().m_46467_());
    }

    public static boolean movementLocked(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && (waiting(player, vitals) || vitals.combat.knockedOut(player.m_9236_().m_46467_()));
    }

    private static net.minecraft.world.effect.MobEffect blindness() {
        return ForgeRegistries.MOB_EFFECTS.getValue(new ResourceLocation("minecraft", "blindness"));
    }

    private static boolean waiting(ServerPlayer player, Vitals vitals) {
        return vitals != null && player.m_9236_().m_46467_() < vitals.hunterReadyAt;
    }

    private static int remainingHunterWait(ServerPlayer player, Vitals vitals) {
        return waiting(player, vitals) ? (int) ((vitals.hunterReadyAt - player.m_9236_().m_46467_() + 19) / 20) : 0;
    }

    private static boolean strikeLocked(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && player.m_9236_().m_46467_() < vitals.combat.strikeLockedUntil;
    }

    public static boolean sprintLocked(ServerPlayer player) {
        var stamina = activeStamina(player);
        return stamina != null && (stamina.locked() || RoundStatus.stunned(player) || lunging(player)
                || crawling(player) || forcedCrouch(player) || movementLocked(player));
    }

    public static boolean abilitiesLocked(ServerPlayer player) {
        var stamina = activeStamina(player);
        return stamina != null && (stamina.abilitiesLocked() || RoundStatus.stunned(player) || movementLocked(player));
    }

    public static boolean stumbling(ServerPlayer player) {
        var stamina = activeStamina(player);
        return stamina != null && stamina.stumbling();
    }

    public static boolean jumpAllowed(ServerPlayer player) {
        var stamina = activeStamina(player);
        return stamina == null || (!devices(player).active(player) && !round(player).generators.repairing(player)
                && !lunging(player) && !RoundStatus.stunned(player) && !crawling(player)
                && !forcedCrouch(player) && !movementLocked(player) && stamina.jumpReady(player.m_9236_().m_46467_()));
    }

    public static boolean spendJump(ServerPlayer player) {
        if (devices(player).active(player) || round(player).generators.repairing(player)) return false;
        var stamina = activeStamina(player);
        if (stamina == null) return true;
        if (!jumpAllowed(player)) return false;
        Vitals vitals = round(player).vitals.get(player.m_20148_());
        long now = player.m_9236_().m_46467_();
        return stamina.jump(player, now, vitals.adrenaline.strength(now));
    }

    private static boolean isHunterVersusSurvivor(Round round, ServerPlayer hunter, ServerPlayer survivor) {
        return attacksHunter(round, survivor, hunter);
    }

    private static boolean attacksHunter(Round round, ServerPlayer attacker, ServerPlayer target) {
        Role attacking = round.roles.get(attacker.m_20148_());
        Role defending = round.roles.get(target.m_20148_());
        return attacking != null && !attacking.hunter && defending != null && defending.hunter;
    }

    private static boolean holdsSword(ServerPlayer player) {
        return player.m_21205_().m_41720_() instanceof SwordItem;
    }

    private static void updatePhysicalState(MinecraftServer server, Round round) {
        if (round.ticks % 5 == 0) scanAdrenaline(server, round);
        for (ServerPlayer player : online(server)) {
            UUID id = player.m_20148_();
            Vitals vitals = round.vitals.get(id);
            if (vitals == null || !active(round, id)) continue;

            long now = player.m_9236_().m_46467_();
            var combat = vitals.combat;
            if (round.ticks % 5 == 0 && player.m_20096_() && !player.m_5830_()
                    && !combat.crawl && vitals.passage == null && vitals.lunge == null
                    && net.ltxprogrammer.changed.ability.GrabEntityAbility.getGrabberSafe(player).isEmpty()) {
                var point = ArenaSetup.Point.at(player);
                if (point.isSafe(player, (ServerLevel) player.m_9236_())) vitals.lastSafe = point;
            }
            if (RoundStatus.stunned(player) || combat.knockedOut(now)) {
                if (player.m_20142_()) player.m_6858_(false);
                player.m_20334_(0, Math.min(0, player.m_20184_().f_82480_), 0);
            }
            boolean hunter = round.roles.get(id).hunter;
            if (combat.crouched(now) || combat.crawl) player.m_6858_(false);
            vitals.stamina.update(player, vitals.adrenaline.strength(now),now < combat.mobilizedUntil,combat.knockedOut(now));
            if (combat.batonToken != null && now >= combat.batonUntil) endBaton(player,round,combat,false);
            if (combat.nextHealing > 0 && now >= combat.nextHealing && now <= combat.healingUntil) {
                if (vitals.current < vitals.maximum) {
                    vitals.current++;
                    vitals.sync(player);
                }
                combat.nextHealing = now + 65;
            }
            if (combat.healingUntil < now) combat.nextHealing = 0;
            boolean nearDuty = !hunter && receivesDuty(player,round,now);
            List<UUID> teammates = combat.batonToken == null ? List.of() : online(server).stream()
                    .filter(other -> other != player && other.m_9236_() == player.m_9236_()
                            && active(round,other.m_20148_()) && !round.roles.get(other.m_20148_()).hunter)
                    .limit(LobbyProtocol.CAPACITY).map(ServerPlayer::m_20148_).toList();
            combat.update(player,now,nearDuty,teammates);
            if (!hunter) continue;
            boolean passing = vitals.passage != null;
            updatePassage(player, vitals, now);
            if (round.ticks % 20 == 0 || vitals.scentUntil == now || passing && vitals.passage == null) {
                syncHunter(player, round, vitals, now);
            }
            if (vitals.current < vitals.maximum && now >= vitals.nextHeal) {
                vitals.current++;
                vitals.nextHeal = now + 60 * 20;
                vitals.sync(player);
            }
        }
    }

    private static boolean receivesDuty(ServerPlayer player, Round round, long now) {
        for (ServerPlayer other : online(player.m_20194_())) {
            Vitals vitals = round.vitals.get(other.m_20148_());
            if (other != player && vitals != null && active(round,other.m_20148_())
                    && other.m_9236_() == player.m_9236_() && vitals.combat.dutyUntil > now
                    && other.m_20270_(player) <= 30) return true;
        }
        return false;
    }

    private static void scanAdrenaline(MinecraftServer server, Round round) {
        List<ServerPlayer> hunters = new ArrayList<>();
        List<ServerPlayer> survivors = new ArrayList<>();
        Set<UUID> concealed = new HashSet<>();
        for (ServerPlayer player : online(server)) {
            UUID id = player.m_20148_();
            if (!active(round, id)) continue;
            if (round.roles.get(id).hunter) {
                hunters.add(player);
                if (round.vitals.get(id).camouflage != 0) concealed.add(id);
            } else {
                survivors.add(player);
            }
        }
        for (ServerPlayer survivor : survivors) {
            round.vitals.get(survivor.m_20148_()).adrenaline.observe(
                    survivor, hunters, concealed, survivor.m_9236_().m_46467_());
        }
    }

    @SubscribeEvent
    public void disableHunger(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        MinecraftServer server = player.m_20194_();
        Round round = round(player);
        if (editing(player)) return;
        if (!TestArena.get(server).ready() && (round.phase == Phase.LOBBY || !round.roles.containsKey(player.m_20148_()))) return;

        var inventory = player.m_150109_();
        if (inventory.f_35977_ >= HOTBAR_SLOTS) inventory.f_35977_ = HOTBAR_SLOTS - 1;
        var food = player.m_36324_();
        food.m_38705_(20);
        food.m_38717_(20);
        food.m_150378_(0);
    }

    @SubscribeEvent
    public void cancelVanillaHealing(LivingHealEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && round(player).vitals.containsKey(player.m_20148_())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void restrictIntoxicatedItems(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Vitals vitals = activeVitals(player);
        if (vitals == null) return;
        UseAnim use = event.getItem().m_41780_();
        if ((use == UseAnim.EAT || use == UseAnim.DRINK)
                && intoxicated(player,vitals.combat,player.m_9236_().m_46467_())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void markPlayerDrop(ItemTossEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && activeVitals(player) != null) {
            trackRoundDrop(player, event.getEntity());
        }
        event.getEntity().m_20049_("LockdownPlayerDrop");
    }

    @SubscribeEvent
    public void pickupCard(PlayerEvent.ItemPickupEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Vitals vitals = activeVitals(player);
        var drop = event.getOriginalEntity();
        checkPickupBonus(player, drop, event.getStack(), vitals);
    }

    private static void checkPickupBonus(ServerPlayer player, ItemEntity drop, ItemStack stack, Vitals vitals) {
        if (vitals != null && !drop.m_19880_().contains("LockdownPlayerDrop")
                && !AccessControl.isCard(stack)
                && vitals.searchedDrops.add(drop.m_20148_())) rollCard(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void lootCrate(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND
                || player.m_20161_() || event.getUseBlock() == net.minecraftforge.eventbus.api.Event.Result.DENY) return;
        Vitals vitals = activeVitals(player);
        if (vitals == null) return;
        var container = event.getLevel().m_7702_(event.getPos());
        if (!(container instanceof ChestBlockEntity || container instanceof BarrelBlockEntity
                || container instanceof ShulkerBoxBlockEntity)) return;
        vitals.openingCrate = GlobalPos.m_122643_(event.getLevel().m_46472_(),event.getPos());
        vitals.openingCrateAt = event.getLevel().m_46467_();
    }

    @SubscribeEvent
    public void openedCrate(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Vitals vitals = activeVitals(player);
        if (vitals == null || vitals.openingCrate == null) return;
        GlobalPos crate = vitals.openingCrate;
        vitals.openingCrate = null;
        if (vitals.openingCrateAt != player.m_9236_().m_46467_()) return;
        if ((event.getContainer() instanceof ChestMenu || event.getContainer() instanceof ShulkerBoxMenu)
                && vitals.searchedCrates.add(crate)) rollCard(player);
    }

    static void trackRoundDrop(ServerPlayer player, ItemEntity item) {
        var stack = item.m_32055_();
        if (RoundItems.isLocationCard(stack) || stack.m_41720_() == RoundItems.LIFT_CARD.get()
                || stack.m_41720_() == RoundItems.REAGENT.get()) item.m_149678_();
        var drops = round(player).looseDrops;
        drops.removeIf(Entity::m_213877_);
        drops.add(item);
    }

    static void objectiveCompleted(ServerPlayer player, RoundPoints.Task task) {
        UUID id = player.m_20148_();
        round(player).tasks.merge(id, 1, Integer::sum);
        award(player.m_20194_(), id, task.points, task.label);
    }

    private static void award(MinecraftServer server, UUID id, int points, String label) {
        WorldStats.get(server).addPoints(id, points);
        ServerPlayer player = find(server, id);
        if (player != null) {
            HealthSync.points(player, points, label);
            sendLobby(player, false, "");
        }
    }

    static double labCardBonus(ServerPlayer player, int elapsedTicks) {
        return round(player).roles.get(player.m_20148_()) == Role.LAB_ASSISTANT
                ? cardChance(true, elapsedTicks) * 100 : 0;
    }

    static boolean storeRoundItem(ServerPlayer player, ItemStack stack) {
        var inventory = player.m_150109_();
        for (int i = 0; i < HOTBAR_SLOTS && !stack.m_41619_(); i++) {
            ItemStack existing = inventory.m_8020_(i);
            if (!existing.m_41619_() && ItemStack.m_150942_(existing, stack)) {
                int moved = Math.min(stack.m_41613_(), existing.m_41741_() - existing.m_41613_());
                existing.m_41769_(moved);
                stack.m_41774_(moved);
            }
        }
        for (int i = 0; i < HOTBAR_SLOTS && !stack.m_41619_(); i++) {
            if (inventory.m_8020_(i).m_41619_()) inventory.m_6836_(i, stack.m_41620_(stack.m_41741_()));
        }
        inventory.m_6596_();
        return stack.m_41619_();
    }

    static double cardChance(boolean lab, int elapsedTicks) {
        if (!lab) return 0.005;
        int minute = Math.max(0,elapsedTicks) / 1200;
        return Math.min(0.05,0.01 + Math.max(0,minute-4) * 0.005);
    }

    private static void rollCard(ServerPlayer player) {
        Round round = round(player);
        Role role = round.roles.get(player.m_20148_());
        if (role == null || role.hunter || ThreadLocalRandom.current().nextDouble() >=
                cardChance(role == Role.LAB_ASSISTANT, round.duration-round.ticks)) return;
        AccessZone[] zones = AccessZone.values();
        AccessZone zone = zones[ThreadLocalRandom.current().nextInt(zones.length)];
        int slot = availableHotbarSlot(player);
        if (slot < 0) return;
        player.m_150109_().m_6836_(slot, RoundItems.accessCard(zone));
        player.m_150109_().m_6596_();
        tell(player, "Найдена карта: " + zone.label + ".");
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        B01Map.atmosphere(server.m_129783_());
        Intercom.tick(server);
        var games = games(server);
        for (Round round : games.all()) tickRound(server, round);
        games.prune();
    }

    private static void tickRound(MinecraftServer server, Round round) {
        if (round.phase == Phase.LOBBY) {
            if (server.m_129921_() % 10 == 0) {
                ServerLevel level = server.m_129783_();
                for (UUID id : round.editors.keySet()) {
                    ServerPlayer player = find(server, id);
                    if (player == null || player.m_9236_() != level) continue;
                    var tool = MapTools.selected(player.m_21205_());
                    if (tool != null && tool.showsMarkers()) {
                        ArenaSetup.get(server).preview(player, level, tool.removalTarget);
                    }
                }
            }
            return;
        }
        if (round.checkWinAfterDeath) {
            round.checkWinAfterDeath = false;
            checkWin(server, round);
        }
        round.cooldown.replaceAll((id, ticks) -> Math.max(0, ticks - 1));
        if (--round.ticks <= 0) {
            if (round.phase == Phase.COUNTDOWN) begin(server, round);
            else if (inCombat(round)) conclude(server, round, round.escaped.isEmpty(), "Комплекс заполнен газом. ");
            else finish(server, round, "");
            return;
        }
        if (round.phase == Phase.COUNTDOWN) {
            if (round.ticks % 20 == 0) {
                round.room.sync(server, false);
            }
            return;
        }
        if (round.ticks % 20 == 0) syncProfiles(server, round);
        if (round.phase == Phase.WRAP_UP) return;

        int elapsed = round.duration - round.ticks;
        if (elapsed % 20 == 0 && !hasEscapeRoute(server, round, elapsed)) {
            conclude(server, round, round.escaped.isEmpty(), "Все пути эвакуации закрыты. ");
            return;
        }
        round.devices.tick(server);
        for (ServerPlayer player : online(server)) {
            if (waiting(player, round.vitals.get(player.m_20148_()))) {
                player.m_20334_(0, 0, 0);
                player.m_6858_(false);
            }
        }
        round.generators.tick(server.m_129783_());
        updateLunges(server, round);
        updatePhysicalState(server, round);
        updateStalkers(server, round);
        updateGrabs(server, round);
        int finalTicks = Math.min(120 * 20, Math.max(20, round.duration / 4));
        if (round.phase == Phase.RUNNING && round.ticks <= finalTicks) {
            round.phase = Phase.FINAL;
            broadcast(server, round, "Тревога: газ распространяется. Найдите выход!");
        }
        if (round.ticks % 5 == 0) {
            round.exits.tick(server, round.rules, elapsed, round.duration, round.generators.activeCount(), round.objectives);
        }
    }
    @SubscribeEvent
    public void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Round round = round(player);
            if (inCombat(round) && active(round, player.m_20148_())) eliminate(player, round, event.getSource().m_7639_());
        }
    }
    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.m_20194_();
        Round round = round(player);
        UUID id = player.m_20148_();
        var vitals = round.vitals.get(id);
        if (vitals != null) {
            setCamouflage(server, id, vitals, 0);
            Stamina.clearEffects(player);
            CombatState.clear(player);
            if (inCombat(round) && active(round, id)) returnKeys(player, round);
            clearRoundInventory(player);
        }
        round.devices.interrupt(player);
        round.lobbyOnRespawn.remove(id);
        AccessControl.clearSelection(player);
        Intercom.clear(player);
        round.room.forgetChatRate(player);
        EditorSession editor = round.editors.remove(id);
        if (editor != null) {
            editor.restore(player);
            player.m_143403_(editor.mode());
            round.returnOnRespawn.put(id, editor.origin());
        }
        round.room.remove(player);
        if (round.phase != Phase.LOBBY) {
            var origin = round.returnPoints.remove(id);
            if (origin != null && player.m_6084_()) origin.teleport(player);
            var mode = round.previousModes.remove(id);
            if (mode != null) player.m_143403_(mode);
        }
        if (round.phase == Phase.LOBBY) {
            if (round.transformed.remove(id)) reset(player);
            round.roles.remove(id);
        } else if (round.phase == Phase.COUNTDOWN && round.roles.containsKey(id)) {
            finish(server, round, "Запуск отменён: участник отключился.");
        } else if (inCombat(round) && active(round, id)) {
            round.abandoned.add(id);
            round.eliminated.add(id);
            if (round.transformed.remove(id)) reset(player);
            round.room.sync(server, false);
            checkWin(server, round);
        }
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Round round = round(player);
            UUID id = player.m_20148_();
            HealthSync.hide(player);
            if (round.phase != Phase.LOBBY && round.eliminated.contains(id)) {
                spectate(player, round);
            } else if (round.lobbyOnRespawn.remove(id)) {
                TestArena.lobby(player);
            } else {
                ArenaSetup.Point origin = round.returnOnRespawn.remove(id);
                if (origin != null) origin.teleport(player);
            }
        }
    }
    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Round round = round(player);
        UUID id = player.m_20148_();
        if (round.pendingReset.remove(id)) reset(player);
        GameType mode = round.pendingModes.remove(id);
        if (mode != null) player.m_143403_(mode);
        ArenaSetup.Point origin = round.returnOnRespawn.remove(id);
        if (origin != null && player.m_6084_()) origin.teleport(player);
        else if (origin != null) round.returnOnRespawn.put(id, origin);
        ArenaSetup setup = ArenaSetup.get(player.m_20194_());
        if (round.phase == Phase.LOBBY && setup.lobby() != null && (setup.training() || AccessControl.get(player.m_20194_().m_129783_()).isB01())) {
            player.m_143403_(GameType.ADVENTURE);
            setup.lobby().teleport(player);
        } else if (TestArena.get(player.m_20194_()).ready()) {
            player.m_143403_(GameType.ADVENTURE);
            TestArena.lobby(player);
        }
        if (round.phase != Phase.LOBBY && round.eliminated.contains(id)) spectate(player, round);
        HealthSync.hide(player);
        syncProfile(player, round);
        for (var entry : round.vitals.entrySet()) {
            if (entry.getValue().camouflage != 0) HealthSync.camouflage(player, entry.getKey(), entry.getValue().camouflage);
        }
        round.room.send(player, lobbyLocked(player), "");
    }

    @SubscribeEvent
    public void openLobbyMenu(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player
                && !editing(player)
                && event.getLevel() == player.m_20194_().m_129783_()
                && event.getPos().equals(TestArena.MENU_BLOCK)
                && TestArena.get(player.m_20194_()).ready()) {
            menu(player.m_20203_());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void startTestMap(ServerStartedEvent event) {
        TrainingMap.install(event.getServer());
        var arena = ArenaSetup.get(event.getServer());
        var level = event.getServer().m_129783_();
        arena.installTrainingExits(level);
        arena.installStandardTraining(level);
        ArenaSetup.get(event.getServer()).removeLegacyStations(event.getServer().m_129783_());
        AccessControl.initialize(event.getServer());
        AccessControl.closeDoors(event.getServer(), ArenaInstance.BASE);
        FloorLootSpawns.reset(event.getServer(), true, ArenaInstance.BASE);
        if (Boolean.getBoolean("lockdown.testArena")) {
            MinecraftServer server = event.getServer();
            boolean ready = TestArena.get(server).build(server.m_129783_());
            LOG.log(ready ? System.Logger.Level.INFO : System.Logger.Level.ERROR,
                    ready ? "Lockdown test arena ready" : "Lockdown test arena site is occupied");
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void lockAccessDoors(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) return;
        if (event.getHand() == InteractionHand.MAIN_HAND && editing(player)
                && event.getItemStack().m_41720_() == RoundItems.READER.get()) {
            String result = AccessControl.get(level).placeOrLink(player, level, event.getPos(), event.getHitVec().m_82434_());
            player.m_5661_(text(result), true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (event.getHand() == InteractionHand.MAIN_HAND && editing(player) && MapTools.isTool(event.getItemStack())) {
            String message = MapTools.use(player, level, event.getHitVec());
            if (message != null) player.m_5661_(text(message), true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (event.getHand() == InteractionHand.MAIN_HAND
                && event.getItemStack().m_41720_() != RoundItems.INTERCOM_MICROPHONE.get()
                && event.getItemStack().m_41720_() != RoundItems.INTERCOM_SPEAKER.get()
                && Intercom.use(player, level, event.getPos())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        var round = round(player);
        if (!editing(player) && (round.devices.active(player) || round.generators.repairing(player))) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (event.getHand() == InteractionHand.MAIN_HAND && !editing(player)
                && (round.objectives.use(player, level, event.getPos(), round.rules, round.duration - round.ticks)
                || round.exits.use(player, event.getPos(), round.rules, round.duration - round.ticks)
                || round.generators.use(player, level, event.getPos()))) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        var access = AccessControl.get(level);
        var state = level.m_8055_(event.getPos());
        if (player.m_20161_() && state.m_60713_(AccessControl.READER.get()) && AccessControl.isCard(event.getItemStack())) {
            event.setCancellationResult(state.m_60734_().m_6227_(state, level, event.getPos(), player,
                    event.getHand(), event.getHitVec()));
            event.setCanceled(true);
            return;
        }
        if (editing(player)) {
            if (event.getHand() != InteractionHand.MAIN_HAND) return;
            AccessZone zone = RoundItems.accessZone(event.getItemStack());
            String message;
            if (zone != null) message = access.setZone(level, event.getPos(), zone);
            else if (event.getItemStack().m_41619_()) message = access.editLink(player, level, event.getPos());
            else return;
            if (message == null) return;
            event.setCancellationResult(net.minecraft.world.InteractionResult.m_19078_(false));
            event.setCanceled(true);
            tell(player, message);
        } else if (access.isLockedDoor(level, event.getPos())) {
            event.setCancellationResult(net.minecraft.world.InteractionResult.m_19078_(false));
            event.setCanceled(true);
            if (event.getHand() == InteractionHand.MAIN_HAND) tell(player, "Откройте дверь картой через считыватель.");
        }
    }
    private static boolean blocked(ServerPlayer a,ServerPlayer b){Round r=round(a);if(r!=round(b))return true;if(r.phase==Phase.LOBBY)return r.room.exists() || TestArena.get(a.m_20194_()).ready();UUID x=a.m_20148_(),y=b.m_20148_();if(!r.roles.containsKey(x)&&!r.roles.containsKey(y))return false;if(r.phase==Phase.COUNTDOWN||!active(r,x)||!active(r,y))return true;return r.roles.get(x).hunter==r.roles.get(y).hunter;}
    @SubscribeEvent
    public void attack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer attacker) || !(event.getTarget() instanceof ServerPlayer target)) return;
        Round round = round(attacker);
        if (RoundItems.isBaton(attacker.m_21205_())) {
            event.setCanceled(true);
            if (!blocked(attacker,target)) batonAttack(attacker,target,round);
            return;
        }
        if (blocked(attacker, target) || (inCombat(round) && (isHunterVersusSurvivor(round, attacker, target)
                || (attacksHunter(round, attacker, target) && !holdsSword(attacker))))) {
            event.setCanceled(true);
        }
    }
    @SubscribeEvent
    public void openLoot(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (event.getTarget() instanceof FloorLoot loot && editing(player) && MapTools.isTool(player.m_21205_())) {
            var tool = MapTools.selected(player.m_21205_());
            if (tool == MapTools.Tool.LOOT) {
                var floor = loot.m_20183_().m_7495_();
                var hit = new net.minecraft.world.phys.BlockHitResult(loot.m_20182_(), net.minecraft.core.Direction.UP, floor, false);
                String message = MapTools.use(player, (ServerLevel) player.m_9236_(), hit);
                if (message != null) player.m_5661_(text(message), true);
            }
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (event.getTarget() instanceof ItemEntity loot && (loot instanceof FloorLoot || manualPickup(player))) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            Vitals vitals = activeVitals(player);
            if (!loot.m_6084_() || loot.m_32063_() || (!editing(player) && vitals == null)) return;
            ItemStack stack = loot.m_32055_();
            if (stack.m_41619_()) return;
            ItemStack picked = stack.m_41777_();
            boolean stored = storeRoundItem(player, stack);
            if (picked.m_41613_() == stack.m_41613_()) {
                tell(player, "Освободите место на панели.");
                return;
            }
            if (stored) loot.m_146870_();
            else loot.m_32045_(stack.m_41777_());
            checkPickupBonus(player, loot, picked, vitals);
            tell(player, "Подобрано · " + picked.m_41786_().getString());
            return;
        }
        Round round = round(player);
        LootPuddle puddle = round.puddles.get(event.getTarget().m_19879_());
        if (puddle == null || !active(round, player.m_20148_())) return;
        puddle.open(player);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public void preventRoundExperienceDrops(LivingExperienceDropEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && round(player).vitals.containsKey(player.m_20148_())) {
            event.setDroppedExperience(0);
        }
    }

    @SubscribeEvent public void mobSpawn(EntityJoinLevelEvent e){
        if (e.loadedFromDisk() && !e.getLevel().f_46443_ && e.getEntity().m_19880_().contains(LootPuddle.TAG)) {
            e.setCanceled(true);
            return;
        }
        if (e.getEntity() instanceof Mob mob && mob.m_20194_() != null && !e.loadedFromDisk()
                && phase(mob.m_20194_()) != Phase.LOBBY) e.setCanceled(true);
    }
    @SubscribeEvent public void stopping(ServerStoppingEvent event) {
        var server = event.getServer();
        for (var round : games(server).all()) {
            finish(server, round, "Сервер остановлен.");
            for (var id : round.transformed) {
                var player = find(server, id);
                if (player != null) reset(player);
            }
        }
        GAMES.remove(server);
    }
}
