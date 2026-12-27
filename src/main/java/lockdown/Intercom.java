package lockdown;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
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
    private record Session(ServerLevel level, BlockPos microphone, Set<BlockPos> speakers, UUID stream) {}
    private record Selection(ServerLevel level, BlockPos microphone, UUID token, long expires) {}
    private static final Map<UUID, Selection> pending = new HashMap<>();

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

    private static final class Wiring extends SavedData {
        private final Map<BlockPos, Set<BlockPos>> links = new HashMap<>();
        private final Map<UUID, BlockPos> selections = new HashMap<>();

        private Wiring() {}

        private Wiring(CompoundTag tag) {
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

    private static Wiring wiring(ServerLevel level) {
        return level.m_8895_().m_164861_(Wiring::new, Wiring::new, "lockdown_intercom");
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
        if (!mic) return true;
        if (player.m_5833_() || !player.m_6084_()) return true;
        var arena = Lockdown.arena(player);
        List<BlockPos> available = wiring.links.getOrDefault(arena.original(pos), Set.of()).stream()
                .map(arena::at)
                .filter(speaker -> level.m_8055_(speaker).m_60713_(SPEAKER.get()))
                .limit(MAX_SPEAKERS).toList();
        if (available.isEmpty()) {
            hint(player, "Привяжите громкоговоритель к микрофону");
            return true;
        }
        Session current = sessions.get(id);
        Set<BlockPos> selected = current != null && current.level == level && current.microphone.equals(pos)
                ? current.speakers : Set.of();
        UUID token = UUID.randomUUID();
        pending.put(id, new Selection(level, pos.m_7949_(), token, level.m_46467_() + 1200));
        HealthSync.intercom(player, new IntercomMenu.Options(token, available,
                available.stream().filter(selected::contains).toList(), !selected.isEmpty()));
        return true;
    }

    static void select(ServerPlayer player, IntercomMenu.Choice choice) {
        UUID id = player.m_20148_();
        Selection request = pending.get(id);
        if (request == null || !request.token.equals(choice.token())) return;
        pending.remove(id);
        ServerLevel level = request.level;
        if (level.m_46467_() >= request.expires || !nearMicrophone(player, level, request.microphone)) {
            hint(player, "Подойдите к микрофону и откройте меню снова");
            return;
        }
        if (choice.speakers().isEmpty()) {
            sessions.remove(id);
            hint(player, "Интерком выключен");
            return;
        }
        var arena = Lockdown.arena(player);
        Set<BlockPos> linked = wiring(level).links.getOrDefault(arena.original(request.microphone), Set.of()).stream()
                .map(arena::at).collect(java.util.stream.Collectors.toSet());
        Set<BlockPos> speakers = Set.copyOf(choice.speakers());
        if (!linked.containsAll(speakers) || speakers.stream().anyMatch(pos -> !level.m_8055_(pos).m_60713_(SPEAKER.get()))) {
            hint(player, "Список громкоговорителей изменился. Откройте меню снова");
            return;
        }
        sessions.put(id, new Session(level, request.microphone, speakers, UUID.randomUUID()));
        hint(player, "Интерком включён · громкоговорителей: " + speakers.size());
    }

    static void clear(ServerPlayer player) {
        sessions.remove(player.m_20148_());
        pending.remove(player.m_20148_());
        for (ServerLevel level : player.m_20194_().m_129785_()) wiring(level).selections.remove(player.m_20148_());
    }

    static void tick(net.minecraft.server.MinecraftServer server) {
        if (server.m_129783_().m_46467_() % 5 != 0) return;
        pending.values().removeIf(selection -> selection.level.m_7654_() == server
                && selection.level.m_46467_() >= selection.expires);
        for (var entry : sessions.entrySet()) {
            Session session = entry.getValue();
            if (session.level.m_7654_() != server) continue;
            var player = server.m_6846_().m_11259_(entry.getKey());
            if (!active(player, session) && sessions.remove(entry.getKey(), session) && player != null) {
                hint(player, "Интерком выключен");
            }
        }
    }

    private static boolean active(ServerPlayer player, Session session) {
        return nearMicrophone(player, session.level, session.microphone);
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
    }

    private void relay(MicrophonePacketEvent event) {
        var sender = event.getSenderConnection();
        if (sender == null || sender.isInGroup() || sender.isDisabled()) return;
        UUID id = sender.getPlayer().getUuid();
        Session session = sessions.get(id);
        if (session == null) return;
        var api = event.getVoicechat();
        var input = event.getPacket().locationalSoundPacketBuilder();
        var server = session.level.m_7654_();
        server.m_129946_(() -> {
            if (sessions.get(id) != session || !active(server.m_6846_().m_11259_(id), session)) return;
            ServerLevel level = session.level;
            var voiceLevel = api.fromServerLevel(level);
            var linked = wiring(level).links.getOrDefault(session.microphone, Set.of());
            for (BlockPos speaker : session.speakers) {
                if (!linked.contains(speaker) || !level.m_46805_(speaker) || !level.m_8055_(speaker).m_60713_(SPEAKER.get())) continue;
                var pos = api.createPosition(speaker.m_123341_() + 0.5, speaker.m_123342_() + 0.5, speaker.m_123343_() + 0.5);
                UUID channel = UUID.nameUUIDFromBytes((session.stream + "/" + speaker.m_121878_()).getBytes(StandardCharsets.UTF_8));
                var packet = input.position(pos).distance(RANGE).channelId(channel).sender(id).build();
                for (var listener : api.getPlayersInRange(voiceLevel, pos, RANGE, p -> !p.getUuid().equals(id))) {
                    var connection = api.getConnectionOf(listener);
                    if (connection != null && connection.isConnected() && !connection.isDisabled()) {
                        api.sendLocationalSoundPacketTo(connection, packet);
                    }
                }
            }
        });
    }
}
