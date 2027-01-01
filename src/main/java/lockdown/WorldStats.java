package lockdown;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import static lockdown.LobbyProtocol.Stats;
import static lockdown.ProgressChange.Kind;

final class WorldStats extends SavedData {
    enum Mode {
        UNSET("Выберите сохранение"), WORLD("Серверные сохранения"), PLAYER("Пользовательские сохранения"),
        MOD("Модовые сохранения");
        final String label;
        Mode(String label) { this.label = label; }
    }

    private static final class Journal {
        long acknowledged;
        final ArrayDeque<ProgressChange> pending = new ArrayDeque<>();
    }

    private static final class Session {
        final UUID token = UUID.randomUUID();
        Stats stats;
        long inFlight = -1;
        int sentAt;
    }

    record SharedRound(UUID receipt, Map<UUID, UUID> participants, String map) {}
    private record SharedResult(String id, UUID session, boolean hunter, boolean won, int points, int kills,
                                int tasks, boolean died, List<String> events) {}
    private record SharedSettlement(UUID receipt, String mode, String map, List<SharedResult> rows) {}

    private final ArrayDeque<String> settlements = new ArrayDeque<>();
    private boolean sendingSettlement;
    private int nextSettlement;
    private static final System.Logger LOG = System.getLogger("Lockdown");
    private final Map<UUID, Stats> players = new HashMap<>();
    private final Map<UUID, Journal> journals = new HashMap<>();
    private final Map<UUID, Session> sessions = new HashMap<>();
    private UUID world = UUID.randomUUID();
    private Mode mode = Mode.UNSET;
    private MinecraftServer server;

    private WorldStats() {}

