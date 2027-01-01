package lockdown;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.common.util.FakePlayer;

public final class HealthSync {
    static final String VERSION = "71";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("lockdown", "round_health"), () -> VERSION, VERSION::equals, VERSION::equals);

    static LobbyProtocol.State lobby = LobbyProtocol.State.EMPTY;
    static int openLobby;

    private static Hunt.Hud clientHunt = Hunt.Hud.EMPTY;
    static Hunt.Hud clientHunt() { return clientHunt; }
    static void lighting(ServerPlayer player, ArenaLights.Change change) { send(player, change); }
    public static boolean rage() { return clientHunt.rage(); }
    static void hunt(ServerPlayer player, Hunt.Hud hud) { send(player, hud); }
    static void traps(ServerPlayer player, TrapView view) { send(player, view); }
    static void bloodTrail(ServerPlayer player, BloodTrail trail) { send(player, trail); }

    private static GeneratorHud clientGenerator = GeneratorHud.EMPTY;
    private static DeviceGame.Hud clientDevice = DeviceGame.Hud.EMPTY;
    private static HudHealth clientHealth = HudHealth.HIDDEN;
    private static Profile clientProfile = Profile.EMPTY;
    private static List<ExitStatus> clientExits = List.of();
    private static StaminaHud clientStamina = StaminaHud.HIDDEN;
    private static HunterHud clientHunter = HunterHud.HIDDEN;
    private static CombatHud clientCombat = CombatHud.EMPTY;
    private static MedicState.Hud clientMedic = MedicState.Hud.EMPTY;
    private static LungeMotion clientLunge = LungeMotion.STOPPED;
    private static String pointNotice = "";
    private static long pointsUntil;
    private static int moveTicks;
    private static int lastMoveTick;
    private static final Map<UUID, UUID> DISGUISES = new HashMap<>();
    private static final Map<UUID, Integer> CAMOUFLAGE = new HashMap<>();

    private HealthSync() {}

    static void register() {
        clientPacket(34, EditorPacket.class, (packet, buffer) -> buffer.m_130079_(packet.state()),
                buffer -> new EditorPacket(buffer.m_130260_()), packet -> MapEditorScreen.receive(packet.state()));
        clientPacket(35, MapPanel.class, (packet, buffer) -> {
            buffer.m_130070_(packet.page());
            buffer.m_130130_(packet.role());
        }, buffer -> new MapPanel(buffer.m_130136_(20), buffer.m_130242_()), packet -> InteractiveClassScreen.open(packet.page(), packet.role()));
        clientPacket(31, FacilitySystems.Hud.class, FacilitySystems.Hud::write, FacilitySystems.Hud::read, FacilityDisplay::update);
        clientPacket(32, FacilitySystems.Menu.class, FacilitySystems.Menu::write, FacilitySystems.Menu::read, FacilityDisplay::menu);
        clientPacket(33, FacilityAnnouncement.class, (packet, buffer) -> buffer.m_130070_(packet.text()),
                buffer -> new FacilityAnnouncement(buffer.m_130136_(160)), packet -> FacilityDisplay.announcement(packet.text()));
        clientPacket(30, MatchTicket.class, MatchTicket::write, MatchTicket::read, MatchReturn::received);
        clientPacket(28, ProgressSync.Update.class, ProgressSync.Update::write, ProgressSync.Update::read, PlayerProgress::receive);
        CHANNEL.registerMessage(29, ProgressSync.Reply.class, ProgressSync.Reply::write,
                ProgressSync.Reply::read, (packet, supplier) -> {
                    var context = supplier.get();
                    context.enqueueWork(() -> {
                        if (context.getSender() != null) packet.accept(context.getSender());
                    });
                    context.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        clientPacket(22, MelodyState.Hud.class, MelodyState.Hud::write, MelodyState.Hud::read, MelodyClient::receive);
        clientPacket(27, TrapView.class, TrapView::write, TrapView::read, TrapRenderer::receive);
        clientPacket(26, BloodTrail.class, BloodTrail::write, BloodTrail::read, BloodTrailRenderer::receive);
        clientPacket(25, ArenaLights.Change.class, ArenaLights.Change::write, ArenaLights.Change::read, ArenaLightVisual::receive);
        clientPacket(24, Hunt.Hud.class, Hunt.Hud::write, Hunt.Hud::read, hud -> clientHunt = hud);
        clientPacket(23, MelodyState.Audio.class, MelodyState.Audio::write, MelodyState.Audio::read, MelodyAudio::receive);
        clientPacket(21, MedicState.Hud.class, MedicState.Hud::write, MedicState.Hud::read, hud -> clientMedic = hud);
        clientPacket(20, StimInjection.Scene.class, StimInjection.Scene::write, StimInjection.Scene::read, StimVisuals::scene);
        clientPacket(19, RoundReport.Scene.class, RoundReport.Scene::write, RoundReport.Scene::read, RoundCinematic::show);
        clientPacket(3, LobbyProtocol.State.class, LobbyProtocol.State::write, LobbyProtocol.State::read, state -> {
            lobby = state;
            if (state.open()) openLobby++;
        });
        CHANNEL.registerMessage(4, LobbyProtocol.Request.class, LobbyProtocol.Request::write,
                LobbyProtocol.Request::read, (packet, supplier) -> {
                    var context = supplier.get();
                    context.enqueueWork(() -> {
                        if (context.getSender() != null) Lockdown.lobbyRequest(context.getSender(), packet);
                    });
                    context.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(9, GeneratorInput.class, (packet, buffer) -> {
                    buffer.m_130130_(packet.action);
                    buffer.m_130130_(packet.check);
                    buffer.m_130130_(packet.step);
                }, buffer -> new GeneratorInput(buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_()), (packet, supplier) -> {
                    var context = supplier.get();
                    context.enqueueWork(() -> {
                        if (context.getSender() != null) Lockdown.generatorInput(context.getSender(), packet.action, packet.check, packet.step);
                    });
                    context.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        clientPacket(17, Ventilation.Menu.class, Ventilation.Menu::write, Ventilation.Menu::read, VentScreen::open);
        clientPacket(18, Ventilation.Transition.class, (state, buffer) -> buffer.writeBoolean(state.travelling()),
                buffer -> new Ventilation.Transition(buffer.readBoolean()), state -> VentTransition.setTravelling(state.travelling()));
        clientPacket(14, PointAward.class, (award, buffer) -> {
            buffer.m_130130_(award.amount);
            buffer.m_130070_(award.label);
        }, buffer -> new PointAward(buffer.m_130242_(), buffer.m_130136_(64)), award -> {
            pointNotice = award.label + " · +" + RoundPoints.format(award.amount);
            pointsUntil = System.nanoTime() + 4_000_000_000L;
        });
        clientPacket(15, ExitList.class, ExitList::write, ExitList::read, packet -> clientExits = packet.exits);
        clientPacket(13, DeviceGame.Hud.class, DeviceGame.Hud::write, DeviceGame.Hud::read, hud -> {
            clientDevice = hud;
            DeviceDisplay.update(hud);
        });
        clientPacket(10, GeneratorHud.class, GeneratorHud::write, GeneratorHud::read, hud -> clientGenerator = hud);
        clientPacket(0, HudHealth.class, HudHealth::write, HudHealth::read, health -> clientHealth = health);
        clientPacket(7, LungeMotion.class, LungeMotion::write, LungeMotion::read, HealthSync::setClientLunge);
        clientPacket(6, HunterHud.class, HunterHud::write, HunterHud::read, hud -> clientHunter = hud);
        clientPacket(5, StaminaHud.class, StaminaHud::write, StaminaHud::read, stamina -> clientStamina = stamina);
        clientPacket(8, CombatHud.class, CombatHud::write, CombatHud::read, hud -> clientCombat = hud);
        clientPacket(1, Profile.class, Profile::write, Profile::read, profile -> clientProfile = profile);
        clientPacket(16, Disguise.class, Disguise::write, Disguise::read, disguise -> {
            if (disguise.skin == null) DISGUISES.remove(disguise.player);
            else DISGUISES.put(disguise.player, disguise.skin);
        });
        clientPacket(2, Camouflage.class, Camouflage::write, Camouflage::read, camouflage -> {
            if (camouflage.level == 0) CAMOUFLAGE.remove(camouflage.player);
            else CAMOUFLAGE.put(camouflage.player, camouflage.level);
        });
    }

    private static <T> void clientPacket(int id, Class<T> type, BiConsumer<T, FriendlyByteBuf> encoder,
            Function<FriendlyByteBuf, T> decoder, Consumer<T> apply) {
        CHANNEL.registerMessage(id, type, encoder, decoder, (packet, contextSupplier) -> {
            var context = contextSupplier.get();
            context.enqueueWork(() -> apply.accept(packet));
            context.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    private static void send(ServerPlayer player, Object message) {
        if (player instanceof FakePlayer) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private record EditorPacket(net.minecraft.nbt.CompoundTag state) {}
    private record MapPanel(String page, int role) {}

    static void mapEditor(ServerPlayer player, net.minecraft.nbt.CompoundTag state) { send(player, new EditorPacket(state)); }
    static void mapPanel(ServerPlayer player, String page, int role) { send(player, new MapPanel(page, role)); }

    private record FacilityAnnouncement(String text) {}

    static void facilityHud(ServerPlayer player, FacilitySystems.Hud hud) { send(player, hud); }
    static void facilityMenu(ServerPlayer player, FacilitySystems.Menu menu) { send(player, menu); }
    static void facilityAnnouncement(ServerPlayer player, String text) { send(player, new FacilityAnnouncement(text)); }

    static void stimAnimation(ServerPlayer player, StimInjection.Animation animation, net.minecraft.world.InteractionHand hand) {
        stimAnimation(player, animation, hand, false, false);
    }

    static void stimAnimation(ServerPlayer player, StimInjection.Animation animation, net.minecraft.world.InteractionHand hand,
                              boolean medical, boolean assisting) {
        if (player instanceof FakePlayer) return;
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new StimInjection.Scene(player.m_20148_(), animation, hand, medical, assisting));
    }

    static void melody(ServerPlayer player, MelodyState.Hud hud) {
        send(player, hud);
    }

    static void melodyAudio(ServerPlayer player, boolean active, MelodyState.Track track) {
        if (player instanceof FakePlayer) return;
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new MelodyState.Audio(player.m_20148_(), active, track));
    }

    static void melodyAudio(ServerPlayer viewer, ServerPlayer player, MelodyState.Track track) {
        send(viewer, new MelodyState.Audio(player.m_20148_(), true, track));
    }

    static void clearMelody(ServerPlayer player) {
        send(player, MelodyState.Hud.EMPTY);
        melodyAudio(player, false, MelodyState.Track.SPEED);
    }

    static void medic(ServerPlayer player, MedicState.Hud hud) {
        send(player, hud);
    }

    static MedicState.Hud clientMedic() {
        return clientMedic;
    }

    public static int medicOutline(UUID player, int normal) {
        return player.equals(clientMedic.mostWounded()) ? 0xfffaff
                : clientMedic.wounded().contains(player) ? 0x829eaa : normal;
    }

    private record PointAward(int amount, String label) {}

    static void points(ServerPlayer player, int amount, String label) {
        send(player, new PointAward(amount, label));
    }

    static String pointNotice() {
        return System.nanoTime() < pointsUntil ? pointNotice : "";
    }

    private record GeneratorInput(int action, int check, int step) {}

    static void generatorInput(int action, int check, int step) {
        CHANNEL.sendToServer(new GeneratorInput(action, check, step));
    }

    static void exits(ServerPlayer player, List<ExitStatus> exits) {
        send(player, new ExitList(exits));
    }

    static List<ExitStatus> clientExits() {
        return clientExits;
    }

    private record ExitList(List<ExitStatus> exits) {
        private void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(exits.size());
            for (var exit : exits) {
                buffer.m_130070_(exit.name());
                buffer.writeBoolean(exit.near());
                buffer.m_130130_(exit.opensIn());
                buffer.m_130130_(exit.closesIn());
                buffer.m_130070_(exit.unavailable());
                buffer.m_130130_(exit.requirements().size());
                for (var requirement : exit.requirements()) {
                    buffer.writeBoolean(requirement.done());
                    buffer.m_130070_(requirement.label());
                }
            }
        }

        private static ExitList read(FriendlyByteBuf buffer) {
            int count = buffer.m_130242_();
            if (count < 0 || count > 4096) throw new IllegalArgumentException("Invalid exit count");
            var exits = new ArrayList<ExitStatus>(count);
            for (int i = 0; i < count; i++) {
                String name = buffer.m_130136_(96);
                boolean near = buffer.readBoolean();
                int opensIn = buffer.m_130242_();
                int closesIn = buffer.m_130242_();
                String unavailable = buffer.m_130136_(96);
                int size = buffer.m_130242_();
                if (size < 0 || size > 8) throw new IllegalArgumentException("Invalid exit requirements");
                var requirements = new ArrayList<ExitStatus.Requirement>(size);
                for (int j = 0; j < size; j++) {
                    requirements.add(new ExitStatus.Requirement(buffer.readBoolean(), buffer.m_130136_(96)));
                }
                exits.add(new ExitStatus(name, List.copyOf(requirements), near, opensIn, closesIn, unavailable));
            }
            return new ExitList(List.copyOf(exits));
        }
    }

    static void device(ServerPlayer player, DeviceGame.Hud hud) { send(player, hud); }

    static DeviceGame.Hud clientDevice() { return clientDevice; }

    static void generator(ServerPlayer player, GeneratorHud hud) {
        send(player, hud);
    }

    static GeneratorHud clientGenerator() {
        return clientGenerator;
    }

    record GeneratorHud(net.minecraft.core.BlockPos center, int progress, int workers, boolean repairing,
                        int check, int target, int feedback, boolean flash, int key, boolean reverse, boolean engineer, int interference) {
        static final GeneratorHud EMPTY = new GeneratorHud(null, 0, 0, false, 0, 0, 0, false, 0, false, false, 0);

        private void write(FriendlyByteBuf buffer) {
            buffer.writeBoolean(center != null);
            if (center == null) return;
            buffer.m_130064_(center);
            buffer.m_130130_(progress);
            buffer.m_130130_(workers);
            buffer.writeBoolean(repairing);
            buffer.m_130130_(check);
            buffer.m_130130_(target);
            buffer.m_130130_(feedback);
            buffer.writeBoolean(flash);
            buffer.m_130130_(key);
            buffer.writeBoolean(reverse);
            buffer.writeBoolean(engineer);
            buffer.m_130130_(interference);
        }

        private static GeneratorHud read(FriendlyByteBuf buffer) {
            if (!buffer.readBoolean()) return EMPTY;
            return new GeneratorHud(buffer.m_130135_(), buffer.m_130242_(), buffer.m_130242_(),
                    buffer.readBoolean(), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(),
                    buffer.readBoolean(), buffer.m_130242_(), buffer.readBoolean(), buffer.readBoolean(), buffer.m_130242_());
        }
    }

    static void progress(ServerPlayer player, ProgressSync.Update update) { send(player, update); }

    static void reply(ProgressSync.Reply reply) { CHANNEL.sendToServer(reply); }

    static void request(LobbyProtocol.Action action, int value, String message) {
        CHANNEL.sendToServer(new LobbyProtocol.Request(action, value, message));
    }

    static void scene(ServerPlayer player, RoundReport.Scene scene) {
        send(player, scene);
    }

    static void lobby(ServerPlayer player, LobbyProtocol.State state) {
        send(player, state);
        boolean playing = state.phase() == Lockdown.Phase.RUNNING || state.phase() == Lockdown.Phase.FINAL;
        int room = playing && state.joined() && !state.practice() ? Lockdown.roomId(player) : -1;
        send(player, new MatchTicket(room, state.rules().mode().label, DirectoryHttp.VERSION));
    }

    static void send(ServerPlayer player, int current, int maximum, int shield, int maxShield, int unstable, int temporary) {
        send(player, new HudHealth(current, maximum, true, shield, maxShield, unstable, temporary));
    }

    static void hide(ServerPlayer player) {
        send(player, new HudHealth(0, 0, TestArena.get(player.m_20194_()).ready(), 0, 0, 0, 0));
        combat(player, CombatHud.EMPTY);
        generator(player, GeneratorHud.EMPTY);
        exits(player, List.of());
        device(player, DeviceGame.Hud.EMPTY);
        stamina(player, StaminaHud.HIDDEN);
        hunter(player, HunterHud.HIDDEN);
        lunge(player, LungeMotion.STOPPED);
    }

    static void lunge(ServerPlayer player, LungeMotion motion) {
        send(player, motion);
    }

    private static void setClientLunge(LungeMotion motion) {
        clientLunge = motion;
        moveTicks = motion.ticks();
        lastMoveTick = Integer.MIN_VALUE;
    }

    public static boolean clientLunging() {
        return clientLunge.ticks() > 0;
    }

    public static net.minecraft.world.phys.Vec3 lungeStep(net.minecraft.world.phys.Vec3 vanilla, int tick) {
        if (!clientLunging()) return vanilla;
        if (moveTicks == 0 || lastMoveTick == tick) return new net.minecraft.world.phys.Vec3(0, vanilla.f_82480_, 0);
        lastMoveTick = tick;
        moveTicks--;
        return new net.minecraft.world.phys.Vec3(clientLunge.x(), vanilla.f_82480_, clientLunge.z());
    }

    static void ventMenu(ServerPlayer player, Ventilation.Menu menu) { send(player, menu); }

    static void ventTransition(ServerPlayer player, boolean travelling) {
        send(player, new Ventilation.Transition(travelling));
    }

    static void hunter(ServerPlayer player, HunterHud hud) {
        send(player, hud);
    }

    public static HunterHud clientHunter() {
        return clientHunter;
    }

    public static boolean personallyHighlighted(UUID player) {
        return clientHunt.marked().contains(player) || clientHunter.marked().contains(player) || clientCombat.teammates().contains(player)
                || clientMedic.wounded().contains(player);
    }

    static void stamina(ServerPlayer player, StaminaHud stamina) {
        send(player, stamina);
    }

    public static StaminaHud clientStamina() {
        return clientStamina;
    }

    static void combat(ServerPlayer player, CombatHud hud) {
        send(player,hud);
    }

    public static CombatHud clientCombat() {
        return clientCombat;
    }

    static void profile(ServerPlayer player, Profile profile) {
        send(player, (Object) profile);
    }

    static void disguise(ServerPlayer viewer, UUID player, UUID skin) {
        send(viewer, new Disguise(player, skin));
    }

    public static UUID disguiseSkin(UUID player) {
        return DISGUISES.get(player);
    }

    private record Disguise(UUID player, UUID skin) {
        private void write(FriendlyByteBuf buffer) {
            buffer.m_130077_(player);
            buffer.writeBoolean(skin != null);
            if (skin != null) buffer.m_130077_(skin);
        }

        private static Disguise read(FriendlyByteBuf buffer) {
            UUID player = buffer.m_130259_();
            return new Disguise(player, buffer.readBoolean() ? buffer.m_130259_() : null);
        }
    }

    static void camouflage(ServerPlayer viewer, UUID player, int level) {
        send(viewer, new Camouflage(player, level));
    }

    public static HudHealth clientHealth() {
        return clientHealth;
    }

    public static Profile clientProfile() {
        return clientProfile;
    }

    public static boolean medicVeil(UUID player) {
        int level = CAMOUFLAGE.getOrDefault(player, 0);
        return level == 3 || level == 4;
    }

    public static float opacity(UUID player) {
        return switch (CAMOUFLAGE.getOrDefault(player, 0)) {
            case 1, 2 -> 0.045F;
            case 3, 5 -> 0.15F;
            case 4, 6 -> 0.10F;
            default -> 1.0F;
        };
    }

    static void clearClient() {
        MapEditorScreen.clear();
        FacilityDisplay.clear();
        BloodTrailRenderer.clear();
        TrapRenderer.receive(null);
        MelodyClient.clear();
        MelodyAudio.clear();
        StimVisuals.clear();
        VentTransition.reset();
        RoundCinematic.reset();
        clientHealth = HudHealth.HIDDEN;
        pointNotice = "";
        clientHunt = Hunt.Hud.EMPTY;
        clientGenerator = GeneratorHud.EMPTY;
        clientDevice = DeviceGame.Hud.EMPTY;
        clientProfile = Profile.EMPTY;
        clientExits = List.of();
        CAMOUFLAGE.clear();
        DISGUISES.clear();
        clientStamina = StaminaHud.HIDDEN;
        clientHunter = HunterHud.HIDDEN;
        clientCombat = CombatHud.EMPTY;
        clientMedic = MedicState.Hud.EMPTY;
        setClientLunge(LungeMotion.STOPPED);
        lobby = LobbyProtocol.State.EMPTY;
        PlayerProgress.clear();
    }

    public record HudHealth(int current, int maximum, boolean noHunger, int shield, int maxShield, int unstable, int temporary) {
        private static final HudHealth HIDDEN = new HudHealth(0, 0, false, 0, 0, 0, 0);

        private void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(current);
            buffer.m_130130_(maximum);
            buffer.writeBoolean(noHunger);
            buffer.m_130130_(shield);
            buffer.m_130130_(maxShield);
            buffer.m_130130_(unstable);
            buffer.m_130130_(temporary);
        }

        private static HudHealth read(FriendlyByteBuf buffer) {
            return new HudHealth(buffer.m_130242_(), buffer.m_130242_(), buffer.readBoolean(),
                    buffer.m_130242_(),buffer.m_130242_(),buffer.m_130242_(),buffer.m_130242_());
        }
    }

    public record CombatHud(boolean crawling, boolean crouched, boolean knockedOut, boolean inverted,
                            boolean blurred, int immunity, int mobilized, int intoxicated, int concussion,
                            int concussionSeconds, int batonHits, int batonSeconds, boolean duty, boolean strikeLocked,
                            List<UUID> teammates) {
        static final CombatHud EMPTY = new CombatHud(false,false,false,false,false,0,0,0,0,0,0,0,false,false,List.of());

        private void write(FriendlyByteBuf buffer) {
            buffer.writeBoolean(crawling);
            buffer.writeBoolean(crouched);
            buffer.writeBoolean(knockedOut);
            buffer.writeBoolean(inverted);
            buffer.writeBoolean(blurred);
            buffer.m_130130_(immunity);
            buffer.m_130130_(mobilized);
            buffer.m_130130_(intoxicated);
            buffer.m_130130_(concussion);
            buffer.m_130130_(concussionSeconds);
            buffer.m_130130_(batonHits);
            buffer.m_130130_(batonSeconds);
            buffer.writeBoolean(duty);
            buffer.writeBoolean(strikeLocked);
            buffer.m_130130_(teammates.size());
            teammates.forEach(buffer::m_130077_);
        }

        private static CombatHud read(FriendlyByteBuf b) {
            boolean crawl = b.readBoolean(), crouch = b.readBoolean(), down = b.readBoolean();
            boolean inverted = b.readBoolean(), blurred = b.readBoolean();
            int immunity = b.m_130242_(), mobilized = b.m_130242_(), intoxicated = b.m_130242_();
            int concussion = b.m_130242_(), seconds = b.m_130242_(), hits = b.m_130242_(), baton = b.m_130242_();
            boolean duty = b.readBoolean(), strike = b.readBoolean();
            int count = Math.min(LobbyProtocol.CAPACITY,b.m_130242_());
            var teammates = new ArrayList<UUID>(count);
            for (int i=0;i<count;i++) teammates.add(b.m_130259_());
            return new CombatHud(crawl,crouch,down,inverted,blurred,immunity,mobilized,intoxicated,
                    concussion,seconds,hits,baton,duty,strike,List.copyOf(teammates));
        }
    }

    public record StaminaHud(int maximum, int remaining, int fatigue, int adrenaline, boolean locked, boolean abilitiesLocked,
                             boolean stumbling, boolean jumpReady) {
        static final StaminaHud HIDDEN = new StaminaHud(0, 0, 0, 0, false, false, false, true);

        private void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(maximum);
            buffer.m_130130_(remaining);
            buffer.m_130130_(fatigue);
            buffer.m_130130_(adrenaline);
            buffer.writeBoolean(locked);
            buffer.writeBoolean(abilitiesLocked);
            buffer.writeBoolean(stumbling);
            buffer.writeBoolean(jumpReady);
        }

        private static StaminaHud read(FriendlyByteBuf buffer) {
            return new StaminaHud(buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(),
                    buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean());
        }
    }

    record LungeMotion(double x, double z, int ticks) {
        static final LungeMotion STOPPED = new LungeMotion(0, 0, 0);

        private void write(FriendlyByteBuf buffer) {
            buffer.writeDouble(x);
            buffer.writeDouble(z);
            buffer.m_130130_(ticks);
        }

        private static LungeMotion read(FriendlyByteBuf buffer) {
            return new LungeMotion(buffer.readDouble(), buffer.readDouble(), buffer.m_130242_());
        }
    }

    public record HunterHud(int grab, int strike, int scent, int passage, int shard, int closest, List<UUID> marked,
                            boolean softened, int travel, int ventCooldown) {
        static final HunterHud HIDDEN = new HunterHud(0, 0, 0, 0, 0, -1, List.of(), false, 0, 0);

        private void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(grab);
            buffer.m_130130_(strike);
            buffer.m_130130_(scent);
            buffer.m_130130_(passage);
            buffer.m_130130_(shard);
            buffer.m_130130_(closest);
            buffer.m_130130_(marked.size());
            for (UUID id : marked) buffer.m_130077_(id);
            buffer.writeBoolean(softened);
            buffer.m_130130_(travel);
            buffer.m_130130_(ventCooldown);
        }

        private static HunterHud read(FriendlyByteBuf buffer) {
            int grab = buffer.m_130242_();
            int strike = buffer.m_130242_();
            int scent = buffer.m_130242_();
            int passage = buffer.m_130242_();
            int shard = buffer.m_130242_();
            int closest = buffer.m_130242_();
            int count = buffer.m_130242_();
            if (count < 0 || count > LobbyProtocol.CAPACITY) throw new IllegalArgumentException("Invalid scent targets");
            List<UUID> marked = new ArrayList<>(count);
            for (int i = 0; i < count; i++) marked.add(buffer.m_130259_());
            return new HunterHud(grab, strike, scent, passage, shard, closest, List.copyOf(marked),
                    buffer.readBoolean(), buffer.m_130242_(), buffer.m_130242_());
        }
    }

    public record Profile(boolean enabled, String role, String team, String ability, String task, int seconds, String icon, int cooldown, int generators, int generatorGoal, int hunterWait) {
        private static final Profile EMPTY = new Profile(false, "", "", "", "", -1, "", 0, -1, 3, 0);

        private void write(FriendlyByteBuf buffer) {
            buffer.writeBoolean(enabled);
            buffer.m_130070_(role);
            buffer.m_130070_(team);
            buffer.m_130070_(ability);
            buffer.m_130070_(task);
            buffer.m_130130_(seconds);
            buffer.m_130070_(icon);
            buffer.m_130130_(cooldown);
            buffer.m_130130_(generators);
            buffer.m_130130_(generatorGoal);
            buffer.m_130130_(hunterWait);
        }

        private static Profile read(FriendlyByteBuf buffer) {
            return new Profile(buffer.readBoolean(), buffer.m_130136_(128), buffer.m_130136_(128),
                    buffer.m_130136_(128), buffer.m_130136_(256), buffer.m_130242_(),
                    buffer.m_130136_(64), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_());
        }
    }

    private record Camouflage(UUID player, int level) {
        private void write(FriendlyByteBuf buffer) {
            buffer.m_130077_(player);
            buffer.m_130130_(level);
        }

        private static Camouflage read(FriendlyByteBuf buffer) {
            return new Camouflage(buffer.m_130259_(), buffer.m_130242_());
        }
    }
}
