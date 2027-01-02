package lockdown;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EntitySoundPacketEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.LocationalSoundPacketEvent;
import de.maxhenkel.voicechat.api.events.StaticSoundPacketEvent;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.ltxprogrammer.changed.init.ChangedBlocks;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.function.Supplier;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@ForgeVoicechatPlugin
public final class Intercom implements VoicechatPlugin {
    private static final float RANGE = 24;
    private static final int MAX_SPEAKERS = 16;
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "lockdown");
    static final RegistryObject<Block> MICROPHONE = BLOCKS.register("intercom_microphone",
            () -> new Device(ChangedBlocks.MICROPHONE));
    static final RegistryObject<Block> SPEAKER = BLOCKS.register("intercom_speaker",
            () -> new Device(ChangedBlocks.SPEAKER));
    private static final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private record Session(ServerLevel level, ArenaInstance arena, BlockPos microphone, UUID stream,
                           IntercomRadio radio) {}

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
    }

    private static final class Device extends HorizontalDirectionalBlock {
        private final Supplier<? extends Block> original;

        private Device(Supplier<? extends Block> original) {
            super(BlockBehaviour.Properties.m_60926_(original.get()).m_60955_());
            this.original = original;
        }

        @Override
        protected void m_7926_(StateDefinition.Builder<Block, BlockState> builder) {
            builder.m_61104_(f_54117_);
        }

        @Override
        public BlockState m_5573_(BlockPlaceContext context) {
            return m_49966_().m_61124_(f_54117_, context.m_8125_().m_122424_());
        }

        @Override
        public VoxelShape m_6079_(BlockState state, BlockGetter level, BlockPos position) {
            var block = original.get();
            return block.m_6079_(block.m_49966_().m_61124_(f_54117_, state.m_61143_(f_54117_)), level, position);
        }

        @Override
        public VoxelShape m_7952_(BlockState state, BlockGetter level, BlockPos position) {
            return m_6079_(state, level, position);
        }

        @Override
        public VoxelShape m_5939_(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
            return m_6079_(state, level, position);
        }

        @Override
        public VoxelShape m_5940_(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
            return m_6079_(state, level, position);
        }
    }

    static final class Wiring extends SavedData {
        private final Map<BlockPos, Set<BlockPos>> links = new HashMap<>();
        private final Map<UUID, BlockPos> selections = new HashMap<>();

        private Wiring() {}

        List<BlockPos> speakers(BlockPos microphone) { return List.copyOf(links.getOrDefault(microphone, Set.of())); }

        List<BlockPos> microphones(BlockPos speaker) {
            return links.entrySet().stream().filter(entry -> entry.getValue().contains(speaker)).map(Map.Entry::getKey).toList();
        }

        boolean link(BlockPos microphone, BlockPos speaker, boolean add) {
            var speakers = links.computeIfAbsent(microphone, key -> new LinkedHashSet<>());
            boolean changed = add ? speakers.size() < MAX_SPEAKERS && speakers.add(speaker) : speakers.remove(speaker);
            if (speakers.isEmpty()) links.remove(microphone);
            if (changed) m_77762_();
            return changed;
        }

        void transform(MapLayout.Box box, java.util.function.UnaryOperator<BlockPos> point, boolean copy, boolean copyLinks) {
            if (copy && !copyLinks) return;
            var moved = new HashMap<BlockPos, Set<BlockPos>>();
            links.forEach((microphone, speakers) -> {
                boolean inside = box.contains(microphone);
                if (copy && !inside) return;
                var source = inside ? point.apply(microphone) : microphone;
                var targets = moved.computeIfAbsent(source, key -> new LinkedHashSet<>());
                speakers.forEach(speaker -> targets.add(box.contains(speaker) ? point.apply(speaker) : speaker));
            });
            if (!copy) links.clear();
            links.putAll(moved);
            m_77762_();
        }

        Wiring(CompoundTag tag) {
            var list = tag.m_128437_("Links", 10);
            for (int i = 0; i < list.size(); i++) {
                var entry = list.m_128728_(i);
                Set<BlockPos> speakers = new LinkedHashSet<>();
                for (long value : entry.m_128467_("Speakers")) speakers.add(BlockPos.m_122022_(value));
                links.put(BlockPos.m_122022_(entry.m_128454_("Microphone")), speakers);
            }
        }

        @Override
        public CompoundTag m_7176_(CompoundTag tag) {
            ListTag list = new ListTag();
            links.forEach((mic, speakers) -> {
                CompoundTag entry = new CompoundTag();
                entry.m_128356_("Microphone", mic.m_121878_());
                entry.m_128388_("Speakers", speakers.stream().mapToLong(BlockPos::m_121878_).toArray());
                list.add(entry);
            });
            tag.m_128365_("Links", list);
            return tag;
        }
    }

    static Wiring wiring(ServerLevel level) {
        return level.m_8895_().m_164861_(Wiring::new, Wiring::new, "lockdown_intercom");
    }

    static void linkTrainingDevices(ServerLevel level, BlockPos microphone, BlockPos... speakers) {
        var wiring = wiring(level);
        wiring.links.put(microphone, new LinkedHashSet<>(java.util.List.of(speakers)));
        wiring.m_77762_();
    }

    static boolean use(ServerPlayer player, ServerLevel level, BlockPos pos) {
        var block = level.m_8055_(pos);
        boolean mic = block.m_60713_(MICROPHONE.get());
        if (!mic && !block.m_60713_(SPEAKER.get())) return false;
        UUID id = player.m_20148_();
        Wiring wiring = wiring(level);
        if (Lockdown.editing(player)) {
            if (mic) {
                wiring.selections.put(id, pos.m_7949_());
                hint(player, "Микрофон выбран · ПКМ по громкоговорителю");
                return true;
            }
            BlockPos source = wiring.selections.get(id);
            if (source == null || !level.m_8055_(source).m_60713_(MICROPHONE.get())) {
                hint(player, "Сначала нажмите ПКМ по микрофону");
                return true;
            }
            Set<BlockPos> speakers = wiring.links.computeIfAbsent(source, ignored -> new LinkedHashSet<>());
            if (speakers.remove(pos)) hint(player, "Громкоговоритель отвязан");
            else if (speakers.size() >= MAX_SPEAKERS) {
                hint(player, "Лимит громкоговорителей · " + MAX_SPEAKERS);
                return true;
            } else {
                speakers.add(pos.m_7949_());
                hint(player, "Громкоговоритель привязан · " + speakers.size());
            }
            if (speakers.isEmpty()) wiring.links.remove(source);
            wiring.m_77762_();
            return true;
        }
        if (!Lockdown.round(player).facility.grid(pos)) {
            clear(player);
            hint(player, "Интерком обесточен");
            return true;
        }
        if (!mic) return true;
        if (player.m_5833_() || !player.m_6084_()) return true;
        var current = sessions.get(id);
        if (current != null && current.level == level && current.microphone.equals(pos)) {
            sessions.remove(id).radio.close();
            hint(player, "Интерком выключен");
            return true;
        }
        var arena = Lockdown.arena(player);
        long available = wiring.links.getOrDefault(arena.original(pos), Set.of()).stream()
                .map(arena::at)
                .filter(speaker -> Lockdown.round(player).facility.grid(speaker) && level.m_8055_(speaker).m_60713_(SPEAKER.get()))
                .limit(MAX_SPEAKERS).count();
        if (available == 0) {
            hint(player, "Привяжите громкоговоритель к микрофону");
            return true;
        }
        var previous = sessions.put(id, new Session(level, arena, pos.m_7949_(), UUID.randomUUID(), new IntercomRadio()));
        if (previous != null) previous.radio.close();
        hint(player, "Интерком включён · громкоговорителей: " + available);
        return true;
    }

    static void clear(ServerPlayer player) {
        var session = sessions.remove(player.m_20148_());
        if (session != null) session.radio.close();
        for (ServerLevel level : player.m_20194_().m_129785_()) wiring(level).selections.remove(player.m_20148_());
    }

    static void stop(net.minecraft.server.MinecraftServer server) {
        sessions.forEach((id, session) -> {
            if (session.level.m_7654_() == server && sessions.remove(id, session)) session.radio.close();
        });
    }

    static void tick(net.minecraft.server.MinecraftServer server) {
        if (server.m_129783_().m_46467_() % 5 != 0) return;
        for (var entry : sessions.entrySet()) {
            Session session = entry.getValue();
            if (session.level.m_7654_() != server) continue;
            var player = server.m_6846_().m_11259_(entry.getKey());
            if (!active(player, session) && sessions.remove(entry.getKey(), session)) {
                session.radio.close();
                if (player != null) hint(player, "Интерком выключен");
            }
        }
    }

    private static boolean active(ServerPlayer player, Session session) {
        return nearMicrophone(player, session.level, session.microphone) && Lockdown.arena(player) == session.arena
                && Lockdown.round(player).facility.grid(session.microphone);
    }

    private static boolean nearMicrophone(ServerPlayer player, ServerLevel level, BlockPos microphone) {
        return player != null && player.m_6084_() && !player.m_5833_() && !Lockdown.editing(player)
                && player.m_9236_() == level && player.m_20238_(Vec3.m_82512_(microphone)) <= 25
                && level.m_8055_(microphone).m_60713_(MICROPHONE.get());
    }

    private static void hint(ServerPlayer player, String text) {
        player.m_5661_(Component.m_237113_(text), true);
    }

    @Override public String getPluginId() { return "lockdown_intercom"; }

    @Override public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, this::relay);
        registration.registerEvent(EntitySoundPacketEvent.class, LobbyVoice::filter);
        registration.registerEvent(LocationalSoundPacketEvent.class, LobbyVoice::filter);
        registration.registerEvent(StaticSoundPacketEvent.class, LobbyVoice::filter);
    }

    private void relay(MicrophonePacketEvent event) {
        var sender = event.getSenderConnection();
        if (sender == null) return;
        UUID id = sender.getPlayer().getUuid();
        if (MimicSilence.active(id)) {
            event.cancel();
            return;
        }
        if (sender.isInGroup() || sender.isDisabled()) return;
        Session session = sessions.get(id);
        if (session == null) return;
        var api = event.getVoicechat();
        var input = event.getPacket().locationalSoundPacketBuilder();
        byte[] audio = event.getPacket().getOpusEncodedData();
        var server = session.level.m_7654_();
        server.m_129946_(() -> {
            var player = server.m_6846_().m_11259_(id);
            if (sessions.get(id) != session || !active(player, session)) return;
            var facility = Lockdown.round(player).facility;
            input.opusEncodedData(session.radio.process(api, audio));
            ServerLevel level = session.level;
            var voiceLevel = api.fromServerLevel(level);
            var linked = wiring(level).links.getOrDefault(session.arena.original(session.microphone), Set.of());
            for (BlockPos original : linked) {
                BlockPos speaker = session.arena.at(original);
                if (!facility.grid(speaker) || !level.m_46805_(speaker) || !level.m_8055_(speaker).m_60713_(SPEAKER.get())) continue;
                var pos = api.createPosition(speaker.m_123341_() + 0.5, speaker.m_123342_() + 0.5, speaker.m_123343_() + 0.5);
                UUID channel = UUID.nameUUIDFromBytes((session.stream + "/" + speaker.m_121878_()).getBytes(StandardCharsets.UTF_8));
                var packet = input.position(pos).distance(RANGE).channelId(channel).sender(id).build();
                for (var listener : api.getPlayersInRange(voiceLevel, pos, RANGE, p -> !p.getUuid().equals(id) && LobbyVoice.sameRoom(id, p.getUuid()))) {
                    var connection = api.getConnectionOf(listener);
                    if (connection != null && connection.isConnected() && !connection.isDisabled()) {
                        api.sendLocationalSoundPacketTo(connection, packet);
                    }
                }
            }
        });
    }
}