    private WorldStats(CompoundTag tag) {
        if (tag.m_128403_("World")) world = tag.m_128342_("World");
        if (tag.m_128441_("Storage")) mode = Mode.valueOf(tag.m_128461_("Storage"));
        ListTag entries = tag.m_128437_("Players", 10);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.m_128728_(i);
            if (!entry.m_128403_("Player")) continue;
            players.put(entry.m_128342_("Player"), readStats(entry));
            if ((entry.m_128451_("Owned") & 44) != 0) m_77762_();
        }
        ListTag queued = tag.m_128437_("SharedRounds", 10);
        for (int i = 0; i < queued.size(); i++) settlements.add(queued.m_128728_(i).m_128461_("Payload"));
        ListTag saved = tag.m_128437_("Journals", 10);
        for (int i = 0; i < saved.size(); i++) {
            var entry = saved.m_128728_(i);
            var journal = new Journal();
            journal.acknowledged = entry.m_128454_("Acknowledged");
            var changes = entry.m_128437_("Changes", 10);
            for (int j = 0; j < changes.size(); j++) journal.pending.add(ProgressChange.load(changes.m_128728_(j)));
            journals.put(entry.m_128342_("Player"), journal);
        }
    }

    static Stats readStats(CompoundTag entry) {
        int owned = entry.m_128451_("Owned");
        int spent = entry.m_128451_("Spent");
        // Refund the three retired classes from 0.15.62.
        if ((owned & 4) != 0) spent -= 1000;
        if ((owned & 8) != 0) spent -= 750;
        if ((owned & 32) != 0) spent -= 1250;
        return new Stats(entry.m_128451_("Rounds"), entry.m_128451_("SurvivorWins"), entry.m_128451_("HunterWins"),
                entry.m_128451_("Kills"), entry.m_128451_("Deaths"), entry.m_128451_("Tasks"), entry.m_128454_("Points"),
                Math.max(0, spent), owned & ~44, entry.m_128454_("Skins"), entry.m_128454_("Selected"), ProfileExtras.read(entry.m_128469_("Extras")));
    }

    static void writeStats(CompoundTag entry, Stats stats) {
        entry.m_128405_("Rounds", stats.rounds());
        entry.m_128405_("SurvivorWins", stats.survivorWins());
        entry.m_128405_("HunterWins", stats.hunterWins());
        entry.m_128405_("Kills", stats.kills());
        entry.m_128405_("Deaths", stats.deaths());
        entry.m_128405_("Tasks", stats.tasks());
        entry.m_128356_("Points", stats.points());
        entry.m_128405_("Spent", stats.spent());
        entry.m_128405_("Owned", stats.owned());
        entry.m_128356_("Skins", stats.skins());
        entry.m_128356_("Selected", stats.selected());
        entry.m_128365_("Extras", stats.extras().write());
    }

    static WorldStats get(MinecraftServer server) {
        var data = server.m_129783_().m_8895_().m_164861_(WorldStats::new, WorldStats::new, "lockdown_stats");
        if (data.server == null) {
            data.server = server;
            if (server.m_6982_()) {
                data.mode = CombatConfig.PROGRESS.get();
                if (data.mode == Mode.UNSET) data.mode = Mode.WORLD;
                data.m_77762_();
            }
        }
        return data;
    }

    Mode mode() { return mode; }

    private boolean owner(ServerPlayer player) {
        return !server.m_6982_() && server.m_7779_(player.m_36316_());
    }

    void choose(ServerPlayer player, int value) {
        if (!owner(player) || value <= 0 || value >= Mode.values().length || Lockdown.phase(server) != Lockdown.Phase.LOBBY) return;
        if (mode == Mode.values()[value]) return;
        mode = Mode.values()[value];
        sessions.clear();
        m_77762_();
        server.m_129783_().m_8895_().m_78151_();
        for (var member : Lockdown.online(server)) {
            connect(member);
            Lockdown.round(member).room.send(member, false, "");
        }
    }

    void connect(ServerPlayer player) {
        var session = new Session();
        sessions.put(player.m_20148_(), session);
        session.inFlight = mode == Mode.PLAYER || mode == Mode.MOD ? 0 : -1;
        send(player, session, 0, null);
    }

    private void send(ServerPlayer player, Session session, long sequence, ProgressChange change) {
        session.sentAt = server.m_129921_();
        HealthSync.progress(player, new ProgressSync.Update(mode, owner(player), world, session.token, sequence, change));
    }

    void retry() {
        flushSharedRounds();
        if (mode != Mode.PLAYER && mode != Mode.MOD) return;
        for (var entry : sessions.entrySet()) {
            var session = entry.getValue();
            if (session.inFlight < 0 || server.m_129921_() - session.sentAt < 100) continue;
            var player = Lockdown.find(server, entry.getKey());
            if (player == null) continue;
            var journal = journals.get(entry.getKey());
            send(player, session, session.inFlight, session.inFlight == 0 ? null : journal.pending.getFirst());
        }
    }

    void disconnect(UUID id) { sessions.remove(id); }

    boolean ready(UUID id) {
        return mode == Mode.WORLD || (mode == Mode.PLAYER || mode == Mode.MOD) && sessions.containsKey(id)
                && sessions.get(id).stats != null && sessions.get(id).inFlight == -1;
    }

    Stats player(UUID id) {
        if (mode == Mode.WORLD) return players.getOrDefault(id, Stats.EMPTY);
        var session = sessions.get(id);
        return session == null || session.stats == null ? Stats.EMPTY : session.stats;
    }

    private void flush(UUID id) {
        var session = sessions.get(id);
        var journal = journals.get(id);
        if (session == null || session.inFlight != -1 || journal == null || journal.pending.isEmpty()) return;
        var player = Lockdown.find(server, id);
        if (player == null) return;
        session.inFlight = journal.acknowledged + 1;
        send(player, session, session.inFlight, journal.pending.getFirst());
    }

    void confirm(ServerPlayer player, ProgressSync.Reply reply) {
        var id = player.m_20148_();
        var session = sessions.get(id);
        if (mode == Mode.MOD) {
            if (session == null || !session.token.equals(reply.session()) || session.inFlight != 0
                    || reply.sequence() != 0 || reply.proof().isEmpty()) return;
            session.sentAt = server.m_129921_();
            ShopProof.redeem(reply.proof(), session.token, player.m_20148_(), player.m_36316_().getName(), world).whenComplete((stats, problem) -> server.execute(() -> {
                if (mode != Mode.MOD || sessions.get(id) != session || session.inFlight != 0) return;
                if (problem != null) return;
                session.stats = stats;
                session.inFlight = -1;
                Lockdown.round(player).room.send(player, false, "");
            }));
            return;
        }
        if (mode != Mode.PLAYER || session == null || !session.token.equals(reply.session())
                || session.inFlight < 0 || session.inFlight != reply.sequence()) return;
        if (reply.sequence() > 0) {
            Journal journal = journals.get(id);
            journal.pending.removeFirst();
            journal.acknowledged = reply.sequence();
            m_77762_();
        }
        session.inFlight = -1;
        session.stats = reply.stats();
        for (var change : journals.computeIfAbsent(id, key -> new Journal()).pending)
            session.stats = change.apply(session.stats);
        flush(id);
        Lockdown.round(player).room.send(player, false, "");
    }

    private boolean change(UUID id, ProgressChange change) {
        var before = player(id);
        var after = change.apply(before);
        if (before.equals(after) || mode == Mode.UNSET || mode == Mode.MOD) return false;
        if (mode == Mode.WORLD) players.put(id, after);
        else {
            var session = sessions.get(id);
            if (session != null && session.stats != null) session.stats = after;
            journals.computeIfAbsent(id, key -> new Journal()).pending.add(change);
            m_77762_();
            server.m_129783_().m_8895_().m_78151_();
            flush(id);
        }
        m_77762_();
        return true;
    }

    boolean buyExtra(UUID id, String item) {
        return ready(id) && change(id, new ProgressChange(Kind.EXTRA, 0, 0, 0, 0, item));
    }

    boolean equipExtra(UUID id, String selection) {
        return ready(id) && change(id, new ProgressChange(Kind.EQUIP, 0, 0, 0, 0, selection));
    }

    void operations(UUID id) {
        var stats = player(id);
        if (!ready(id) || stats.extras().count("week") >= ProfileExtras.week()) return;
        int supported = RoundExtras.supported(server, stats);
        change(id, new ProgressChange(Kind.ROTATE, ProfileExtras.week(), 0, 0, 0, ProfileExtras.rotation(id, stats, supported)));
    }

    int event(UUID id, int pace, String name, String detail) {
        if (mode == Mode.MOD) return 0;
        var before = player(id);
        var mutation = new ProgressChange(Kind.EVENT, ProfileExtras.week(), pace, 0, 0, name + (detail.isEmpty() ? "" : " " + detail));
        int reward = (int) (mutation.apply(before).points() - before.points());
        change(id, mutation);
        return reward;
    }

    boolean buy(UUID id, Lockdown.Role role) {
        return ready(id) && change(id, new ProgressChange(Kind.CLASS, role.ordinal()));
    }

    boolean buySkin(UUID id, HunterSkins.Skin skin) {
        return ready(id) && change(id, new ProgressChange(Kind.SKIN, skin.id()));
    }

    boolean select(UUID id, int value) {
        return ready(id) && change(id, new ProgressChange(Kind.SELECT, value));
    }

    void addPoints(UUID id, int amount) {
        change(id, new ProgressChange(Kind.POINTS, amount));
    }

    void recordRound(UUID id, boolean hunter, boolean won, int kills, boolean died, int tasks) {
        change(id, new ProgressChange(Kind.ROUND, died ? 1 : 0, won ? hunter ? 2 : 1 : 0, kills, tasks));
    }

    SharedRound openSharedRound(Lockdown.Round round) {
        if (mode != Mode.MOD) return null;
        var participants = new HashMap<UUID, UUID>();
        for (var id : round.roles.keySet()) {
            var session = sessions.get(id);
            if (session != null && ready(id)) participants.put(id, session.token);
        }
        if (participants.size() != round.roles.size() || participants.size() < 2) return null;
        return new SharedRound(UUID.randomUUID(), Map.copyOf(participants), OnlineHost.mapId(server));
    }

    void finishSharedRound(Lockdown.Round round, boolean huntersWon) {
        var match = round.sharedRound;
        round.sharedRound = null;
        if (match == null) return;
        var rows = match.participants().entrySet().stream().map(entry -> {
            var id = entry.getKey();
            var stat = round.report.player(id);
            var role = round.roles.get(id);
            boolean won = role.hunter == huntersWon && !round.abandoned.contains(id);
            return new SharedResult(stat.name.toLowerCase(Locale.ROOT), entry.getValue(), role.hunter, won,
                    stat.points, stat.kills, stat.completed() + (stat.escaped ? 1 : 0), stat.died, List.copyOf(stat.shopEvents));
        }).toList();
        var result = new SharedSettlement(match.receipt(), round.rules.mode().name(), match.map(), rows);
        settlements.add(DirectoryHttp.JSON.toJson(result));
        m_77762_();
        server.m_129783_().m_8895_().m_78151_();
        flushSharedRounds();
    }

    private void flushSharedRounds() {
        if (sendingSettlement || settlements.isEmpty() || server.m_129921_() < nextSettlement
                || !OnlineDirectory.configured()) return;
        sendingSettlement = true;
        String payload = settlements.getFirst();
        var result = DirectoryHttp.JSON.fromJson(payload, SharedSettlement.class);
        OnlineDirectory.request(Map.of("op", "profile_round", "world", world, "round", result))
                .whenComplete((response, failure) -> server.execute(() -> {
                    sendingSettlement = false;
                    nextSettlement = server.m_129921_() + (failure == null ? 0 : 200);
                    if (failure != null) {
                        LOG.log(System.Logger.Level.WARNING, "Cannot settle shared round " + result.receipt(), failure);
                        settlements.addLast(settlements.removeFirst());
                        return;
                    }
                    settlements.removeFirst();
                    m_77762_();
                    if (mode == Mode.MOD) for (var player : Lockdown.online(server)) {
                        if (Lockdown.round(player).phase == Lockdown.Phase.RUNNING) continue;
                        if (result.rows().stream().anyMatch(row -> row.id().equals(OnlineHost.name(player)))) connect(player);
                    }
                }));
    }

    @Override
    public CompoundTag m_7176_(CompoundTag tag) {
        tag.m_128362_("World", world);
        tag.m_128359_("Storage", mode.name());
        ListTag entries = new ListTag();
        players.forEach((id, stats) -> {
            var entry = new CompoundTag();
            entry.m_128362_("Player", id);
            writeStats(entry, stats);
            entries.add(entry);
        });
        tag.m_128365_("Players", entries);
        ListTag saved = new ListTag();
        journals.forEach((id, journal) -> {
            var entry = new CompoundTag();
            entry.m_128362_("Player", id);
            entry.m_128356_("Acknowledged", journal.acknowledged);
            var changes = new ListTag();
            for (var change : journal.pending) changes.add(change.save());
            entry.m_128365_("Changes", changes);
            saved.add(entry);
        });
        tag.m_128365_("Journals", saved);
        var queued = new ListTag();
        for (String payload : settlements) {
            var entry = new CompoundTag();
            entry.m_128359_("Payload", payload);
            queued.add(entry);
        }
        tag.m_128365_("SharedRounds", queued);
        return tag;
    }
}
