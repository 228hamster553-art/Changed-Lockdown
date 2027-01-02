package lockdown;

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

        LAB_ASSISTANT("Лаборант", false, "4 ХП. Стимуляторы действуют дольше, чаще попадаются карты. Активный стимулятор: 40 с, затем интоксикация."),
        GUARD("Охранник", false, "5 ХП и 1 защита, окно 3,5 с, устойчивость к падению. Дубинка на 50 с и подсветка союзников."),
        CONDUIT("Проводник", true, "Подключает генератор и видит тех, кто его чинит."),
        MIMIC("Мимик", true, "4 ХП. Поглощает лужи, копирует внешность и снимает 2 ХП ударом."),
        MEDIC("Медик", false, "2 ХП и 1 защита. Видит раненых союзников, лечит шприцем и скрывается в белой пелене."),
        MELODY("Мелоди", false, "2 ХП и 1 защита. Видит преследователей. Бумбокс усиливает треки за попадания в ритм."),
        CURSED("Проклятый", false, "2 ХП и 1 нестабильное. Последний выживший получает третье ХП и один шанс пережить смертельный удар."),
        ENGINEER("Инженер", false, "Точная настройка · ремонт +25%, зона +30%. Видит ловушки в 8 м. Удерживайте ПКМ 2 с для обезвреживания."),
        GHOST("Призрак", true, "В темноте скрыт и видит движущихся выживших. Тихий удар · 4 с."),
        TRAPPER("Трапер", true, "До трёх ловушек. Срабатывание приносит кровь. Рывок доступен 4 с."),
        LUMINAR("Луминар", true, "Снаряд оставляет след. Пересеките его для повторного рывка."),
        HOPPER("Скачок", true, "Прыгайте в такт. Три ускорения удлиняют выпад."),
        POSSESSED("Одержимый", true, "Кровавый след · погоня даёт заряды. Нет обоняния.");

        final String label;
        final boolean hunter;
        final String ability;

        Role(String label, boolean hunter, String ability) {
            this.label = label;
            this.hunter = hunter;
            this.ability = ability;
        }

        int price() {
            return switch (this) {
                case LAB_ASSISTANT, HOPPER, MIMIC -> 0;
                case CURSED -> 500;
                case GUARD, TRAPPER -> 750;
                case MEDIC, LUMINAR -> 1000;
                case MELODY, CONDUIT -> 1250;
                case ENGINEER, GHOST, POSSESSED -> 1500;
            };
        }

        // Saved world purchases use the original bit positions, independent of the network enum.
        int purchaseBit() {
            return switch (this) {
                case GUARD -> 1 << 1;
                case CONDUIT -> 1 << 4;
                case MEDIC -> 1 << 7;
                case MELODY -> 1 << 8;
                case CURSED -> 1 << 9;
                case ENGINEER -> 1 << 10;
                case GHOST -> 1 << 11;
                case TRAPPER -> 1 << 12;
                case LUMINAR -> 1 << 13;
                case POSSESSED -> 1 << 15;
                case LAB_ASSISTANT, MIMIC, HOPPER -> 0;
            };
        }

        boolean canUseSurvivorItems() {
            return !hunter || this == MIMIC;
        }

        int maxHealth() {
            return switch (this) {
                case MEDIC, MELODY -> 2;
                case CURSED -> 3;
                case GUARD -> 5;
                case GHOST, LUMINAR, HOPPER -> 6;
                case ENGINEER, MIMIC, LAB_ASSISTANT -> 4;
                default -> 8;
            };
        }

        boolean specialist() {
            return switch (this) {
                case ENGINEER, GHOST, TRAPPER, LUMINAR, HOPPER, CONDUIT, POSSESSED -> true;
                default -> false;
            };
        }

        int protection() {
            return this == ENGINEER ? 2 : this == MEDIC || this == MELODY || this == GUARD ? 1 : 0;
        }

        String defaultForm() {
            var form = switch (this) {
                case CONDUIT -> new ResourceLocation("changed:form_latex_shark");
                case MIMIC -> ChangedTransfurVariants.LATEX_HUMAN.getId();
                case GHOST -> new ResourceLocation("changed:form_latex_snow_leopard/male");
                case TRAPPER -> new ResourceLocation("changed:form_latex_stiger");
                case LUMINAR -> new ResourceLocation("changed_addon:form_luminara_crystal_being/male");
                case HOPPER -> new ResourceLocation("changed_addon:form_himalayan_crystal_gas_cat/male");
                case POSSESSED -> new ResourceLocation("changed_addon:form_void_fox");
                default -> throw new IllegalStateException("Only hunters have a default Changed form");
            };
            return form.toString();
        }
        String id(){return name().toLowerCase(Locale.ROOT);}

        String abilityName() {
            return switch (this) {
                case LAB_ASSISTANT -> "Мобилизирующий стимулятор";
                case GUARD -> "Дубинка";
                case MEDIC -> "Медицинский стимулятор";
                case MELODY -> "Пение";
                case CURSED -> "Последний свидетель";
                case ENGINEER, GHOST, TRAPPER, LUMINAR, HOPPER, CONDUIT, POSSESSED -> ClassSkills.forRole(this).get(0).name();
                case MIMIC -> "Поглощение";
            };
        }

        String icon() {
            return this == MIMIC ? "hunter_grab" : id();
        }
    }
    public static final int HOTBAR_SLOTS = 5;
    private static final int START_DELAY = 3 * 20;
    enum Phase { LOBBY, COUNTDOWN, RUNNING, FINAL, WRAP_UP }
    private static final Pattern FORM=Pattern.compile("changed(?:_addon)?:[a-z0-9_./-]+");
    private static final Map<MinecraftServer, Games> GAMES = new WeakHashMap<>();

    private static final class Games {
        final Round common = new Round(new LobbyRoom());
        final Map<Integer, Round> rooms = new LinkedHashMap<>();
        final Map<UUID, FinishedReturn> finishedReturns = new HashMap<>();
        int nextId = 1;

        Round of(UUID id) {
            for (var round : rooms.values()) if (round.practice && round.roles.containsKey(id)) return round;
            for (var round : rooms.values()) {
                if (round.room.contains(id) || round.roles.containsKey(id)
                        || round.returnOnRespawn.containsKey(id) || round.lobbyOnRespawn.contains(id)) return round;
            }
            return common;
        }

        void prune() {
            finishedReturns.values().removeIf(entry -> System.nanoTime() >= entry.until());
            rooms.values().removeIf(round -> {
                if (round.room.exists() || round.phase != Phase.LOBBY
                        || !round.returnOnRespawn.isEmpty() || !round.lobbyOnRespawn.isEmpty()) return false;
                if (round.onlineHost != null) round.onlineHost.close();
                return true;
            });
        }

        List<Round> all() {
            var result = new ArrayList<Round>(rooms.values());
            result.add(common);
            return result;
        }
    }

    private record FinishedReturn(Round round, long until) {}

    private static Games games(MinecraftServer server) {
        return GAMES.computeIfAbsent(server, ignored -> new Games());
    }

    static Round round(ServerPlayer player) {
        return games(player.m_20194_()).of(player.m_20148_());
    }

    private static Round round(CommandSourceStack source) {
        var player = source.m_230896_();
        return player == null ? games(source.m_81377_()).common : round(player);
    }

    static List<LobbyProtocol.RoomInfo> directory(MinecraftServer server) {
        var list = new ArrayList<LobbyProtocol.RoomInfo>();
        games(server).rooms.forEach((id, round) -> {
            if (round.room.exists()) list.add(round.room.info(server, id, round.phase != Phase.LOBBY, inCombat(round)));
        });
        return list;
    }

    static int roomId(ServerPlayer player) {
        var games = games(player.m_20194_());
        var current = games.of(player.m_20148_());
        for (var entry : games.rooms.entrySet()) if (entry.getValue() == current) return entry.getKey();
        return -1;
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
        MinecraftForge.EVENT_BUS.addListener(VentNetwork::removeLegacyBlock);
        MinecraftForge.EVENT_BUS.addListener(RoundItems::removeLegacyItem);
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
    static ServerPlayer find(MinecraftServer s, UUID id) {
        for (ServerPlayer p : online(s)) if (p.m_20148_().equals(id)) return p;
        var round = games(s).of(id);
        var seat = round.away.get(id);
        if (seat != null) return seat.body;
        return round.practiceTargets.get(id);
    }
    static List<ServerPlayer> actors(MinecraftServer server, Round round) {
        var actors = new ArrayList<>(online(server));
        for (var seat : round.away.values()) if (active(round, seat.body.m_20148_())
                && server.m_6846_().m_11259_(seat.body.m_20148_()) == null) actors.add(seat.body);
        return actors;
    }

    private static void broadcast(MinecraftServer s,Round r,String message){for(ServerPlayer p:online(s))if(r.roles.containsKey(p.m_20148_()))tell(p,message);}
    private static boolean admin(CommandSourceStack s){return s.m_6761_(2);}
    private static LiteralArgumentBuilder<CommandSourceStack> literal(String s){return LiteralArgumentBuilder.literal(s);}
    static final class Round {
        final Hunt hunt = new Hunt();
        Phase phase=Phase.LOBBY;
        int ticks, duration=25*60*20;
        int spawnWait;
        String startError;
        final Map<UUID, ArenaSetup.Point> spawnPoints = new HashMap<>();
        RoundRules rules = RoundRules.FREE;
        boolean practice;
        boolean draftTrial;
        ArenaSetup.Point testPoint;
        EditorSession testEditor, testInventory;
        MapLayout.Box practiceBounds;
        ServerPlayer practiceTarget;
        final Map<UUID, ServerPlayer> practiceTargets = new HashMap<>();
        final FacilitySystems facility = new FacilitySystems();
        final DeviceGame devices = new DeviceGame();
        final StandardObjectives objectives = new StandardObjectives();
        final Set<ItemEntity> looseDrops = new HashSet<>();
        final Map<UUID,Role> roles=new LinkedHashMap<>();
        final LobbyRoom room;
        ArenaInstance arena = ArenaInstance.BASE;
        OnlineHost onlineHost;
        WorldStats.SharedRound sharedRound;

        Round(LobbyRoom room) { this.room = room; }
        final Map<UUID, EditorSession> editors = new HashMap<>();
        final EnumSet<LobbyProtocol.Modifier> modifiers = EnumSet.noneOf(LobbyProtocol.Modifier.class);

        boolean knives() {
            return rules.infection() || rules.mode() == RoundRules.Mode.FREE && modifiers.contains(LobbyProtocol.Modifier.KNIVES);
        }
        final EnumMap<Role,String> forms=new EnumMap<>(Role.class);
        final Map<UUID,String> resolved=new HashMap<>();
        final Set<UUID> transformed=new HashSet<>(), eliminated=new HashSet<>(), escaped=new HashSet<>();
        final Set<UUID> abandoned = new HashSet<>();
        final Map<UUID, ReturnSeat> away = new HashMap<>();
        RoundReport report = new RoundReport();
        final Set<UUID> spectators = new HashSet<>();
        final Map<UUID, UUID> watching = new HashMap<>();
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
        final Set<Entity> shards = new HashSet<>();
        final Set<UUID> pendingReset=new HashSet<>();
        final Map<UUID,GameType> previousModes=new HashMap<>(), pendingModes=new HashMap<>();

    }
    static final class Vitals {
        final Ventilation vent = new Ventilation();
        final int maximum;
        final Stamina stamina;
        final Adrenaline adrenaline;
        final int pace;
        final CombatState combat;
        final Hunt.State hunt;
        final Set<GlobalPos> searchedCrates = new HashSet<>();
        final Set<UUID> searchedDrops = new HashSet<>();
        GlobalPos openingCrate;
        long openingCrateAt;
        final EnumMap<HunterAbility.Skill, Long> hunterCooldowns = new EnumMap<>(HunterAbility.Skill.class);
        long scentUntil;
        UUID absorbedSkin;
        UUID disguise;
        long hunterReadyAt;
        ArenaSetup.Point lastSafe;
        UUID pendingGrab;
        HunterLunge lunge;
        DoorPassage passage;
        int current;
        long nextHeal;
        long nextEnvironmentalHit;
        int camouflage;
        ServerPlayer grabbedPlayer;
        int grabTicks, grabDamage;
        boolean inVent;
        long leftVent;

        Vitals(int maximum, Role role, int pace) {
            this.pace = pace;
            adrenaline = new Adrenaline(pace);
            hunt = new Hunt.State(pace);
            this.maximum = maximum;
            this.current = maximum;
            stamina = new Stamina(role, pace);
            combat = new CombatState(role.protection());
            combat.cursed = role == Role.CURSED;
            if (combat.cursed) combat.unstable = 1;
            if (role == Role.MEDIC) combat.medic = new MedicState(pace);
            if (role == Role.MELODY) combat.melody = new MelodyState(pace);
        }

        void sync(ServerPlayer player) {
            HealthSync.send(player, current, maximum, combat.shield, combat.maxShield, combat.unstableCount(),
                    combat.temporaryHealth(player.m_9236_().m_46467_()) ? 1 : 0);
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
            if (r == Role.MIMIC) continue;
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

    public static boolean hideDeathMessage(ServerPlayer player) {
        var round = round(player);
        return round.phase != Phase.LOBBY && round.roles.containsKey(player.m_20148_());
    }

    public static boolean manualPickup(ServerPlayer player, ItemEntity item) {
        return inCombat(round(player)) || editing(player) || item.m_19880_().contains("LockdownPlayerDrop");
    }

    private static boolean restrictedHunter(ServerPlayer player) {
        Round round = round(player);
        Role role = round.roles.get(player.m_20148_());
        return round.phase != Phase.LOBBY && role != null && !role.canUseSurvivorItems();
    }

    static boolean canUseReader(ServerPlayer player) {
        return editing(player) || (activeVitals(player) != null && !restrictedHunter(player));
    }

    static boolean canSabotage(ServerPlayer player) {
        var round = round(player);
        var role = round.roles.get(player.m_20148_());
        return role != null && role.hunter && role != Role.MIMIC && activeVitals(player) != null && !abilitiesLocked(player)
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
        return role != null && role.canUseSurvivorItems() && activeVitals(player) != null && player.m_6084_()
                && !abilitiesLocked(player) && net.ltxprogrammer.changed.ability.GrabEntityAbility.getGrabberSafe(player).isEmpty();
    }

    static void evacuate(ServerPlayer player, ExitSite.Kind exit, String key) {
        var round = round(player);
        if (round.practice) {
            finish(player.m_20194_(), round, "Тренировка окончена.");
            return;
        }
        if (active(round, player.m_20148_())) RoundExtras.escaped(player, exit, key);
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
        round.report.task(player.m_20148_(), RoundPoints.Task.GENERATOR);
        work.keySet().forEach(id -> RoundExtras.task(server, round, id, RoundPoints.Task.GENERATOR));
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
        if (!(level instanceof ServerLevel server)) return false;
        var anchor = AccessControl.anchor(level.m_8055_(position), position);
        return anchor != null && (AccessControl.get(server).mode(arena(server, anchor).original(anchor)) != null
                || AccessControl.get(server).isLockedDoor(server, position));
    }

    public static boolean configuredDoor(ServerLevel level, BlockPos position) {
        var anchor = AccessControl.anchor(level.m_8055_(position), position);
        return anchor != null && AccessControl.get(level).mode(arena(level, anchor).original(anchor)) != null;
    }

    public static boolean publicKeypadDoor(net.minecraft.world.level.Level level, BlockPos position) {
        return level instanceof ServerLevel serverLevel && AccessControl.get(serverLevel).publicDoor(serverLevel, position);
    }

    public static boolean redstoneAutomatedDoor(ServerLevel level, BlockPos anchor) {
        return AccessControl.get(level).redstoneDoor(level, anchor);
    }

    public static boolean canTriggerRedstoneDoor(ServerLevel level, BlockPos anchor, ServerPlayer player) {
        var round = round(player);
        return round.arena == arena(level, anchor) && round.facility.doorPowered(anchor)
                && (!AccessControl.get(level).isLockedDoor(level, anchor) || AccessControl.get(level).unlocked(anchor));
    }

    public static boolean redstoneDoorPowered(ServerLevel level, BlockPos anchor) {
        return AccessControl.redstonePowered(level, anchor);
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
        return managed && !InteractiveLobby.inside(player) && !editing(player) && (round.phase == Phase.LOBBY || round.phase == Phase.COUNTDOWN
                || !round.roles.containsKey(player.m_20148_()) && !round.spectators.contains(player.m_20148_()));
    }

    static boolean canEdit(ServerPlayer player) {
        MinecraftServer server = player.m_20194_();
        return phase(server) == Phase.LOBBY && (admin(player.m_20203_()) || !server.m_6982_() && server.m_7779_(player.m_36316_()));
    }

    static boolean canManageLobby(ServerPlayer player) {
        return phase(player) == Phase.LOBBY && admin(player.m_20203_());
    }

    static void editorRequest(ServerPlayer player, int action) {
        if (action == 0 && canEdit(player)) edit(player.m_20203_(), true);
        if (action == 1 && editing(player)) edit(player.m_20203_(), false);
    }

    static void lobbyRequest(ServerPlayer player, LobbyProtocol.Request request) {
        var games = games(player.m_20194_());
        Round current = round(player);
        if (request.action() == LobbyProtocol.Action.PRACTICE) {
            practice(player, request.value());
            return;
        }
        if (request.action() == LobbyProtocol.Action.SAVE_MODE) {
            WorldStats.get(player.m_20194_()).choose(player, request.value());
            return;
        }
        if (request.action() == LobbyProtocol.Action.VISIBILITY) {
            var server = player.m_20194_();
            String visibility = request.message();
            if (current == games.common || current.phase != Phase.LOBBY || !current.room.host(player.m_20148_())
                    || !Set.of("", "invite", "public", "ranked").contains(visibility)) return;
            if (visibility.isEmpty()) {
                if (current.onlineHost != null) current.onlineHost.close(server);
                current.onlineHost = null;
            } else {
                if (server.m_6982_() || !server.m_7779_(player.m_36316_()) || !OnlineDirectory.configured()
                        || visibility.equals("ranked") && !current.room.rules().standard()
                        || current.onlineHost == null && !OnlineHost.listen(server)) {
                    sendLobby(player, false, "e4mc · Публикация недоступна для этого мира или режима.");
                    return;
                }
                if (current.onlineHost == null) current.onlineHost = new OnlineHost(roomId(player), visibility, true, player);
                else current.onlineHost.visibility(visibility);
            }
            current.room.sync(server, false);
            return;
        }
        if (request.action() == LobbyProtocol.Action.CREATE || request.action() == LobbyProtocol.Action.JOIN) {
            if (!WorldStats.get(player.m_20194_()).ready(player.m_20148_())) {
                sendLobby(player, false, "Дождитесь загрузки профиля.");
                return;
            }
            if (editing(player) || current != games.common || current.roles.containsKey(player.m_20148_())) return;
            if (request.action() == LobbyProtocol.Action.CREATE) {
                if (games.rooms.size() >= LobbyProtocol.CAPACITY) {
                    sendLobby(player, false, "Достигнут лимит комнат.");
                    return;
                }
                String[] options = request.message().split(":", 3);
                boolean publish = options.length == 3 && Set.of("public", "invite", "ranked").contains(options[1]);
                if (publish && (player.m_20194_().m_6982_() || !player.m_20194_().m_7779_(player.m_36316_())
                        || !OnlineDirectory.configured()
                        || options[1].equals("ranked") && !Set.of("standard", "plus", "infection").contains(options[0])
                        || !OnlineHost.listen(player.m_20194_()))) {
                    sendLobby(player, false, "e4mc · Не удалось открыть туннель. Проверьте настройки e4mc.");
                    return;
                }
                current = new Round(new LobbyRoom(games.common.room));
                current.forms.putAll(games.common.forms);
                int id = games.nextId++;
                games.rooms.put(id, current);
                if (publish) current.onlineHost = new OnlineHost(id, options[1], options[2].equals("1"), player);
                request = new LobbyProtocol.Request(request.action(), request.value(), options[0]);
            } else {
                current = games.rooms.get(request.value());
                if (current != null && current.onlineHost != null && !current.onlineHost.canJoin(player)) {
                    sendLobby(player, false, "Подключитесь через каталог или код приглашения.");
                    return;
                }
                if (current != null && inCombat(current) && current.room.exists()) {
                    if (current.onlineHost != null && !current.onlineHost.watchable()) return;
                    joinSpectator(player, current);
                    return;
                }
                if (current == null || current.phase != Phase.LOBBY || !current.room.exists()) {
                    sendLobby(player, false, "Комната закрыта или матч уже начался.");
                    return;
                }
            }
        }
        current.room.handle(player, request);
        games.prune();
    }

    private static void joinSpectator(ServerPlayer player, Round round) {
        UUID id = player.m_20148_();
        if (!player.m_6084_() || !round.room.addSpectator(player)) {
            sendLobby(player, false, "Нет свободного места для зрителя.");
            return;
        }
        enterSpectator(player, round, true);
        round.room.sync(player.m_20194_(), false);
    }

    private static void enterSpectator(ServerPlayer player, Round round, boolean open) {
        UUID id = player.m_20148_();
        round.spectators.add(id);
        round.returnPoints.put(id, ArenaSetup.Point.at(player));
        spectate(player, round, open);
        syncProfile(player, round);
    }

    static void cancelCountdown(ServerPlayer player) {
        Round round = round(player);
        if (round.phase != Phase.COUNTDOWN || !round.roles.containsKey(player.m_20148_())) return;
        finish(player.m_20194_(), round, "Запуск отменён: " + player.m_36316_().getName() + " снял готовность.");
    }

    static boolean canWatch(ServerPlayer player) {
        Round round = round(player);
        UUID id = player.m_20148_();
        return inCombat(round) && player.m_5833_()
                && (round.eliminated.contains(id) || round.escaped.contains(id) || round.spectators.contains(id));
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

    static LobbyProtocol.Team previewTeam(ServerPlayer player, LobbyProtocol.Team choice) {
        Round round = round(player);
        if (round.phase != Phase.COUNTDOWN || !round.room.contains(player.m_20148_())) return choice;
        Role role = round.roles.get(player.m_20148_());
        return role == null ? choice : role.hunter ? LobbyProtocol.Team.HUNTER : LobbyProtocol.Team.SURVIVOR;
    }

    static void watch(ServerPlayer spectator, String name) {
        if (!canWatch(spectator)) return;
        Round round = round(spectator);
        if (name.isEmpty()) {
            round.watching.remove(spectator.m_20148_());
            spectator.m_9213_(spectator);
            return;
        }
        for (ServerPlayer target : online(spectator.m_20194_())) {
            if (!target.m_36316_().getName().equals(name) || !target.m_6084_()
                    || !active(round, target.m_20148_())) continue;
            if (target.m_9236_() != spectator.m_9236_()) {
                spectator.m_8999_((ServerLevel) target.m_9236_(), target.m_20185_(), target.m_20186_(),
                        target.m_20189_(), target.m_146908_(), target.m_146909_());
            }
            spectator.m_9213_(target);
            round.watching.put(spectator.m_20148_(), target.m_20148_());
            return;
        }
        round.room.send(spectator, true, "Игрок выбыл. Выберите другого.");
    }

    private static void stopWatching(MinecraftServer server, Round round, UUID target) {
        round.watching.entrySet().removeIf(entry -> {
            if (!entry.getValue().equals(target)) return false;
            ServerPlayer viewer = find(server, entry.getKey());
            if (viewer != null && canWatch(viewer)) {
                viewer.m_9213_(viewer);
                round.room.send(viewer, true, "Игрок выбыл. Выберите другого.");
            }
            return true;
        });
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
            if (role.hunter && form(selectedForm(player, round, role)) == null) {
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
            MapEditor.clear(player);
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

        if (!WorldStats.get(player.m_20194_()).ready(player.m_20148_()) || role == Role.MIMIC
                || !WorldStats.get(player.m_20194_()).player(player.m_20148_()).unlocked(role))
            return reply(source, "Этот класс недоступен. Проверьте магазин и режим игры.", false);
        String form = null;
        if (role.hunter) {
            form = selectedForm(player, round, role);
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
    private static String selectedForm(ServerPlayer player, Round round, Role role) {
        var stats = WorldStats.get(player.m_20194_()).player(player.m_20148_());
        return HunterSkins.form(role, stats, round.forms.getOrDefault(role, role.defaultForm()));
    }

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

    static void testFromHere(ServerPlayer player, int value) {
        if (!MapEditor.allowed(player) || phase(player.m_20194_()) != Phase.LOBBY) return;
        var server = player.m_20194_();
        var editor = round(player).editors.remove(player.m_20148_());
        if (editor == null) return;
        var point = ArenaSetup.Point.at(player);
        var inventory = player.m_150109_();
        var stacks = new ArrayList<ItemStack>();
        for (int i = 0; i < inventory.m_6643_(); i++) stacks.add(inventory.m_8020_(i).m_41777_());
        var testInventory = new EditorSession(GameType.CREATIVE, point, stacks, inventory.f_35977_);
        editor.restore(player);
        player.m_143403_(editor.mode());
        MapEditor.suspend(player);
        startPractice(player, Role.values()[value], true, point, editor, testInventory);
    }

    private static void returnToEditor(ServerPlayer player, ArenaSetup.Point point, EditorSession editor, EditorSession tools) {
        var server = player.m_20194_();
        games(server).common.editors.put(player.m_20148_(), editor);
        player.m_143403_(GameType.CREATIVE);
        tools.restore(player);
        point.teleport(player);
        sendLobby(player, false, "");
        MapEditor.reopen(player);
    }

    static void draftTrial(ServerPlayer player, int value) {
        if (!MapEditor.allowed(player) || value < 0 || value >= Role.values().length) return;
        edit(player.m_20203_(), false);
        startPractice(player, Role.values()[value], true);
    }

    static void practice(ServerPlayer player, int value) {
        var server = player.m_20194_();
        var current = round(player);
        if (current.practice && value < 0) {
            var role = current.roles.get(player.m_20148_());
            boolean draft = current.draftTrial;
            finish(server, current, "");
            if (current.testEditor != null) return;
            if (value == -2 && role != null && player.m_6084_()) startPractice(player, role, draft);
            else {
                var layout = MapLayout.get(server.m_129783_());
                if (current.practiceBounds != null && !draft && layout.trainingReturn != null
                        && !InteractiveLobby.inside(player) && player.m_6084_()) layout.trainingReturn.teleport(player);
                sendLobby(player, true, "Тренировка окончена.");
            }
            return;
        }
        if (current.phase != Phase.LOBBY || editing(player) || value < 0 || value >= Role.values().length) return;
        startPractice(player, Role.values()[value], false);
    }

    private static void startPractice(ServerPlayer player, Role role, boolean draft) {
        startPractice(player, role, draft, null, null, null);
    }

    private static void startPractice(ServerPlayer player, Role role, boolean draft, ArenaSetup.Point test, EditorSession editor, EditorSession inventory) {
        var server = player.m_20194_();
        var current = round(player);
        var map = MapLayout.get(server.m_129783_());
        current.room.unready(player);
        var demo = new Round(new LobbyRoom());
        demo.practice = true;
        demo.draftTrial = draft;
        demo.practiceBounds = draft ? map.arena : map.training;
        demo.testPoint = test;
        demo.testEditor = editor;
        demo.testInventory = inventory;
        if (test != null) {
            demo.rules = RoundRules.STANDARD;
            var pos = test.block();
            if (demo.practiceBounds == null || !demo.practiceBounds.contains(pos)) {
                var level = server.m_129783_();
                demo.practiceBounds = MapLayout.Box.between(pos.m_7918_(-16, Math.max(-6, level.m_141937_() - pos.m_123342_()), -16),
                        pos.m_7918_(16, Math.min(7, level.m_151558_() - 1 - pos.m_123342_()), 16));
            }
        }
        if (demo.practiceBounds == null && current != games(server).common) {
            sendLobby(player, false, "Для отдельной тренировки настройте границы полигона.");
            return;
        }
        demo.roles.put(player.m_20148_(), role);
        games(server).rooms.put(games(server).nextId++, demo);
        if (start(player.m_20203_(), 10) == 0) {
            demo.roles.clear();
            games(server).prune();
            if (editor != null && !editing(player)) returnToEditor(player, test, editor, inventory);
            else sendLobby(player, false, "Для полигона нужна готовая арена.");
        } else {
            HealthSync.mapPanel(player, "CLOSE", -1);
            sendLobby(player, false, "");
        }
    }

    private static int startLegacy(CommandSourceStack source, int minutes) {
        if (round(source).room.exists()) return reply(source, "Раунд запускает ведущий через меню.", false);
        round(source).rules = RoundRules.FREE;
        return start(source, minutes);
    }
    private static int start(CommandSourceStack s,int minutes){
        MinecraftServer server=s.m_81377_();Round r=round(s);if(r.phase!=Phase.LOBBY)return reply(s,"Раунд уже запущен.",false);
        List<ServerPlayer> enrolled=new ArrayList<>();int survivors=0,hunters=0;for(ServerPlayer p:online(server)){Role role=r.roles.get(p.m_20148_());if(role!=null){enrolled.add(p);if(role.hunter)hunters++;else survivors++;}}
        if (r.onlineHost != null && !r.onlineHost.canStart(enrolled))
            return reply(s, "Матч недоступен. Проверьте ограничения сервиса и подтверждение состава.", false);
        var progress = WorldStats.get(server);
        for (ServerPlayer player : enrolled) {
            UUID id = player.m_20148_();
            if (!r.practice && (!progress.ready(id) || !progress.player(id).unlocked(r.roles.get(id))))
                return reply(s, "Проверьте доступность класса и загрузку профиля.", false);
        }
        if(!r.practice && (survivors<1||hunters<1))return reply(s,"Нужен минимум один выживший и один охотник онлайн.",false);
        r.resolved.clear();for(ServerPlayer p:enrolled){Role role=r.roles.get(p.m_20148_());if(!role.hunter)continue;String id=selectedForm(p,r,role);if(id==null||form(id)==null){r.resolved.clear();return reply(s,"Не найдена форма для "+role.label+". Настройте /lockdown form "+role.id()+" <ID Changed>.",false);}r.resolved.put(p.m_20148_(),id);}
        r.startError = null;
        if (!reserveArena(server, r)) return reply(s, "Не удалось создать копию арены. Проверьте границы и свободное место.", false);
        r.duration = minutes * RoundRules.MINUTE;
        r.objectives.reset(server.m_129783_());
        r.objectives.inspectArena(server.m_129783_(), r.arena, r.rules);
        if (!r.practice && !hasEscapeRoute(server, r, 0)) {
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
        return round.exits.hasRoute(server, round, elapsed, card, reagent);
    }

    private static boolean reserveArena(MinecraftServer server, Round round) {
        var occupied = new HashSet<Integer>();
        for (var other : games(server).all()) {
            if (other != round && other.phase != Phase.LOBBY) occupied.add(other.arena.slot());
        }
        int slot = round.practiceBounds == null ? 0 : 1;
        while (occupied.contains(slot)) slot++;
        if (slot == 0) return true;
        round.arena = round.practiceBounds == null ? ArenaInstance.copy(server.m_129783_(), slot)
                : ArenaInstance.copy(server.m_129783_(), slot, round.practiceBounds.limits());
        if (round.arena != null) return true;
        round.arena = ArenaInstance.BASE;
        return false;
    }

    private static void begin(MinecraftServer server, Round round) {
        if (round.room.exists() && !round.room.ready(round.roles.keySet())) {
            finish(server, round, "Запуск отменён: не все участники готовы.");
            return;
        }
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
        Map<ArenaSetup.Point, Integer> occupancy = new HashMap<>();
        var survivorSpawns = setup.shuffledSpawns(false);
        var hunterSpawns = setup.shuffledSpawns(true);
        var layout = MapLayout.get(server.m_129783_());
        if (round.rules.infection() && !layout.infection.isEmpty()) survivorSpawns = new ArrayList<>(layout.infection);
        else if (round.rules.infection() && setup.training() && setup.infectionSpawn() != null
                && round.roles.size() <= ArenaSetup.PLAYERS_PER_SPAWN) {
            survivorSpawns = List.of(setup.infectionSpawn());
        }
        for (var entry : round.roles.entrySet()) {
            UUID id = entry.getKey();
            ServerPlayer player = find(server, id);
            if (player == null || !player.m_6084_()) {
                finish(server, round, "Запуск отменён: участник отключился или ещё не возродился.");
                return;
            }
            Role role = entry.getValue();
            round.returnPoints.put(id, ArenaSetup.Point.at(player));
            if (!round.practice) InteractiveLobby.leave(player);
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
            boolean separateSpawn = role.hunter && role != Role.MIMIC;
            List<ArenaSetup.Point> points = separateSpawn ? hunterSpawns : survivorSpawns;
            if (round.testPoint != null) points = List.of(round.testPoint);
            else if (round.practice && !round.draftTrial && layout.trainingEntry != null) points = List.of(layout.trainingEntry);
            if (points.isEmpty()) {
                points = List.of(testMap ? TestArena.teamSpawn(player, separateSpawn) : ArenaSetup.Point.at(player));
            }
            points = points.stream().map(round.arena::at).toList();
            ArenaSetup.Point safe = ArenaSetup.chooseSpawn(points, occupancy, point ->
                    point.safeFor(player, candidate -> destinations.values().stream().noneMatch(candidate::overlaps)));
            if (safe == null) {
                String team = separateSpawn ? "охотников" : "выживших";
                finish(server, round, "Запуск отменён: нет свободного места для " + team
                        + ". Проверьте пол и добавьте спавны. На одну точку — до " + ArenaSetup.PLAYERS_PER_SPAWN + " игроков.");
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

    private static void spawnPracticeTarget(ServerPlayer player, Round round, Role role) {
        var level = (ServerLevel) player.m_9236_();
        var layout = MapLayout.get(level);
        var points = round.practiceBounds == null || round.draftTrial ? List.<ArenaSetup.Point>of() : layout.targets;
        if (points.isEmpty()) spawnTarget(player, round, role, null);
        else for (var point : points) spawnTarget(player, round, role, point);
        if (!round.draftTrial && !role.hunter) {
            for (var trap : layout.traps) round.hunt.trainingTrap(player, round.arena.at(trap));
        }
    }

    private static void spawnTarget(ServerPlayer player, Round round, Role role, ArenaSetup.Point configured) {
        var level = (ServerLevel) player.m_9236_();
        var profile = new com.mojang.authlib.GameProfile(UUID.randomUUID(), "Dummy" + round.practiceTargets.size());
        var target = new net.minecraftforge.common.util.FakePlayer(level, profile);
        var pos = player.m_20182_().m_82549_(player.m_20252_(1).m_82490_(3));
        if (configured == null && round.practiceBounds != null && !round.draftTrial) configured = MapLayout.get(level).dummy;
        var point = configured == null ? new ArenaSetup.Point(level.m_46472_().m_135782_(), pos.f_82479_, player.m_20186_(), pos.f_82481_,
                player.m_146908_() + 180, 0) : round.arena.at(configured);
        var spot = point.safeFor(target, p -> Math.hypot(p.x() - player.m_20185_(), p.z() - player.m_20189_()) >= 2);
        if (spot == null) return;
        Role dummyRole = role.hunter || role == Role.MEDIC ? Role.LAB_ASSISTANT : Role.HOPPER;
        target.m_7678_(spot.x(), spot.y(), spot.z(), spot.yaw(), 0);
        player.f_8906_.m_9829_(new net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket(
                net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER, target));
        if (!level.m_7967_(target)) return;
        round.practiceTargets.put(target.m_20148_(), target);
        if (round.practiceTarget == null) round.practiceTarget = target;
        round.roles.put(target.m_20148_(), dummyRole);
        var vitals = new Vitals(dummyRole.maxHealth(), dummyRole, 1);
        if (role == Role.MEDIC) vitals.current = 1;
        round.vitals.put(target.m_20148_(), vitals);
    }

    private static void launchRound(MinecraftServer server, Round round) {
        round.sharedRound = WorldStats.get(server).openSharedRound(round);
        if (round.onlineHost != null) round.onlineHost.launch(server, round);
        AccessControl.closeDoors(server, round.arena);
        FloorLootSpawns.reset(server, true, round.arena);
        var map = MapLayout.get(server.m_129783_());
        int generators = map.exitRules.values().stream().mapToInt(MapLayout.ExitRule::generators).max().orElse(0);
        round.generators.required(Math.max(round.rules.generators(), generators));
        round.generators.reset(server.m_129783_());
        round.exits.reset();
        if (round.rules.standard() && ArenaSetup.get(server).training()) {
            var reagent = TrainingMap.reagent(server.m_129783_(), round.arena);
            if (reagent != null) round.looseDrops.add(reagent);
        }
        round.phase = Phase.RUNNING;
        round.ticks = round.duration;
        round.facility.start(server.m_129783_(), round);
        round.room.resetReady();
        for (UUID id : round.room.spectators()) {
            ServerPlayer viewer = find(server, id);
            if (viewer != null && viewer.m_6084_()) enterSpectator(viewer, round, false);
        }
        for (var entry : round.roles.entrySet()) {
            ServerPlayer player = find(server, entry.getKey());
            int extraHealth = !entry.getValue().hunter && round.modifiers.contains(LobbyProtocol.Modifier.EXTRA_HEALTH) ? 1 : 0;
            Role role = entry.getValue();
            if (!round.practice && round.rules.standard()) WorldStats.get(server).operations(entry.getKey());
            round.report.register(entry.getKey(), player.m_36316_().getName(), role,
                    WorldStats.get(server).player(entry.getKey()).extras(), round.resolved.getOrDefault(entry.getKey(), ""));
            Vitals vitals = new Vitals(role.maxHealth() + extraHealth, role, round.rules.pace());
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
            // A server restart can leave the previous round's knife in the saved inventory.
            removeItem(player, RoundItems.KNIFE.get());
            if (!role.hunter && round.knives()) giveInfectionKnife(player);
            RoleTitle.show(player, role, false);
        }
        if (round.practice) {
            var entry = round.roles.entrySet().iterator().next();
            var player = find(server, entry.getKey());
            if (player != null) {
                spawnPracticeTarget(player, round, entry.getValue());
                sendLobby(player, false, "Полигон · без наград.");
            }
        }
        syncProfiles(server, round);
        round.room.sync(server, false);
    }

    private static void giveInfectionKnife(ServerPlayer player) {
        var knife = new ItemStack(RoundItems.KNIFE.get());
        if (storeRoundItem(player, knife)) return;
        var inventory = player.m_150109_();
        var previous = inventory.m_8020_(0);
        var level = (ServerLevel) player.m_9236_();
        var drop = new ItemEntity(level, player.m_20185_(), player.m_20186_() + 0.1, player.m_20189_(), previous);
        drop.m_20334_(0, 0, 0);
        drop.m_20049_("LockdownPlayerDrop");
        if (!level.m_7967_(drop)) return;
        inventory.m_6836_(0, knife);
        inventory.m_6596_();
        trackRoundDrop(player, drop);
    }

    private static void finish(MinecraftServer server, Round round, String reason) {
        if (round.phase == Phase.LOBBY) return;
        if (round.onlineHost != null) round.onlineHost.abort();
        if (!round.practiceTargets.isEmpty()) {
            releaseRoundGrabs(server, round);
            var ids = List.copyOf(round.practiceTargets.keySet());
            round.practiceTargets.values().forEach(Entity::m_146870_);
            round.practiceTargets.clear();
            round.practiceTarget = null;
            ids.forEach(round.roles::remove);
            ids.forEach(round.vitals::remove);
            for (var player : online(server)) if (round.roles.containsKey(player.m_20148_())) {
                player.f_8906_.m_9829_(new net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket(ids));
            }
        }
        round.roles.keySet().forEach(MimicSilence::clear);
        if (!reason.isEmpty()) broadcast(server, round, reason + " Эвакуировано: " + round.escaped.size() + ".");
        releaseRoundGrabs(server, round);
        round.puddles.values().forEach(LootPuddle::remove);
        round.puddles.clear();
        round.shards.forEach(Entity::m_146870_);
        round.shards.clear();
        closeSeats(server, round);
        for (var entry : round.vitals.entrySet()) {
            setCamouflage(server, entry.getKey(), entry.getValue(), 0);
            if (entry.getValue().disguise != null) syncDisguise(server, entry.getKey(), null);
            ServerPlayer player = find(server, entry.getKey());
            if (player != null) {
                entry.getValue().vent.clear(player);
                cancelLunge(player, entry.getValue());
                RoleTitle.clear(player);
                if (waiting(player, entry.getValue())) player.m_21195_(blindness());
                Stamina.clearEffects(player);
                CombatState.clear(player);
                clearRoundInventory(player);
                RoleTitle.clear(player);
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
        if (TestArena.get(server).ready() && round.practiceBounds == null) {
            for (ServerPlayer player : online(server)) {
                if (round.roles.containsKey(player.m_20148_()) || round.spectators.contains(player.m_20148_())) {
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
        round.facility.stop();
        round.exits.restoreDoors(server.m_129783_());
        round.arena.release(server.m_129783_());
        round.arena = ArenaInstance.BASE;
        for (ServerPlayer player : online(server)) {
            if (round.vitals.containsKey(player.m_20148_())) HealthSync.hide(player);
        }
        round.hunt.lighting.stop(server.m_129783_());
        round.hunt.clear();
        round.vitals.clear();
        round.checkWinAfterDeath = false;
        round.previousModes.clear();
        round.transformed.clear();
        round.resolved.clear();
        round.eliminated.clear();
        round.escaped.clear();
        round.abandoned.clear();
        round.report = new RoundReport();
        round.spectators.clear();
        round.watching.clear();
        round.cooldown.clear();
        round.phase = Phase.LOBBY;
        round.ticks = 0;
        var testPlayer = round.testEditor == null ? null : round.roles.keySet().stream().map(id -> find(server, id))
                .filter(p -> p != null && p.m_6084_()).findFirst().orElse(null);
        round.roles.clear();
        round.modifiers.clear();
        syncProfiles(server, round);
        round.room.sync(server, testPlayer == null, reason);
        if (testPlayer != null) returnToEditor(testPlayer, round.testPoint, round.testEditor, round.testInventory);
    }
    static boolean active(Round r,UUID id){return r.roles.containsKey(id)&&!r.eliminated.contains(id)&&!r.escaped.contains(id);}

    private static void checkWin(MinecraftServer server, Round round) {
        if (!inCombat(round) || round.practice) return;
        int survivors = 0;
        int hunters = 0;
        for (ServerPlayer player : actors(server, round)) {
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
        if (round.practice) {
            finish(server, round, "Тренировка окончена.");
            return;
        }
        round.hunt.lighting.stop(server.m_129783_());
        round.facility.stop();
        round.exits.restoreDoors(server.m_129783_());
        round.phase = Phase.WRAP_UP;
        for (var entry : round.vitals.entrySet()) {
            if (entry.getValue().combat.melody == null) continue;
            var player = find(server, entry.getKey());
            if (player != null) HealthSync.clearMelody(player);
        }
        round.roles.keySet().forEach(MimicSilence::clear);
        round.shards.forEach(Entity::m_146870_);
        round.shards.clear();
        round.devices.reset(server);
        round.exits.reset();
        var stats = WorldStats.get(server);
        round.roles.forEach((id, role) -> {
            var result = round.report.player(id);
            boolean won = role.hunter == huntersWon && !round.abandoned.contains(id);
            RoundExtras.finish(server, round, id, role, won);
            stats.recordRound(id, role.hunter, won,
                    result.kills, result.died, result.completed() + (result.escaped ? 1 : 0));
        });
        stats.finishSharedRound(round, huntersWon);
        if (round.onlineHost != null) round.onlineHost.finish(server, round, huntersWon);
        releaseRoundGrabs(server, round);
        round.ticks = RoundReport.END_TICKS;
        var summary = round.report.summary(round.rules.standard());
        for (ServerPlayer viewer : online(server)) {
            UUID id = viewer.m_20148_();
            Role role = round.roles.get(id);
            if (role == null && !round.spectators.contains(id)) continue;
            boolean won = role != null && role.hunter == huntersWon;
            String heading = huntersWon ? (won ? "Охота удалась" : "Победили образцы")
                    : (won ? "Побег удался" : "Победили выжившие");
            HealthSync.scene(viewer, new RoundReport.Scene(false, heading, summary, round.report.mvp(round.rules.standard())));
            RoleTitle.clear(viewer);
        }
        closeSeats(server, round);
        for (var entry : round.vitals.entrySet()) {
            setCamouflage(server, entry.getKey(), entry.getValue(), 0);
            ServerPlayer player = find(server, entry.getKey());
            if (player != null) {
                if (waiting(player, entry.getValue())) player.m_21195_(blindness());
                Stamina.clearEffects(player);
                CombatState.clear(player);
                removeBaton(player);
                HealthSync.stamina(player, HealthSync.StaminaHud.HIDDEN);
                entry.getValue().vent.clear(player);
                HealthSync.hunter(player, HealthSync.HunterHud.HIDDEN);
                cancelLunge(player, entry.getValue());
            }
        }
        syncProfiles(server, round);
        round.room.sync(server, false);
    }
    private static void spectate(ServerPlayer player, Round round, boolean open) {
        round.previousModes.putIfAbsent(player.m_20148_(), player.f_8941_.m_9290_());
        player.m_143403_(GameType.SPECTATOR);
        round.room.send(player, open, "");
    }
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
        round.report.player(id).escaped = true;
        stopWatching(server, round, id);
        if (exit != null) {
            award(server, id, RoundPoints.escape(exit, round.rules.standard(), round.duration, round.ticks), "Побег");
        }
        var escapedVitals = round.vitals.get(id);
        if (escapedVitals != null) setCamouflage(server, id, escapedVitals, 0);
        Stamina.clearEffects(target);
        CombatState.clear(target);
        removeBaton(target);
        HealthSync.hide(target);
        spectate(target, round, true);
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
        if (round.roles.get(id) == Role.MELODY) return toggleMelody(player) ? 1 : 0;
        if (round.roles.get(id).specialist()) return useClassSkill(player, 0) ? 1 : 0;
        if (round.roles.get(id) == Role.CURSED) return 0;
        if (round.devices.active(player) || round.generators.repairing(player) || round.vitals.get(id).passage != null) return 0;
        if (round.roles.get(id) == Role.MIMIC && (lunging(player)
                || net.ltxprogrammer.changed.ability.GrabEntityAbility.getGrabberSafe(player).isPresent())) return 0;
        if (abilitiesLocked(player)) {
            return reply(source, "Сначала отдышитесь.", false);
        }
        if (round.cooldown.getOrDefault(id, 0) > 0) {
            return reply(source, "Перезарядка: " + ((round.cooldown.get(id) + 19) / 20) + " сек.", false);
        }

        switch (round.roles.get(id)) {
            case MIMIC -> { return mimicAbsorb(player, round, round.vitals.get(id)) ? 1 : 0; }
            case LAB_ASSISTANT -> {
                var combat = round.vitals.get(id).combat;
                if (combat.injection != null) return 0;
                var hand = player.m_21205_().m_41720_() != RoundItems.STIMULANT.get()
                        && player.m_21206_().m_41720_() == RoundItems.STIMULANT.get()
                        ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                combat.injection = StimInjection.begin(player, hand, true, player.m_9236_().m_46467_());
                return 1;
            }
            case MEDIC -> { return toggleMedicSyringe(player) ? 1 : 0; }
            case GUARD -> {
                var combat = round.vitals.get(id).combat;
                if (combat.batonToken != null) return reply(source, "Дубинка уже активна.", false);
                int slot = availableHotbarSlot(player);
                if (slot < 0) return reply(source, "Освободите одно место на панели быстрого доступа.", false);
                combat.batonToken = UUID.randomUUID();
                combat.batonHits = 0;
                combat.contacts.clear();
                combat.batonSwingAt = 0;
                combat.batonUntil = player.m_9236_().m_46467_() + 1000 * round.rules.pace();
                var inventory = player.m_150109_();
                inventory.m_6836_(slot, RoundItems.baton(combat.batonToken));
                inventory.f_35977_ = slot;
                inventory.m_6596_();
                player.f_8906_.m_9829_(new ClientboundSetCarriedItemPacket(slot));
                tell(player, "Дубинка · " + 50 * round.rules.pace() + " с · 4 попадания");
                return 1;
            }
            default -> { return 0; }
        }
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
        int duration = 500 * round(player).rules.pace();
        combat.invertedUntil = now + duration;
        player.m_7292_(new MobEffectInstance(MobEffects.f_19604_,duration,0,false,false));
        tell(player, "Интоксикация · тошнота и обратное управление на " + duration / 20 + " с");
        return true;
    }

    static boolean toggleMedicSyringe(ServerPlayer player) {
        var vitals = activeVitals(player);
        if (vitals == null || vitals.combat.medic == null) return false;
        var medic = vitals.combat.medic;
        if (medic.drawn) {
            removeItem(player, RoundItems.MEDIC_SYRINGE.get());
            medic.drawn = false;
            return true;
        }

        long now = player.m_9236_().m_46467_();
        if (now < medic.syringeReady || abilitiesLocked(player)) return false;
        int slot = availableHotbarSlot(player);
        if (slot < 0) {
            tell(player, "Освободите одно место на панели быстрого доступа.");
            return false;
        }
        var inventory = player.m_150109_();
        inventory.m_6836_(slot, new ItemStack(RoundItems.MEDIC_SYRINGE.get()));
        inventory.f_35977_ = slot;
        inventory.m_6596_();
        player.f_8906_.m_9829_(new ClientboundSetCarriedItemPacket(slot));
        medic.drawn = true;
        return true;
    }

    static void activateMedicVeil(ServerPlayer player) {
        var vitals = activeVitals(player);
        if (vitals == null || vitals.combat.medic == null || abilitiesLocked(player)) return;
        var medic = vitals.combat.medic;
        if (medic.veilCharge > 0 || player.m_9236_().m_46467_() < medic.veilReady) return;
        medic.beginVeil(player);
        setCamouflage(player.m_20194_(), player.m_20148_(), vitals, 4);
    }

    static boolean startMedicInjection(ServerPlayer medic, ServerPlayer patient, InteractionHand hand) {
        var vitals = activeVitals(medic);
        if (vitals == null || vitals.combat.medic == null || !vitals.combat.medic.drawn
                || vitals.combat.injection != null || abilitiesLocked(medic)
                || medic.m_21120_(hand).m_41720_() != RoundItems.MEDIC_SYRINGE.get()) return false;
        var round = round(medic);
        long now = medic.m_9236_().m_46467_();
        if (now < vitals.combat.medic.syringeReady || round.devices.active(medic)
                || round.generators.repairing(medic) || !canTreat(round, medic, patient)) return false;
        vitals.combat.injection = StimInjection.beginMedical(medic, patient, hand, now);
        return true;
    }

    private static boolean canTreat(Round round, ServerPlayer medic, ServerPlayer patient) {
        if (patient == null || !patient.m_6084_() || patient.m_9236_() != medic.m_9236_()
                || round(patient) != round || !active(round, patient.m_20148_())
                || round.roles.get(patient.m_20148_()).hunter) return false;
        return medic == patient || medic.m_20270_(patient) <= 3.25 && medic.m_142582_(patient);
    }

    private static boolean completeTreatment(ServerPlayer medic, Round round, StimInjection injection,
                                             MedicState state, long now) {
        var patient = find(medic.m_20194_(), injection.recipient());
        if (!canTreat(round, medic, patient)) return false;
        var vitals = round.vitals.get(patient.m_20148_());
        boolean full = vitals.current == vitals.maximum;
        vitals.current = Math.min(vitals.maximum, vitals.current + 1);
        if (vitals.combat.cursed && !full) vitals.combat.unstable = 1;
        if (patient == medic) {
            vitals.combat.medicSpeedUntil = now + 30 * 20 * vitals.pace;
            if (full) vitals.combat.temporaryHealthUntil = Math.max(vitals.combat.temporaryHealthUntil, now + 30 * 20 * vitals.pace);
        } else if (ThreadLocalRandom.current().nextBoolean()) {
            vitals.combat.temporaryHealthUntil = Math.max(vitals.combat.temporaryHealthUntil, now + 40 * 20 * vitals.pace);
        }
        if (medic != patient && !full) RoundExtras.event(medic, "heal");
        vitals.sync(patient);
        state.drawn = false;
        state.syringeReady = now + MedicState.SYRINGE_COOLDOWN;
        return true;
    }

    static boolean startStimItem(ServerPlayer player, InteractionHand hand) {
        var vitals = activeVitals(player);
        if (vitals == null || vitals.combat.injection != null) return false;
        var round = round(player);
        if (abilitiesLocked(player) || round.devices.active(player) || round.generators.repairing(player)) return false;
        long now = player.m_9236_().m_46467_();
        var combat = vitals.combat;
        if (!stimItemReady(player, round, combat, now)) return false;
        combat.injection = StimInjection.begin(player, hand, false, now);
        return true;
    }

    private static void tickInjection(ServerPlayer player, Round round, CombatState combat, long now) {
        var injection = combat.injection;
        if (injection == null) return;
        if (!player.m_6084_() || !injection.stillHeld(player) || abilitiesLocked(player)
                || round.devices.active(player) || round.generators.repairing(player)) {
            combat.injection = null;
            HealthSync.stimAnimation(player, StimInjection.Animation.CANCEL, injection.hand());
            return;
        }
        if (now < injection.completesAt()) return;
        combat.injection = null;
        if (injection.recipient() != null) {
            if (!completeTreatment(player, round, injection, combat.medic, now)) {
                HealthSync.stimAnimation(player, StimInjection.Animation.CANCEL, injection.hand());
                return;
            }
        } else if (injection.ability()) {
            combat.mobilizedUntil = now + 800 * round.rules.pace();
            combat.intoxicatedUntil = combat.mobilizedUntil + 900 * round.rules.pace();
            startCooldown(round, player, 150);
            tell(player, "Мобилизирующий стимулятор · " + 40 * round.rules.pace() + " с");
        } else {
            if (!stimItemReady(player, round, combat, now)) {
                HealthSync.stimAnimation(player, StimInjection.Animation.CANCEL, injection.hand());
                return;
            }
            combat.itemStimUntil = now + (round.roles.get(player.m_20148_()) == Role.LAB_ASSISTANT ? 300 : 240) * round.rules.pace();
            tell(player, "Стимулятор · +10% скорости");
        }
        if (!injection.charge().m_41619_()) RoundItems.emptyStimulantInHand(player, injection.hand());
        HealthSync.stimAnimation(player, StimInjection.Animation.FINISH, injection.hand());
    }

    private static boolean stimItemReady(ServerPlayer player, Round round, CombatState combat, long now) {
        var role = round.roles.get(player.m_20148_());
        return (role == Role.LAB_ASSISTANT || role == Role.MIMIC)
                && !intoxicated(player, combat, now) && now >= combat.itemStimUntil;
    }

    static boolean validBaton(ServerPlayer player, ItemStack stack) {
        Vitals vitals = activeVitals(player);
        return vitals != null && player.m_9236_().m_46467_() < vitals.combat.batonUntil
                && RoundItems.matchesBaton(stack, vitals.combat.batonToken);
    }

    private static void removeBaton(ServerPlayer guard) {
        removeItem(guard, RoundItems.BATON.get());
    }

    static void removeItem(ServerPlayer player, net.minecraft.world.item.Item item) {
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
        baton.personalBoostUntil = baton.dutyUntil = now + 60 * attacker.pace;
        int stage = baton.contacts.merge(hunter.m_20148_(),1,Integer::sum);
        if (defender.current > 0) {
            var concussion = defender.combat;
            long targetTime = hunter.m_9236_().m_46467_();
            concussion.strikeLockedUntil = Math.max(concussion.strikeLockedUntil,targetTime + 25 * defender.pace);
            concussion.concussion = stage;
            concussion.concussionUntil = targetTime + (stage == 4 ? 200 : stage == 3 ? 100 : 25) * defender.pace;
            if (stage == 3) {
                concussion.crawl = false;
                concussion.blurredUntil = targetTime + 90 * defender.pace;
            } else if (stage == 4) {
                concussion.crawl = false;
                concussion.knockedOutUntil = targetTime + 200 * defender.pace;
                RoundExtras.event(guard, "knockout");
                defender.stamina.addFatigue(25);
                releaseGrab(hunter);
                cancelLunge(hunter, defender);
            }
            tell(hunter, stage == 4 ? "Нокаут" : "Контузия " + switch (stage) {
                case 1 -> "I"; case 2 -> "II"; default -> "III";
            });
        }
        if (++baton.batonHits == 4) {
            var level = (ServerLevel) hunter.m_9236_();
            level.m_8767_(net.minecraft.core.particles.ParticleTypes.f_123747_,
                    hunter.m_20185_(), hunter.m_20186_() + 1, hunter.m_20189_(), 1, 0, 0, 0, 0);
            endBaton(guard,round,baton,true);
        } else {
            RoundItems.setBatonHits(guard.m_21205_(), baton.batonHits);
            guard.m_150109_().m_6596_();
        }
    }


    private static void eliminate(ServerPlayer player, Round round, Entity killer, DamageSource source) {
        UUID id = player.m_20148_();
        if (round.eliminated.add(id)) {
            MimicSilence.clear(id);
            if (killer instanceof ChangedEntity form) killer = form.getUnderlyingPlayer();
            if (killer instanceof ServerPlayer attacker) {
                UUID attackerId = attacker.m_20148_();
                Role attacking = round.roles.get(attackerId);
                Role victim = round.roles.get(id);
                if (attacking != null && victim != null && attacking.hunter != victim.hunter) {
                    if (attacking.hunter && !round.report.hasKill()) RoundExtras.event(attacker, "first_kill");
                    award(player.m_20194_(), attackerId, RoundPoints.kill(attacking.hunter), "Убийство");
                }
            }
            UUID killerId = killer instanceof ServerPlayer attacker ? attacker.m_20148_() : null;
            HealthSync.scene(player, round.report.death(id, killerId, source.m_6157_(player), round.duration - round.ticks));
            stopWatching(player.m_20194_(), round, id);
            round.devices.interrupt(player);
            removeBaton(player);
            removeItem(player, RoundItems.MEDIC_SYRINGE.get());
            LootPuddle puddle = LootPuddle.create(player, killer);
            if (puddle != null) round.puddles.put(puddle.entityId(), puddle);
            Vitals vitals = round.vitals.get(id);
            if (vitals != null) {
                if (vitals.disguise != null) syncDisguise(player.m_20194_(), id, null);
                setCamouflage(player.m_20194_(), id, vitals, 0);
                vitals.vent.clear(player);
                cancelLunge(player, vitals);
            }
            releaseGrab(player);
            Stamina.clearEffects(player);
            CombatState.clear(player);
            round.checkWinAfterDeath = true;
            round.room.sync(player.m_20194_(), false);
        }
    }

    static void setCamouflage(MinecraftServer server, UUID id, Vitals vitals, int level) {
        if (vitals.camouflage == level) return;
        vitals.camouflage = level;
        for (ServerPlayer viewer : online(server)) HealthSync.camouflage(viewer, id, level);
    }

    private static void syncProfile(ServerPlayer player, Round round) {
        Role role = round.roles.get(player.m_20148_());
        boolean enabled = !editing(player) && (role != null || TestArena.get(player.m_20194_()).ready() || round.room.exists());
        String team = role == null ? "" : role.hunter ? "Образец" : "Выживший";
        String task = switch (round.phase) {
            case LOBBY -> role == null ? "Выберите класс в /lockdown." : "Подготовьтесь к началу раунда.";
            case COUNTDOWN -> "Дождитесь открытия сектора.";
            case RUNNING, FINAL -> role == null ? "Наблюдайте за раундом."
                    : role == Role.MIMIC ? "Постарайтесь скрытно убить каждого выжившего"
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

    static boolean useClassSkill(ServerPlayer player, int index) {
        Round round = round(player);
        Vitals v = activeVitals(player);
        Role role = round.roles.get(player.m_20148_());
        if (v == null || role == null || !role.specialist() || abilitiesLocked(player) || v.lunge != null
                || v.passage != null || round.devices.active(player) || v.vent.locked()
                || net.ltxprogrammer.changed.ability.GrabEntityAbility.getGrabberSafe(player).isPresent()) return false;
        if (role.hunter) {
            var grab = grab(player);
            if (strikeLocked(player) || grab != null && grab.grabbedEntity != null) return false;
        }
        return round.hunt.use(player, round, role, index, player.m_9236_().m_46467_());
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
        if (round.devices.active(hunter) || round.generators.repairing(hunter) || vitals.passage != null
                || skill == HunterAbility.Skill.STRIKE && strikeLocked(hunter)) return false;
        if (role == Role.POSSESSED && skill == HunterAbility.Skill.SCENT) return false;
        if (vitals.hunt.moving() || vitals.hunt.strikeAt > hunter.m_9236_().m_46467_()) return false;
        if (skill == HunterAbility.Skill.SHARD && role != Role.MIMIC) return false;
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
        if (skill == HunterAbility.Skill.STRIKE && role.specialist()) {
            if (!round.hunt.strike(hunter, round, role, now)) return false;
            syncHunter(hunter, round, vitals, now);
            return true;
        }
        if (skill == HunterAbility.Skill.SOFTEN) {
            vitals.vent.toggle(hunter, round.arena, now);
            syncHunter(hunter, round, vitals, now);
            return true;
        }
        if (skill == HunterAbility.Skill.PASSAGE) {
            vitals.passage = DoorPassage.start(hunter, now);
            if (vitals.passage == null) {
                hunter.m_5661_(text("Наведитесь на закрытую дверь в пределах 3 блоков."), true);
                return false;
            }
            hunter.m_5661_(text("Проникновение · 3 с"), true);
            return true;
        }
        if (skill == HunterAbility.Skill.SHARD && !throwShard(hunter, round, vitals)) return false;
        vitals.hunterCooldowns.put(skill, now + 20L * skill.cooldownSeconds);
        if (skill == HunterAbility.Skill.SCENT) {
            vitals.scentUntil = now + 15 * 20 * vitals.pace;
        } else if (skill != HunterAbility.Skill.SHARD) {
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
        return inCombat(round) && vitals != null && (vitals.lunge != null || vitals.hunt.moving()
                || player.m_9236_().m_46467_() < vitals.combat.rootUntil);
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
                    Role role = round.roles.get(id);
                    if (role.specialist()) round.hunt.hit(hunter, target, round, role, hunter.m_9236_().m_46467_());
                    else takeSegments(target, round, hunter.m_269291_().m_269075_(hunter), hunter, true, role == Role.MIMIC ? 2 : 1);
                    lunge.hit = true;
                } else {
                    lunge.grabTarget = target;
                }
            }
            if (lunge.finished()) {
                if (lunge.skill == HunterAbility.Skill.STRIKE) {
                    vitals.hunt.jumps = 0;
                    vitals.hunt.jumpUntil = 0;
                }
                if (lunge.grabTarget != null) lunge.hit = attachGrab(hunter, lunge.grabTarget, vitals);
                if (!lunge.hit) hunter.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 20 * vitals.pace, 0, false, false));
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

    static List<ServerPlayer> activeSurvivors(ServerPlayer hunter, Round round) {
        var players = actors(hunter.m_20194_(), round);
        players.addAll(round.practiceTargets.values());
        return players.stream()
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
                skillSeconds(vitals, HunterAbility.Skill.SCENT, now), skillSeconds(vitals, HunterAbility.Skill.PASSAGE, now),
                skillSeconds(vitals, HunterAbility.Skill.SHARD, now), closest, marked,
                vitals.vent.softened, vitals.vent.remaining(now), vitals.vent.cooldown(now)));
    }

    private static int skillSeconds(Vitals vitals, HunterAbility.Skill skill, long now) {
        return (int) (Math.max(0, vitals.hunterCooldowns.getOrDefault(skill, 0L) - now + 19) / 20);
    }

    private static boolean mimicAbsorb(ServerPlayer player, Round round, Vitals vitals) {
        var eye = player.m_20299_(1);
        var end = player.m_19907_(4, 1, false).m_82450_();
        LootPuddle victim = null;
        double distance = Double.POSITIVE_INFINITY;
        for (LootPuddle puddle : round.puddles.values()) {
            double at = puddle.targetDistance(player, eye, end);
            if (at < distance) {
                victim = puddle;
                distance = at;
            }
        }
        if (victim == null) {
            if (vitals.absorbedSkin == null) {
                tell(player, "Наведитесь на лужу в пределах 4 блоков.");
                return false;
            }
            vitals.disguise = vitals.disguise == null ? vitals.absorbedSkin : null;
            syncDisguise(player.m_20194_(), player.m_20148_(), vitals.disguise);
            tell(player, vitals.disguise == null ? "Маскировка снята." : "Внешность скопирована.");
            return true;
        }
        UUID skin = victim.absorb(player);
        if (skin == null) return false;
        round.puddles.remove(victim.entityId());
        vitals.absorbedSkin = skin;
        vitals.current = Math.min(vitals.maximum, vitals.current + 1);
        vitals.sync(player);
        tell(player, "Поглощено · нажмите навык класса ещё раз, чтобы принять внешность.");
        return true;
    }

    private static void syncDisguise(MinecraftServer server, UUID player, UUID appearance) {
        for (ServerPlayer observer : online(server)) HealthSync.disguise(observer, player, appearance);
    }

    private static boolean throwShard(ServerPlayer hunter, Round round, Vitals vitals) {
        if (vitals.combat.unstableCount() >= vitals.current) {
            tell(hunter, "Для броска нужно устойчивое деление ХП.");
            return false;
        }
        var level = (ServerLevel) hunter.m_9236_();
        var shard = new net.minecraft.world.entity.projectile.Snowball(level, hunter);
        shard.m_37446_(new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation("minecraft", "slime_ball"))));
        shard.m_37251_(hunter, hunter.m_146909_(), hunter.m_146908_(), 0, 1.55F, 0);
        if (!level.m_7967_(shard)) return false;
        round.shards.removeIf(Entity::m_213877_);
        round.shards.add(shard);
        vitals.combat.unstable++;
        vitals.sync(hunter);
        return true;
    }

    @SubscribeEvent
    public void shardImpact(net.minecraftforge.event.entity.ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof net.minecraft.world.entity.projectile.Snowball shard)
                || !(shard.m_19749_() instanceof ServerPlayer hunter)) return;
        Round round = round(hunter);
        if (!round.shards.remove(shard)) return;
        event.setImpactResult(net.minecraftforge.event.entity.ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE);
        shard.m_146870_();
        if (!inCombat(round) || !(event.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit)
                || !(hit.m_82443_() instanceof ServerPlayer victim) || blocked(hunter, victim)
                || !isHunterVersusSurvivor(round, hunter, victim)) return;
        applyContestedHit(victim, round, hunter);
        if (!victim.m_6084_()) return;
        victim.m_7292_(new MobEffectInstance(MobEffects.f_19597_, MimicSilence.SECONDS * 20, 0, false, false));
        MimicSilence.apply(victim.m_20148_());
        tell(victim, "Латексный ошмёток · голос отключён на 60 с.");
    }

    static boolean applyContestedHit(ServerPlayer target, Round round, ServerPlayer attacker) {
        Vitals vitals = round.vitals.get(target.m_20148_());
        if (vitals == null || vitals.current <= 0 || !active(round, target.m_20148_())) return false;
        if (target.m_9236_().m_46467_() < vitals.combat.lastChanceUntil) return false;
        if (vitals.combat.contested) {
            return takeSegments(target, round, attacker.m_269291_().m_269075_(attacker), attacker, false, 1, true);
        } else if (vitals.combat.unstableCount() < vitals.current) {
            vitals.combat.contested = true;
            vitals.sync(target);
            HitParticles.contested(target, attacker);
            RoundExtras.hit(attacker, target, round, false);
            return true;
        }
        return false;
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
        for (ServerPlayer hunter : actors(server, round)) {
            UUID id = hunter.m_20148_();
            Role role = round.roles.get(id);
            if (role == null || !role.hunter || !active(round, id)) continue;
            Vitals hunterVitals = round.vitals.get(id);
            GrabEntityAbilityInstance grab = grab(hunter);
            if (hunter.m_20161_() || abilitiesLocked(hunter) || grab == null
                    || !(grab.grabbedEntity instanceof ServerPlayer victim) || !isGrabPair(hunter, victim)) {
                releaseGrab(hunter);
                hunterVitals.grabbedPlayer = null;
                hunterVitals.grabTicks = hunterVitals.grabDamage = 0;
                continue;
            }
            if (hunterVitals.grabbedPlayer != victim) {
                hunterVitals.grabbedPlayer = victim;
                hunterVitals.grabTicks = hunterVitals.grabDamage = 0;
            }
            if (++hunterVitals.grabTicks < 5 * 20 * hunterVitals.pace) continue;

            hunterVitals.grabTicks = 0;
            if (round.vitals.get(victim.m_20148_()).current == 1) releaseGrab(hunter);
            int before = round.vitals.get(victim.m_20148_()).current;
            takeSegment(victim, round, hunter.m_269291_().m_269075_(hunter), hunter, false);
            hunterVitals.grabDamage += Math.max(0, before - round.vitals.get(victim.m_20148_()).current);
            if (hunterVitals.grabDamage == 2 && before > round.vitals.get(victim.m_20148_()).current) RoundExtras.event(hunter, "grab_two");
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
            vitals.nextEnvironmentalHit = now + 20 * vitals.pace;
        }
        if (attacker instanceof ServerPlayer hunter && isHunterVersusSurvivor(round, hunter, target)) return;
        if (attacker instanceof ServerPlayer player && attacksHunter(round, player, target)
                && (round.rules.infection() || source.m_7640_() != player || !holdsSword(player))) return;

        takeSegment(target, round, source, attacker, true);
    }

    private static boolean takeSegment(ServerPlayer target, Round round, DamageSource source, Entity attacker, boolean knockback) {
        return takeSegments(target, round, source, attacker, knockback, 1);
    }

    static boolean takeSegments(ServerPlayer target, Round round, DamageSource source, Entity attacker,
                                        boolean knockback, int damage) {
        return takeSegments(target, round, source, attacker, knockback, damage, false);
    }

    static boolean takeSegments(ServerPlayer target, Round round, DamageSource source, Entity attacker,
                                        boolean knockback, int damage, boolean consumeContested) {
        Vitals vitals = round.vitals.get(target.m_20148_());
        if (vitals == null || vitals.current <= 0 || !active(round, target.m_20148_())) return false;
        Role role = round.roles.get(target.m_20148_());
        long now = target.m_9236_().m_46467_();
        boolean playerHit = attacker != null && attacker != target;
        var combat = vitals.combat;
        if (now < combat.lastChanceUntil || !consumeContested && playerHit && now < combat.invulnerableUntil) return false;
        if (combat.cursed) Hunt.cursed(target, vitals, round.roles.entrySet().stream()
                .noneMatch(entry -> !entry.getValue().hunter && !entry.getKey().equals(target.m_20148_())
                        && active(round, entry.getKey())));
        Role attacking = attacker instanceof ServerPlayer player ? round.roles.get(player.m_20148_()) : null;
        if (knockback && !role.hunter && attacking != null && attacking.hunter && vitals.adrenaline.resists(now)) {
            target.m_5661_(text("Адреналин помог избежать потери ХП"), true);
            return false;
        }
        if (playerHit) {
            double window = (role == Role.GUARD ? CombatConfig.GUARD_WINDOW : CombatConfig.HIT_WINDOW).get();
            combat.invulnerableUntil = now + CombatConfig.ticks(window) * vitals.pace;
        }
        round.generators.interrupt(target);
        round.devices.interrupt(target);
        int protectionBefore = combat.shield;
        int healthBefore = vitals.current + (combat.temporaryHealth(now) ? 1 : 0);
        int before = healthBefore + protectionBefore;
        if (!consumeContested && combat.shield > 0) {
            combat.shield--;
        } else {
            if (!consumeContested && combat.temporaryHealth(now)) {
                combat.temporaryHealthUntil = 0;
                damage--;
            }
            if (damage > 0) {
                vitals.current = Math.max(0, vitals.current - damage);
                int selfMarksLost = combat.contested ? damage - 1 : damage;
                combat.contested = false;
                if (playerHit || combat.cursed) combat.unstable = Math.max(0, combat.unstable - selfMarksLost);
                combat.unstable = Math.min(combat.unstable, vitals.current);
                if (role.hunter) vitals.nextHeal = now + 60 * 20 * vitals.pace;
            }
        }
        int healthLost = healthBefore - vitals.current - (combat.temporaryHealth(now) ? 1 : 0);
        if (healthLost > 0) HitParticles.health(target, attacker, healthLost);
        else if (combat.shield < protectionBefore) HitParticles.armor(target, attacker);
        Hunt.protect(vitals, now);
        int lost = before - vitals.current - combat.shield - (combat.temporaryHealth(now) ? 1 : 0);
        if (lost > 0 && !role.hunter) {
            if (attacker instanceof ServerPlayer hunter) RoundExtras.hit(hunter, target, round, healthLost > 0);
            if (attacking != null && attacking.hunter) round.report.damage(attacker.m_20148_(), lost);
            notifyMedics(target, round, now);
        }
        vitals.sync(target);
        if (!role.hunter && vitals.current > 0 && now >= combat.lastChanceUntil) {
            combat.escapeUntil = now + (combat.melody != null ? 60 : CombatConfig.ticks(CombatConfig.ESCAPE_SECONDS.get())) * vitals.pace;
        }
        if (knockback && attacker instanceof ServerPlayer player && attacksHunter(round, player, target)) {
            Vitals attackerVitals = round.vitals.get(player.m_20148_());
            if (attackerVitals != null) {
                attackerVitals.stamina.penalize(player, attackerVitals.adrenaline.strength(now));
                player.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 3 * 20 * vitals.pace, 0, false, false));
            }
        }

        var level = (ServerLevel) target.m_9236_();
        level.m_269196_(target, source);
        if (vitals.current == 0 && round.practiceTargets.containsKey(target.m_20148_())) {
            vitals.current = vitals.maximum;
            return true;
        }
        if (vitals.current == 0) {
            eliminate(target, round, attacker, source);
            target.m_21231_().m_289194_(source, target.m_21223_());
            target.m_21153_(0);
            target.m_6667_(source);
        } else if (knockback && attacker != null && attacker != target) {
            target.m_147240_(0.4, attacker.m_20185_() - target.m_20185_(), attacker.m_20189_() - target.m_20189_());
            target.f_19811_ = true;
        }
        return true;
    }

    static Vitals activeVitals(ServerPlayer player) {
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
        if (vitals == null || round(player).roles.get(player.m_20148_()).hunter || devices(player).active(player) || round(player).generators.repairing(player)
                || movementLocked(player) || lunging(player)
                || forcedCrouch(player) || net.ltxprogrammer.changed.ability.GrabEntityAbility.getGrabberSafe(player).isPresent()) return;
        if (vitals.combat.crawl && DuctCrawl.occupiedDuct(player) != null) return;
        vitals.combat.crawl = !vitals.combat.crawl;
        if (vitals.combat.crawl) player.m_6858_(false);
    }

    public static boolean softened(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && vitals.vent.softened;
    }

    public static boolean ventLocked(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && vitals.vent.locked();
    }

    public static BlockPos ventCamera(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals == null ? null : vitals.vent.camera();
    }

    static void ventAction(ServerPlayer player, int action) {
        var vitals = activeVitals(player);
        if (vitals == null || !vitals.vent.locked()) return;
        vitals.vent.choose(player, action);
        syncHunter(player, round(player), vitals, player.m_9236_().m_46467_());
    }

    public static boolean survivorVentCrawl(ServerPlayer player) {
        var role = round(player).roles.get(player.m_20148_());
        return role != null && !role.hunter && player.m_6084_() && crawling(player);
    }

    public static boolean crawling(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && vitals.combat.crawl;
    }

    public static boolean forcedCrouch(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && vitals.combat.crouched(player.m_9236_().m_46467_());
    }

    public static boolean knockedOut(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && vitals.combat.knockedOut(player.m_9236_().m_46467_());
    }

    public static boolean movementLocked(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && (vitals.vent.locked() || waiting(player, vitals)
                || vitals.combat.knockedOut(player.m_9236_().m_46467_()));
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

    static boolean strikeLocked(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && player.m_9236_().m_46467_() < vitals.combat.strikeLockedUntil;
    }

    public static boolean sprintLocked(ServerPlayer player) {
        var stamina = activeStamina(player);
        return stamina != null && (player.m_9236_().m_46467_() < activeVitals(player).combat.runBlockedUntil || stamina.locked() || RoundStatus.stunned(player) || lunging(player)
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
        if (!stamina.jump(player, now, vitals.adrenaline.strength(now))) return false;
        if (round(player).roles.get(player.m_20148_()) == Role.HOPPER) vitals.hunt.jump(now);
        return true;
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
        for (ServerPlayer player : actors(server, round)) {
            UUID id = player.m_20148_();
            Vitals vitals = round.vitals.get(id);
            if (vitals == null || !active(round, id)) continue;

            long now = player.m_9236_().m_46467_();
            var combat = vitals.combat;
            tickInjection(player, round, combat, now);
            if (combat.temporaryHealthUntil != 0 && combat.temporaryHealthUntil <= now) {
                combat.temporaryHealthUntil = 0;
                vitals.sync(player);
            }
            if (combat.medic != null) tickMedic(player, round, vitals, now);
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
            if (hunter) Stamina.equalizeHunterBaseSpeed(player);
            if (combat.crouched(now) || combat.crawl) player.m_6858_(false);
            vitals.stamina.update(player, vitals.adrenaline.strength(now), now < combat.mobilizedUntil,
                    combat.knockedOut(now), (1 + combat.aura.recovery) * (combat.circuit ? 1.2 : 1)
                            * (combat.medic != null && now < combat.medic.reactionUntil ? 1.2 : 1),
                    round.roles.get(id) == Role.HOPPER && vitals.hunt.jumps > 0);
            if (combat.batonToken != null && now >= combat.batonUntil) endBaton(player,round,combat,false);
            boolean nearDuty = !hunter && receivesDuty(player,round,now);
            List<UUID> teammates = combat.batonToken == null ? List.of() : online(server).stream()
                    .filter(other -> other != player && other.m_9236_() == player.m_9236_()
                            && active(round,other.m_20148_()) && !round.roles.get(other.m_20148_()).hunter)
                    .limit(LobbyProtocol.CAPACITY).map(ServerPlayer::m_20148_).toList();
            combat.update(player,now,nearDuty,teammates);
            if (!hunter) {
                DuctCrawl.openHatchAhead(player, (ServerLevel) player.m_9236_());
                var nearbyHunter = hunterInDuct(player, round, server);
                if (vitals.vent.pressureHit(nearbyHunter != null, now, vitals.pace)) {
                    applyContestedHit(player, round, nearbyHunter);
                }
                continue;
            }
            boolean venting = vitals.vent.locked();
            vitals.vent.tick(player, now);
            boolean inVent = Ventilation.inside(player);
            if (vitals.inVent && !inVent) vitals.leftVent = now;
            vitals.inVent = inVent;
            if (venting && !vitals.vent.locked()) syncHunter(player, round, vitals, now);
            boolean passing = vitals.passage != null;
            updatePassage(player, vitals, now);
            if (round.ticks % 20 == 0 || vitals.scentUntil == now || passing && vitals.passage == null) {
                syncHunter(player, round, vitals, now);
            }
            if (vitals.current < vitals.maximum && now >= vitals.nextHeal) {
                vitals.current++;
                vitals.nextHeal = now + 60 * 20 * vitals.pace;
                vitals.sync(player);
            }
        }
    }

    private static int rhythmAllowance(ServerPlayer player) {
        return Math.min(9, Math.max(0, Math.round(player.f_8943_ / 100f) * 3));
    }

    static boolean melodyPlaying(ServerPlayer player) {
        var vitals = activeVitals(player);
        return vitals != null && vitals.combat.melody != null && vitals.combat.melody.playing;
    }

    private static boolean toggleMelody(ServerPlayer player) {
        var vitals = activeVitals(player);
        if (vitals == null || vitals.combat.melody == null) return false;
        var song = vitals.combat.melody;
        long now = player.m_9236_().m_46467_();
        if (now < song.ready) return false;
        if (song.playing) {
            song.stop(now);
        } else {
            var round = round(player);
            if (abilitiesLocked(player) || round.devices.active(player) || round.generators.repairing(player)) return false;
            song.begin(now, ThreadLocalRandom.current().nextInt());
        }
        HealthSync.melodyAudio(player, song.playing, song.track);
        syncMelody(player, round(player), song, now);
        return true;
    }

    static void selectMelody(ServerPlayer player, int option, String radius) {
        var vitals = activeVitals(player);
        if (vitals == null || vitals.combat.melody == null || vitals.combat.melody.playing) return;
        var song = vitals.combat.melody;
        var tracks = MelodyState.Track.values();
        var difficulty = MelodyState.Difficulty.values();
        if (option < 0 || option >= tracks.length * difficulty.length) return;
        try {
            song.speedRadius = Math.max(10, Math.min(40, Integer.parseInt(radius)));
        } catch (NumberFormatException ignored) {
            return;
        }
        song.track = tracks[option / difficulty.length];
        song.difficulty = difficulty[option % difficulty.length];
        syncMelody(player, round(player), song, player.m_9236_().m_46467_());
    }

    static void melodyHit(ServerPlayer player, int button, String pattern) {
        if (button < 0 || button > 1 || !melodyPlaying(player)) return;
        var round = round(player);
        var song = round.vitals.get(player.m_20148_()).combat.melody;
        if (!Integer.toString(song.seed).equals(pattern)) return;
        long now = player.m_9236_().m_46467_();
        int combo = song.combo;
        song.hit(button, song.elapsed(now) - rhythmAllowance(player));
        if (combo == 19 && song.combo == 20 && song.difficulty == MelodyState.Difficulty.HARD) RoundExtras.event(player, "rhythm");
        syncMelody(player, round, song, now);
    }

    private static void tickMelodies(MinecraftServer server, Round round) {
        var players = online(server).stream()
                .filter(p -> p.m_6084_() && active(round, p.m_20148_()) && round.vitals.containsKey(p.m_20148_()))
                .toList();
        for (var player : players) round.vitals.get(player.m_20148_()).combat.aura.clearEffects();

        for (var player : players) {
            var song = round.vitals.get(player.m_20148_()).combat.melody;
            if (song == null) continue;
            long now = player.m_9236_().m_46467_();
            if (song.playing) {
                song.expire(song.elapsed(now) - rhythmAllowance(player));
                double strength = song.strength();
                if (strength > 0) {
                    double radius = song.track.radius(song.speedRadius, song.difficulty);
                    for (var nearby : players) {
                        if (nearby.m_9236_() == player.m_9236_() && player.m_20270_(nearby) <= radius) {
                            var id = nearby.m_20148_();
                            round.vitals.get(id).combat.aura.apply(song.track, round.roles.get(id).hunter, strength);
                        }
                    }
                }
            }
            if (round.ticks % 4 == 0 || song.revision != song.sent.revision()) syncMelody(player, round, song, now);
        }

        for (var player : players) {
            var id = player.m_20148_();
            var combat = round.vitals.get(id).combat;
            var medic = combat.medic;
            long now = player.m_9236_().m_46467_();
            if (round.cooldown.getOrDefault(id, 0) <= 0
                    && (medic == null || medic.syringeReady <= now && medic.veilReady <= now)) {
                combat.aura.credit = 0;
                continue;
            }
            int extra = combat.aura.extraCooldownTicks();
            if (extra <= 0) continue;
            round.cooldown.computeIfPresent(id, (ignored, remaining) -> Math.max(0, remaining - extra));
            if (medic != null) {
                if (medic.syringeReady > now) medic.syringeReady = Math.max(now, medic.syringeReady - extra);
                if (medic.veilReady > now) medic.veilReady = Math.max(now, medic.veilReady - extra);
            }
        }
    }

    private static void syncMelody(ServerPlayer player, Round round, MelodyState song, long now) {
        var pursuers = round.vitals.get(player.m_20148_()).adrenaline.pursuers(now);
        int hunters = 0;
        int closest = -1;
        for (var hunter : online(player.m_20194_())) {
            var id = hunter.m_20148_();
            if (hunter.m_9236_() != player.m_9236_() || !hunter.m_6084_()
                    || !isHunterVersusSurvivor(round, hunter, player) || !active(round, id)) continue;
            float distance = hunter.m_20270_(player);
            if (distance > 32) continue;
            if (!pursuers.contains(id)) continue;
            hunters++;
            int meters = Math.round(distance);
            if (closest < 0 || meters < closest) closest = meters;
        }
        var hud = new MelodyState.Hud(song.playing, song.track, song.difficulty, song.speedRadius,
                CombatState.seconds(song.ready, now), song.seed, song.playing ? song.elapsed(now) : 0,
                song.next, song.combo, song.feedback, song.revision, hunters, closest);
        if (!hud.equals(song.sent)) {
            song.sent = hud;
            HealthSync.melody(player, hud);
        }
    }

    @SubscribeEvent
    public void melodyOnTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer source
                && melodyPlaying(source) && round(viewer) == round(source)) {
            HealthSync.melodyAudio(viewer, source, round(source).vitals.get(source.m_20148_()).combat.melody.track);
        }
    }

    private static void notifyMedics(ServerPlayer patient, Round round, long now) {
        for (var medic : online(patient.m_20194_())) {
            if (medic == patient || medic.m_9236_() != patient.m_9236_() || !medic.m_6084_()
                    || round.roles.get(medic.m_20148_()) != Role.MEDIC || !active(round, medic.m_20148_())
                    || medic.m_20270_(patient) > 50) continue;
            var vitals = round.vitals.get(medic.m_20148_());
            if (vitals != null) vitals.combat.medic.react(now);
        }
    }

    private static void tickMedic(ServerPlayer player, Round round, Vitals vitals, long now) {
        var medic = vitals.combat.medic;
        if (medic.veilCharge > 0) {
            int hunters = 0;
            for (var other : online(player.m_20194_())) {
                if (other.m_9236_() == player.m_9236_() && other.m_6084_() && player.m_20270_(other) <= 20
                        && isHunterVersusSurvivor(round, other, player) && active(round, other.m_20148_())) hunters++;
            }
            setCamouflage(player.m_20194_(), player.m_20148_(), vitals, medic.tickVeil(player, now, hunters));
        }

        List<UUID> wounded = medic.sent.wounded();
        UUID most = medic.sent.mostWounded();
        if (round.ticks % 5 == 0) {
            wounded = new ArrayList<>();
            most = null;
            double worst = 0;
            for (var ally : online(player.m_20194_())) {
                var id = ally.m_20148_();
                var role = round.roles.get(id);
                if (ally == player || ally.m_9236_() != player.m_9236_() || !ally.m_6084_() || role == null
                        || role.hunter || !active(round, id) || player.m_20270_(ally) > 85) continue;
                var wound = round.vitals.get(id);
                double injury = 1 - (double) wound.current / wound.maximum;
                if (injury <= 0) continue;
                wounded.add(id);
                if (injury > worst) {
                    worst = injury;
                    most = id;
                }
            }
        }
        var hud = new MedicState.Hud(medic.drawn, CombatState.seconds(medic.syringeReady, now),
                CombatState.seconds(medic.veilReady, now), (int) Math.ceil(medic.veilCharge),
                CombatState.seconds(medic.reactionUntil, now), List.copyOf(wounded), most);
        if (!hud.equals(medic.sent)) {
            medic.sent = hud;
            HealthSync.medic(player, hud);
        }
    }

    private static ServerPlayer hunterInDuct(ServerPlayer survivor, Round round, MinecraftServer server) {
        if (!survivorVentCrawl(survivor)) return null;
        var origin = DuctCrawl.occupiedDuct(survivor);
        if (origin == null) return null;
        var level = (ServerLevel) survivor.m_9236_();
        var ducts = VentNetwork.nearbyDucts(level, origin, 3);
        ServerPlayer closest = null;
        int closestDistance = 4;
        for (var hunter : actors(server, round)) {
            if (hunter.m_9236_() != level || !isHunterVersusSurvivor(round, hunter, survivor)
                    || !active(round, hunter.m_20148_()) || !hunter.m_6084_()) continue;
            int distance = ducts.getOrDefault(hunter.m_20183_(), 4);
            if (distance >= closestDistance || !Ventilation.inside(hunter)) continue;
            closest = hunter;
            closestDistance = distance;
        }
        return closest;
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
            Role role = round.roles.get(id);
            if (role == Role.MIMIC) continue;
            if (role.hunter) {
                hunters.add(player);
                if (round.vitals.get(id).camouflage != 0) concealed.add(id);
            } else {
                survivors.add(player);
            }
        }
        for (ServerPlayer survivor : survivors) {
            UUID id = survivor.m_20148_();
            long now = survivor.m_9236_().m_46467_();
            var noticed = round.vitals.get(id).adrenaline.observe(survivor, hunters, concealed, now);
            for (UUID hunter : noticed) {
                if (round.roles.get(hunter) == Role.POSSESSED)
                    round.vitals.get(hunter).hunt.startBloodChase(id, now);
            }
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

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void restrictHeldItems(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer player && restrictedHunter(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void restrictIntoxicatedItems(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Vitals vitals = activeVitals(player);
        if (vitals == null) return;
        if (restrictedHunter(player)) {
            event.setCanceled(true);
            return;
        }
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
        if (restrictedHunter(player)) return;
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
        var round = round(player);
        round.report.task(id, task);
        RoundExtras.task(player.m_20194_(), round, id, task);
        award(player.m_20194_(), id, task.points, task.label);
    }

    private static void award(MinecraftServer server, UUID id, int points, String label) {
        var round = games(server).of(id);
        if (round.practice) return;
        points = round.rules.reward(points);
        if (points <= 0) return;
        round.report.award(id, points);
        WorldStats.get(server).addPoints(id, points);
        ServerPlayer player = find(server, id);
        if (player != null) {
            HealthSync.points(player, points, label);
            sendLobby(player, false, "");
        }
    }

    static double labCardBonus(ServerPlayer player, int elapsedTicks) {
        return round(player).roles.get(player.m_20148_()) == Role.LAB_ASSISTANT
                ? cardChance(true, elapsedTicks / round(player).rules.pace()) * 100 : 0;
    }

    static boolean storeRoundItem(ServerPlayer player, ItemStack stack) {
        if (restrictedHunter(player) || RoundItems.isKnife(stack) && !round(player).knives()) return false;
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
        double roll = ThreadLocalRandom.current().nextDouble();
        if (role == null || !role.canUseSurvivorItems() || roll >=
                cardChance(role == Role.LAB_ASSISTANT, (round.duration-round.ticks) / round.rules.pace())) return;
        AccessZone[] zones = AccessZone.values();
        AccessZone zone = zones[ThreadLocalRandom.current().nextInt(zones.length)];
        int slot = availableHotbarSlot(player);
        if (slot < 0) return;
        player.m_150109_().m_6836_(slot, RoundItems.accessCard(zone));
        player.m_150109_().m_6596_();
        if (role == Role.LAB_ASSISTANT && roll >= cardChance(false, 0)) RoundExtras.event(player, "lab_card");
        tell(player, "Найдена карта: " + zone.label + ".");
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        B01Map.atmosphere(server.m_129783_());
        Intercom.tick(server);
        if (server.m_129921_() % 20 == 0) {
            WorldStats.get(server).retry();
            for (var player : online(server)) InteractiveLobby.keepInside(player);
        }
        var games = games(server);
        for (Round round : games.all()) {
            tickRound(server, round);
            if (round.onlineHost != null && server.m_129921_() % 10 == 0) round.onlineHost.tick(server, round);
        }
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
        if (inCombat(round)) tickSeats(server, round);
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
        if (elapsed == RoleTitle.TASK_AT) {
            round.roles.forEach((id, role) -> {
                ServerPlayer player = find(server, id);
                if (player != null && active(round, id)) RoleTitle.show(player, role, true);
            });
        }
        if (!round.practice && elapsed % 20 == 0 && !hasEscapeRoute(server, round, elapsed)) {
            conclude(server, round, round.escaped.isEmpty(), "Все пути эвакуации закрыты. ");
            return;
        }
        round.facility.tick(elapsed);
        round.devices.tick(server);
        for (ServerPlayer player : online(server)) {
            if (waiting(player, round.vitals.get(player.m_20148_()))) {
                player.m_20334_(0, 0, 0);
                player.m_6858_(false);
            }
        }
        round.hunt.tick(server, round);
        round.generators.tick(server.m_129783_());
        updateLunges(server, round);
        tickMelodies(server, round);
        updatePhysicalState(server, round);
        updateGrabs(server, round);
        int finalTicks = Math.min(120 * 20 * round.rules.pace(), Math.max(20, round.duration / 4));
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
            if (inCombat(round) && active(round, player.m_20148_())) {
                eliminate(player, round, event.getSource().m_7639_(), event.getSource());
            }
        }
    }
    private static void closeSeats(MinecraftServer server, Round round) {
        var games = games(server);
        long until = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(10);
        var returning = new HashSet<>(round.away.keySet());
        returning.addAll(round.abandoned);
        for (UUID id : returning) if (server.m_6846_().m_11259_(id) == null)
            games.finishedReturns.put(id, new FinishedReturn(round, until));
        for (var seat : round.away.values()) {
            seat.remove(server);
            round.room.remove(seat.body);
        }
        round.away.clear();
    }

    private static void tickSeats(MinecraftServer server, Round round) {
        for (var entry : List.copyOf(round.away.entrySet())) {
            UUID id = entry.getKey();
            var seat = entry.getValue();
            if (seat.expired()) {
                expireSeat(server, round, id, seat);
            } else if (active(round, id)) {
                if (seat.spawn(server, round) && round.transformed.contains(id)) {
                    String form = round.resolved.get(id);
                    if (form != null) transform(seat.body, form);
                }
                seat.tickEffects();
            } else {
                seat.remove(server);
            }
        }
    }

    private static void expireSeat(MinecraftServer server, Round round, UUID id, ReturnSeat seat) {
        round.away.remove(id);
        if (active(round, id)) {
            returnKeys(seat.body, round);
            round.abandoned.add(id);
            round.eliminated.add(id);
            round.checkWinAfterDeath = true;
        }
        seat.remove(server);
        round.room.remove(seat.body);
    }

    private static void reserve(ServerPlayer player, Round round) {
        UUID id = player.m_20148_();
        var vitals = round.vitals.get(id);
        round.devices.interrupt(player);
        round.generators.interrupt(player);
        stopWatching(player.m_20194_(), round, id);
        round.watching.remove(id);
        round.room.forgetChatRate(player);
        LobbyVoice.leave(player, round.room);
        Intercom.clear(player);
        AccessControl.clearSelection(player);
        if (vitals != null) {
            releaseGrab(player);
            cancelLunge(player, vitals);
            vitals.passage = null;
            vitals.openingCrate = null;
        }
        var seat = new ReturnSeat(player);
        round.away.put(id, seat);
        clearRoundInventory(player);
        if (round.transformed.contains(id)) reset(player);
        Stamina.clearEffects(player);
        CombatState.clear(player);
        player.m_21219_();
        var origin = round.returnPoints.get(id);
        if (origin != null && player.m_6084_()) origin.teleport(player);
        var mode = round.previousModes.get(id);
        if (mode != null) player.m_143403_(mode);
        round.room.sync(player.m_20194_(), false);
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.m_20194_();
        WorldStats.get(server).disconnect(player.m_20148_());
        Round round = round(player);
        UUID id = player.m_20148_();
        if (inCombat(round) && !round.practice && round.roles.containsKey(id) && !round.abandoned.contains(id) && round.room.contains(id)) {
            reserve(player, round);
            return;
        }
        var vitals = round.vitals.get(id);
        if (vitals != null) {
            vitals.vent.clear(player);
            setCamouflage(server, id, vitals, 0);
            Stamina.clearEffects(player);
            CombatState.clear(player);
            if (inCombat(round) && active(round, id)) returnKeys(player, round);
            clearRoundInventory(player);
        }
        round.devices.interrupt(player);
        round.lobbyOnRespawn.remove(id);
        round.spectators.remove(id);
        round.watching.remove(id);
        stopWatching(server, round, id);
        AccessControl.clearSelection(player);
        Intercom.clear(player);
        round.room.forgetChatRate(player);
        MapEditor.clear(player);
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
        if (round.practice && round.roles.containsKey(id)) {
            finish(server, round, "");
        } else if (round.phase == Phase.LOBBY) {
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
                spectate(player, round, false);
            } else if (round.lobbyOnRespawn.remove(id)) {
                TestArena.lobby(player);
            } else {
                ArenaSetup.Point origin = round.returnOnRespawn.remove(id);
                if (origin != null) origin.teleport(player);
            }
        }
    }
    private static boolean resume(ServerPlayer player, Round round) {
        UUID id = player.m_20148_();
        var seat = round.away.get(id);
        if (seat != null && seat.expired()) {
            expireSeat(player.m_20194_(), round, id, seat);
            seat = null;
        }
        if (seat == null) {
            if (!round.abandoned.contains(id)) return false;
            joinSpectator(player, round);
            return true;
        }
        round.away.remove(id);
        seat.remove(player.m_20194_(), false);
        LobbyVoice.join(player, round.room);
        if (!active(round, id)) {
            spectate(player, round, true);
        } else {
            if (round.transformed.contains(id)) transform(player, round.resolved.get(id));
            seat.restore(player);
            var vitals = round.vitals.get(id);
            vitals.sync(player);
            vitals.stamina.sync(player, vitals.adrenaline.strength(player.m_9236_().m_46467_()));
            if (round.roles.get(id).hunter) syncHunter(player, round, vitals, player.m_9236_().m_46467_());
        }
        syncProfile(player, round);
        round.room.sync(player.m_20194_(), false);
        return true;
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ArenaLights.sync(player);
        WorldStats.get(player.m_20194_()).connect(player);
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
            if (setup.training()) {
                // A fresh void world can place the host below the lobby before the first login event.
                player.m_20334_(0, 0, 0);
                player.f_19789_ = 0;
                if (player.m_21223_() <= 0) {
                    player.f_20919_ = 0;
                    player.m_21153_(player.m_21233_());
                }
            }
            setup.lobby().teleport(player);
        } else if (TestArena.get(player.m_20194_()).ready()) {
            player.m_143403_(GameType.ADVENTURE);
            TestArena.lobby(player);
        }
        if (inCombat(round) && resume(player, round)) return;
        var finished = games(player.m_20194_()).finishedReturns.remove(id);
        if (finished != null && System.nanoTime() < finished.until() && finished.round().phase == Phase.LOBBY
                && finished.round().room.exists() && round.phase == Phase.LOBBY && !round.room.contains(id)) {
            finished.round().room.handle(player, new LobbyProtocol.Request(LobbyProtocol.Action.JOIN, 0, ""));
            var destination = round(player);
            destination.room.send(player, true, "Раунд завершён.");
            return;
        }
        if (round.phase != Phase.LOBBY && round.eliminated.contains(id)) spectate(player, round, true);
        HealthSync.hide(player);
        syncProfile(player, round);
        for (var entry : round.vitals.entrySet()) {
            if (entry.getValue().camouflage != 0) HealthSync.camouflage(player, entry.getKey(), entry.getValue().camouflage);
            if (entry.getValue().disguise != null) HealthSync.disguise(player, entry.getKey(), entry.getValue().disguise);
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
        FacilityWiring.get(level).recover(level);
        var mapped = MapLayout.get(level);
        InteractiveLobby.restoreNpcs(level, mapped);
        InteractiveLobby.refresh(level, mapped.interactions.keySet());
        arena.installTrainingExits(level);
        arena.installStandardTraining(level);
        arena.installInfectionTraining(level);
        ArenaSetup.get(event.getServer()).removeLegacyStations(event.getServer().m_129783_());
        AccessControl.initialize(event.getServer());
        arena.installB01ServiceLift(level);
        VentNetwork.install(level);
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
        if (event.getHand() == InteractionHand.MAIN_HAND && (MapEditor.block(player, event.getPos(), false)
                || InteractiveLobby.block(player, event.getPos()))) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (event.getHand() == InteractionHand.MAIN_HAND && editing(player)
                && event.getItemStack().m_41720_() == RoundItems.READER.get()) {
            String result = MapEditor.tool(player, level, () -> AccessControl.get(level).placeOrLink(player, level, event.getPos(), event.getHitVec().m_82434_()));
            player.m_5661_(text(result), true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (event.getHand() == InteractionHand.MAIN_HAND && editing(player) && MapTools.isTool(event.getItemStack())) {
            String message = MapEditor.tool(player, level, () -> MapTools.use(player, level, event.getHitVec()));
            if (message != null) player.m_5661_(text(message), true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        var facility = round(player).facility;
        if (!editing(player) && event.getHand() == InteractionHand.MAIN_HAND && facility.use(player, event.getPos())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (event.getHand() == InteractionHand.MAIN_HAND && Ventilation.enter(player, level, event.getPos())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (restrictedHunter(player)) {
            event.setUseItem(net.minecraftforge.eventbus.api.Event.Result.DENY);
            var state = level.m_8055_(event.getPos());
            if (level.m_7702_(event.getPos()) instanceof net.minecraft.world.Container
                    || state.m_60713_(AccessControl.READER.get())
                    && !AccessControl.get(level).publicReader(arena(player), event.getPos())
                    || state.m_60713_(Intercom.MICROPHONE.get()) || state.m_60713_(Intercom.SPEAKER.get())) {
                event.setCanceled(true);
                return;
            }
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
        boolean publicReader = state.m_60713_(AccessControl.READER.get()) && access.publicReader(arena(player), event.getPos());
        if (state.m_60713_(AccessControl.READER.get())
                && (publicReader || player.m_20161_() && AccessControl.isCard(event.getItemStack()))) {
            event.setCancellationResult(state.m_60734_().m_6227_(state, level, event.getPos(), player,
                    event.getHand(), event.getHitVec()));
            event.setCanceled(true);
            return;
        }
        var door = AccessControl.anchor(state, event.getPos());
        if (!editing(player) && door != null && !facility.doorPowered(door)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            if (event.getHand() == InteractionHand.MAIN_HAND) tell(player, "Электродверь недоступна.");
            return;
        }
        if (!editing(player) && door != null
                && access.mode(arena(level, door).original(door)) != null) {
            var mode = access.mode(arena(level, door).original(door));
            if (event.getHand() == InteractionHand.MAIN_HAND && mode == AccessControl.DoorMode.MANUAL) {
                var openable = (net.ltxprogrammer.changed.block.entity.OpenableDoor)state.m_60734_();
                AccessControl.setDoor(level, door, !openable.isOpen(state, level, event.getPos()));
            } else if (event.getHand() == InteractionHand.MAIN_HAND && mode == AccessControl.DoorMode.CARD) {
                tell(player, "Откройте дверь через кейпад.");
            }
            event.setCancellationResult(InteractionResult.SUCCESS);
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
            if (event.getHand() == InteractionHand.MAIN_HAND) {
                boolean publicDoor = access.publicDoor(level, event.getPos());
                String hint = publicDoor ? "Нажмите ПКМ по кейпаду." : "Откройте дверь картой через считыватель.";
                if (access.unlocked(door)) hint = "Дверь разблокирована.";
                tell(player, hint);
            }
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void mapLeftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START
                && event.getEntity() instanceof ServerPlayer player && MapEditor.block(player, event.getPos(), true)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void mapEntityClick(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)) return;
        if (MapEditor.entity(player, event.getTarget()) || InteractiveLobby.entity(player, event.getTarget())) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void blockMelodyInteractions(PlayerInteractEvent event) {
        if (event instanceof PlayerInteractEvent.EntityInteract interaction && interaction.getEntity() instanceof ServerPlayer helper
                && interaction.getTarget() instanceof ServerPlayer victim && Hunt.rescue(helper, victim)) {
            interaction.setCancellationResult(InteractionResult.SUCCESS);
            interaction.setCanceled(true);
            return;
        }
        if (event.isCancelable() && event.getEntity() instanceof ServerPlayer player && (melodyPlaying(player)
                || activeVitals(player) != null && activeVitals(player).hunt.disarming)) {
            event.setCanceled(true);
        }
    }

    private static boolean blocked(ServerPlayer a,ServerPlayer b){Round r=round(a);if(r!=round(b))return true;if(r.phase==Phase.LOBBY)return r.room.exists() || TestArena.get(a.m_20194_()).ready();UUID x=a.m_20148_(),y=b.m_20148_();if(!r.roles.containsKey(x)&&!r.roles.containsKey(y))return false;if(r.phase==Phase.COUNTDOWN||!active(r,x)||!active(r,y))return true;return r.roles.get(x).hunter==r.roles.get(y).hunter;}
    @SubscribeEvent
    public void attack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer attacker)) return;
        if (melodyPlaying(attacker)) {
            event.setCanceled(true);
            return;
        }
        var held = attacker.m_21205_();
        if (held.m_41720_() == RoundItems.MEDIC_SYRINGE.get()) {
            event.setCanceled(true);
            if (event.getTarget() instanceof ServerPlayer patient) {
                startMedicInjection(attacker, patient, InteractionHand.MAIN_HAND);
            }
            return;
        }
        if (!(event.getTarget() instanceof ServerPlayer target)) return;
        Round round = round(attacker);
        if (restrictedHunter(attacker) && !held.m_41619_()) {
            event.setCanceled(true);
            return;
        }
        if (RoundItems.isKnife(held)) {
            event.setCanceled(true);
            if (round.knives() && inCombat(round) && !blocked(attacker, target)
                    && attacksHunter(round, attacker, target) && !abilitiesLocked(attacker)
                    && takeSegment(target, round, attacker.m_269291_().m_269075_(attacker), attacker, true)) {
                RoundItems.spendKnifeHit(held);
                attacker.m_150109_().m_6596_();
                if (held.m_41619_()) tell(attacker, "Нож сломался.");
            }
            return;
        }
        if (RoundItems.isBaton(held)) {
            event.setCanceled(true);
            if (!blocked(attacker,target)) batonAttack(attacker,target,round);
            return;
        }
        if (blocked(attacker, target) || (inCombat(round) && (isHunterVersusSurvivor(round, attacker, target)
                || (attacksHunter(round, attacker, target) && (round.rules.infection() || !holdsSword(attacker)))))) {
            event.setCanceled(true);
        }
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void restrictEntityItems(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getEntity() instanceof ServerPlayer player && restrictedHunter(player)
                && (event.getTarget() instanceof ItemEntity || !event.getItemStack().m_41619_())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void openLoot(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (restrictedHunter(player) && (event.getTarget() instanceof ItemEntity || !event.getItemStack().m_41619_())) {
            event.setCanceled(true);
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (event.getTarget() instanceof FloorLoot loot && editing(player) && MapTools.isTool(player.m_21205_())) {
            var tool = MapTools.selected(player.m_21205_());
            if (MapEditor.floorItem(player, loot.m_20183_())) {
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
                return;
            }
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
        if (event.getTarget() instanceof ItemEntity loot && (loot instanceof FloorLoot || manualPickup(player, loot))) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            Vitals vitals = activeVitals(player);
            if (!loot.m_6084_() || loot.m_32063_() || player.m_5833_()) return;
            if (vitals == null && (lobbyLocked(player) || inCombat(round(player)))) return;
            ItemStack stack = loot.m_32055_();
            if (stack.m_41619_()) return;
            ItemStack picked = stack.m_41777_();
            if (vitals == null) player.m_150109_().m_36054_(stack);
            else storeRoundItem(player, stack);
            if (picked.m_41613_() == stack.m_41613_()) {
                tell(player, vitals == null ? "Освободите место в инвентаре." : "Освободите место на панели.");
                return;
            }
            if (stack.m_41619_()) loot.m_146870_();
            else loot.m_32045_(stack.m_41777_());
            var zone = RoundItems.accessZone(picked);
            if (zone != null && vitals != null) round(player).report.player(player.m_20148_()).activity.add("card:" + zone.name());
            checkPickupBonus(player, loot, picked, vitals);
            tell(player, "Подобрано · " + picked.m_41786_().getString());
            return;
        }
        Round round = round(player);
        LootPuddle puddle = round.puddles.get(event.getTarget().m_19879_());
        if (puddle == null) return;
        puddle.open(player);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    static boolean canLootPuddle(ServerPlayer player, LootPuddle puddle) {
        if (activeVitals(player) == null) return false;
        Round round = round(player);
        return !round.roles.get(player.m_20148_()).hunter && round.puddles.get(puddle.entityId()) == puddle;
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
            if (round.onlineHost != null) round.onlineHost.close(server);
            finish(server, round, "Сервер остановлен.");
            for (var id : round.transformed) {
                var player = find(server, id);
                if (player != null) reset(player);
            }
        }
        MapEditor.stop(server.m_129783_());
        OnlineHost.stop(server);
        LobbyVoice.stop(server);
        Intercom.stop(server);
        GAMES.remove(server);
    }
}
