package lockdown;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class OnlineHost {
    private static final Map<MinecraftServer, OnlineHost> ACTIVE = new ConcurrentHashMap<>();
    private volatile Map<String, String> admitted = Map.of();
    private String lastError = "", publishedAddress = "";
    private record Result(String id, boolean hunter, boolean won) {}
    private final MinecraftServer server;
    private final int room;
    private String visibility;
    private final String owner;
    private final UUID ownerId;
    private final boolean watchable;
    private long nextPoll;
    private boolean polling;
    private volatile boolean closed;
    private String code = "", match;
    private Set<String> roster = Set.of();
    private Set<String> disabledClasses = Set.of();
    private boolean blocked;
    private record RankedLaunch(String id, CompletableFuture<OnlineDirectory.Response> request) {}
    private RankedLaunch started;

    OnlineHost(int room, String visibility, boolean watchable, ServerPlayer player) {
        server = player.m_20194_();
        ACTIVE.put(server, this);
        this.room = room;
        this.visibility = visibility;
        this.watchable = watchable;
        this.owner = name(player);
        this.ownerId = player.m_20148_();
    }

    static String name(ServerPlayer player) { return player.m_36316_().getName().toLowerCase(Locale.ROOT); }

    static boolean listen(MinecraftServer server) {
        return !ACTIVE.containsKey(server) && OnlineTunnel.start(server);
    }

    static void stop(MinecraftServer server) {
        ACTIVE.remove(server);
        OnlineTunnel.stop(server);
    }

    public static boolean validProfile(MinecraftServer server, com.mojang.authlib.GameProfile profile) {
        var host = ACTIVE.get(server);
        if (host == null || host.ownerId.equals(profile.getId())) return true;
        String uuid = host.admitted.get(profile.getName().toLowerCase(Locale.ROOT));
        return uuid != null && uuid.equalsIgnoreCase(String.valueOf(profile.getId()));
    }

    boolean watchable() { return watchable; }

    String visibility() { return visibility; }
    String inviteCode() { return visibility.equals("invite") ? code : ""; }
    void visibility(String value) {
        visibility = value;
        code = "";
        nextPoll = 0;
    }

    boolean allows(Lockdown.Role role) { return !disabledClasses.contains(role.id()); }

    void tick(MinecraftServer server, Lockdown.Round round) {
        if (closed) return;
        if (!round.room.host(ownerId)) {
            close(server);
            round.onlineHost = null;
            return;
        }
        for (var player : Lockdown.online(server)) {
            if (!WorldStats.get(server).ready(player.m_20148_()) || Lockdown.roomId(player) >= 0) continue;
            if (!ownerId.equals(player.m_20148_()) && canJoin(player)) {
                Lockdown.lobbyRequest(player, new LobbyProtocol.Request(LobbyProtocol.Action.JOIN, room, ""));
            }
        }
        if (polling || System.nanoTime() < nextPoll) return;
        String address = OnlineTunnel.address(server);
        if (address == null) {
            if (OnlineTunnel.failed()) {
                error(server, "e4mc · Туннель недоступен. Повторите публикацию.");
                close(server);
                round.onlineHost = null;
                round.room.sync(server, false);
            }
            return;
        }
        if (!publishedAddress.isEmpty() && !publishedAddress.equals(address)) code = "";
        publishedAddress = address;
        polling = true;
        nextPoll = System.nanoTime() + 5_000_000_000L;
        String status = switch (round.phase) {
            case LOBBY -> "LOBBY";
            case COUNTDOWN -> "COUNTDOWN";
            case RUNNING, FINAL -> "RUNNING";
            case WRAP_UP -> "WRAP_UP";
        };
        var rules = round.phase == Lockdown.Phase.LOBBY ? round.room.rules() : round.rules;
        OnlineDirectory.request(Map.ofEntries(Map.entry("op", "host"), Map.entry("address", address), Map.entry("local", room),
                Map.entry("public", !visibility.equals("invite")), Map.entry("ranked", visibility.equals("ranked")),
                Map.entry("status", status), Map.entry("watchable", watchable && status.equals("RUNNING")),
                Map.entry("mode", rules.mode().name()), Map.entry("version", DirectoryHttp.VERSION),
                Map.entry("map", mapId(server)), Map.entry("storage", WorldStats.get(server).mode().name()),
                Map.entry("compat", OnlineDirectory.COMPAT), Map.entry("capacity", rules.seats()),
                Map.entry("admitted", admitted.keySet()), Map.entry("members", round.room.participantNames()))).whenComplete((response, failure) ->
            server.execute(() -> {
                polling = false;
                if (closed) {
                    if (failure == null) OnlineDirectory.request(Map.of("op", "close", "room", key(), "address", address));
                    return;
                }
                if (failure != null) {
                    error(server, "Lockdown · Сервис недоступен. Повторное подключение…");
                    nextPoll = System.nanoTime() + 4_000_000_000L;
                    return;
                }
                if (!lastError.isEmpty() || !Objects.equals(code, response.code())) {
                    lastError = "";
                    code = response.code();
                    if (visibility.equals("ranked") && response.verified() && round.phase == Lockdown.Phase.LOBBY) {
                        net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.m_91087_();
                        client.execute(() -> {
                            if (client.f_91080_ instanceof LobbyScreen screen) screen.startRankedSearch(rules.mode());
                        });
                    }
                    notice(server, visibility.equals("invite") ? "Код приглашения · " + code
                            : visibility.equals("ranked") && !response.verified() ? "Общий сервис не подтвердил хоста"
                            : "Лобби опубликовано");
                }
                match = response.match();
                blocked = response.blocked();
                disabledClasses = response.disabledClasses() == null ? Set.of() : Set.of(response.disabledClasses());
                roster = response.roster() == null ? Set.of() : Set.of(response.roster());
                var grants = new HashMap<String, String>();
                if (response.incoming() != null) {
                    for (var ticket : response.incoming()) {
                        if (ticket.uuid() != null) grants.put(ticket.player(), ticket.uuid());
                    }
                }
                if (!grants.equals(admitted)) nextPoll = 0;
                admitted = Map.copyOf(grants);
            }));
    }

    static String mapId(MinecraftServer server) {
        if (AccessControl.get(server.m_129783_()).isB01()) return "b01";
        String id = server.m_129910_().m_5462_().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
        return id.length() > 48 ? id.substring(0, 48) : id.isEmpty() ? "custom" : id;
    }

    private void notice(MinecraftServer server, String text) {
        for (var player : Lockdown.online(server)) if (ownerId.equals(player.m_20148_()))
            Lockdown.sendLobby(player, false, text);
    }

    private void error(MinecraftServer server, String message) {
        if (lastError.equals(message)) return;
        lastError = message;
        notice(server, message);
    }

    boolean canJoin(ServerPlayer player) {
        if (ownerId.equals(player.m_20148_())) return true;
        return admitted.getOrDefault(name(player), "").equalsIgnoreCase(player.m_20148_().toString());
    }

    boolean canStart(Collection<ServerPlayer> players) {
        if (blocked || code.isEmpty() || !lastError.isEmpty()) return false;
        if (!visibility.equals("ranked")) return true;
        var names = new HashSet<String>();
        return match != null && players.stream().allMatch(player -> canJoin(player) && names.add(name(player)))
                && roster.equals(names);
    }

    void launch(MinecraftServer server, Lockdown.Round round) {
        if (!visibility.equals("ranked") || match == null) return;
        var names = Lockdown.online(server).stream().filter(p -> round.roles.containsKey(p.m_20148_())).map(OnlineHost::name).toList();
        if (!roster.equals(Set.copyOf(names))) return;
        String id = match;
        started = new RankedLaunch(id, OnlineDirectory.request(Map.of("op", "start", "room", key(), "match", id, "roster", names)));
    }

    void finish(MinecraftServer server, Lockdown.Round round, boolean huntersWon) {
        var launch = started;
        started = null;
        if (launch == null) return;
        var results = round.roles.entrySet().stream().map(entry -> {
            var stats = round.report.player(entry.getKey());
            boolean hunter = entry.getValue().hunter;
            return new Result(stats.name.toLowerCase(Locale.ROOT), hunter, hunter == huntersWon && !round.abandoned.contains(entry.getKey()));
        }).toList();
        launch.request().thenCompose(ignored -> OnlineDirectory.request(Map.of("op", "result", "match", launch.id(), "outcomes", results)))
                .whenComplete((response, error) -> server.execute(() ->
                    notice(server, error == null ? "Мировой рейтинг обновлён" : "Результат не принят общим сервисом")));
    }

    void abort() {
        var launch = started;
        started = null;
        if (launch != null) launch.request().handle((response, error) -> null)
                .thenCompose(ignored -> OnlineDirectory.request(Map.of("op", "abort", "match", launch.id())));
    }

    private String key() { return owner + "." + room; }

    void close() { close(server); }

    void close(MinecraftServer server) {
        if (closed) return;
        closed = true;
        for (var player : Lockdown.online(server)) {
            if (!ownerId.equals(player.m_20148_()) && canJoin(player))
                player.f_8906_.m_9942_(Component.m_237113_("Хост закрыл мир или лобби."));
        }
        OnlineDirectory.request(Map.of("op", "close", "room", key(), "address", publishedAddress));
        stop(server);
    }
}
