package lockdown;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class OnlineHost {
    private static final Map<Integer, Admission> ADMISSIONS = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, Integer> PORTS = new ConcurrentHashMap<>();
    private record Admission(MinecraftServer server, int room, String name, Socket local) {}
    private record Result(String id, boolean hunter, boolean won) {}
    private record Summary(String id, boolean hunter, boolean won, int points, int kills, int tasks, boolean died, List<String> events) {}
    private String receipt;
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
        this.room = room;
        this.visibility = visibility;
        this.watchable = watchable;
        this.owner = name(player);
        this.ownerId = player.m_20148_();
    }

    static String name(ServerPlayer player) { return player.m_36316_().getName().toLowerCase(Locale.ROOT); }

    static int port(MinecraftServer server) { return PORTS.getOrDefault(server, 0); }

    static boolean listen(MinecraftServer server) {
        if (port(server) > 0) return true;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                var address = InetAddress.getByName("127.0.0.1");
                int port;
                try (var socket = new ServerSocket(0, 1, address)) { port = socket.getLocalPort(); }
                server.m_129919_().m_9711_(address, port);
                PORTS.put(server, port);
                return true;
            } catch (IOException ignored) {}
        }
        return false;
    }

    static void stop(MinecraftServer server) { PORTS.remove(server); }

    boolean watchable() { return watchable; }

    String visibility() { return visibility; }
    String inviteCode() { return visibility.equals("invite") ? code : ""; }
    void visibility(String value) {
        visibility = value;
        nextPoll = 0;
    }

    boolean allows(Lockdown.Role role) { return !disabledClasses.contains(role.id()); }

    void tick(MinecraftServer server, Lockdown.Round round) {
        if (closed) return;
        if (!round.room.host(ownerId)) {
            close(server);
            return;
        }
        for (var player : Lockdown.online(server)) {
            if (!WorldStats.get(server).ready(player.m_20148_()) || Lockdown.roomId(player) >= 0) continue;
            var admission = admission(player.f_8906_.m_264262_());
            if (admission != null && admission.server == server && admission.room == room) {
                Lockdown.lobbyRequest(player, new LobbyProtocol.Request(LobbyProtocol.Action.JOIN, room, ""));
            }
        }
        if (polling || System.nanoTime() < nextPoll) return;
        polling = true;
        nextPoll = System.nanoTime() + 1_000_000_000L;
        String status = switch (round.phase) {
            case LOBBY -> "LOBBY";
            case COUNTDOWN -> "COUNTDOWN";
            case RUNNING, FINAL -> "RUNNING";
            case WRAP_UP -> "WRAP_UP";
        };
        var rules = round.phase == Lockdown.Phase.LOBBY ? round.room.rules() : round.rules;
        OnlineDirectory.request(Map.ofEntries(Map.entry("op", "host"), Map.entry("local", room),
                Map.entry("public", !visibility.equals("invite")), Map.entry("ranked", visibility.equals("ranked")),
                Map.entry("status", status), Map.entry("watchable", watchable && status.equals("RUNNING")),
                Map.entry("mode", rules.mode().name()), Map.entry("version", DirectoryHttp.VERSION),
                Map.entry("map", mapId(server)), Map.entry("storage", WorldStats.get(server).mode().name()),
                Map.entry("compat", OnlineDirectory.COMPAT), Map.entry("capacity", rules.seats()),
                Map.entry("members", round.room.participantNames()))).whenComplete((response, failure) ->
            server.execute(() -> {
                polling = false;
                if (closed) {
                    if (failure == null) OnlineDirectory.request(Map.of("op", "close", "room", key()));
                    return;
                }
                if (failure != null) {
                    if (code.isEmpty()) notice(server, "Общий сервис недоступен. Проверьте токен и подключение.");
                    nextPoll = System.nanoTime() + 4_000_000_000L;
                    return;
                }
                if (!Objects.equals(code, response.code())) {
                    code = response.code();
                    notice(server, visibility.equals("invite") ? "Код приглашения · " + code
                            : visibility.equals("ranked") && !response.verified() ? "Общий сервис не подтвердил хоста"
                            : "Лобби опубликовано");
                }
                match = response.match();
                blocked = response.blocked();
                disabledClasses = response.disabledClasses() == null ? Set.of() : Set.of(response.disabledClasses());
                roster = response.roster() == null ? Set.of() : Set.of(response.roster());
                if (response.incoming() != null)
                    for (var ticket : response.incoming()) OnlineRelay.IO.execute(() -> accept(server, ticket));
            }));
    }

    private static String mapId(MinecraftServer server) {
        if (AccessControl.get(server.m_129783_()).isB01()) return "b01";
        String id = server.m_129910_().m_5462_().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
        return id.length() > 48 ? id.substring(0, 48) : id.isEmpty() ? "custom" : id;
    }

    private void notice(MinecraftServer server, String text) {
        for (var player : Lockdown.online(server)) if (ownerId.equals(player.m_20148_()))
            Lockdown.sendLobby(player, false, text);
    }

    private void accept(MinecraftServer server, OnlineDirectory.Ticket ticket) {
        Socket local = null;
        OnlineRelay remote = null;
        int port = -1;
        try {
            remote = OnlineRelay.connect(ticket);
            if (closed) throw new IllegalStateException("Room closed");
            local = new Socket();
            local.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0));
            port = local.getLocalPort();
            ADMISSIONS.put(port, new Admission(server, room, ticket.player(), local));
            local.connect(new InetSocketAddress("127.0.0.1", port(server)), 3000);
            final int localPort = port;
            OnlineRelay.bridge(local, remote, () -> ADMISSIONS.remove(localPort));
        } catch (Exception error) {
            ADMISSIONS.remove(port);
            OnlineRelay.close(local);
            OnlineRelay.close(remote);
        }
    }

    private static Admission admission(SocketAddress address) {
        if (!(address instanceof InetSocketAddress ip) || ip.getAddress() == null || !ip.getAddress().isLoopbackAddress()) return null;
        return ADMISSIONS.get(ip.getPort());
    }

    public static boolean validProfile(SocketAddress address, String name) {
        var admission = admission(address);
        return admission == null || admission.name.equalsIgnoreCase(name);
    }

    boolean canJoin(ServerPlayer player) {
        if (player.m_20148_().equals(ownerId)) return true;
        var admission = admission(player.f_8906_.m_264262_());
        return admission != null && admission.server == player.m_20194_() && admission.room == room
                && admission.name.equalsIgnoreCase(name(player));
    }

    boolean canStart(Collection<ServerPlayer> players) {
        if (blocked) return false;
        if (!visibility.equals("ranked")) return true;
        var names = new HashSet<String>();
        return match != null && players.stream().allMatch(player -> canJoin(player) && names.add(name(player)))
                && roster.equals(names);
    }

    void launch(MinecraftServer server, Lockdown.Round round) {
        receipt = UUID.randomUUID().toString();
        if (!visibility.equals("ranked") || match == null) return;
        var names = Lockdown.online(server).stream().filter(p -> round.roles.containsKey(p.m_20148_())).map(OnlineHost::name).toList();
        if (!roster.equals(Set.copyOf(names))) return;
        String id = match;
        started = new RankedLaunch(id, OnlineDirectory.request(Map.of("op", "start", "room", key(), "match", id, "roster", names)));
    }

    void finish(MinecraftServer server, Lockdown.Round round, boolean huntersWon) {
        if (receipt != null && WorldStats.get(server).mode() == WorldStats.Mode.MOD) {
            var rows = round.roles.entrySet().stream().map(entry -> {
                var stats = round.report.player(entry.getKey());
                boolean hunter = entry.getValue().hunter;
                return new Summary(stats.name.toLowerCase(Locale.ROOT), hunter,
                        hunter == huntersWon && !round.abandoned.contains(entry.getKey()), stats.points,
                        stats.kills, stats.completed() + (stats.escaped ? 1 : 0), stats.died, List.copyOf(stats.shopEvents));
            }).toList();
            OnlineDirectory.request(Map.of("op", "settle", "room", key(), "receipt", receipt, "rows", rows));
        }
        receipt = null;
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
        receipt = null;
        var launch = started;
        started = null;
        if (launch != null) launch.request().handle((response, error) -> null)
                .thenCompose(ignored -> OnlineDirectory.request(Map.of("op", "abort", "match", launch.id())));
    }

    private String key() { return owner + "." + room; }

    void close(MinecraftServer server) {
        if (closed) return;
        closed = true;
        for (var player : Lockdown.online(server)) {
            var admission = admission(player.f_8906_.m_264262_());
            if (admission != null && admission.server == server && admission.room == room)
                player.f_8906_.m_9942_(Component.m_237113_("Хост закрыл мир или лобби."));
        }
        OnlineDirectory.request(Map.of("op", "close", "room", key()));
        CompletableFuture.delayedExecutor(500, java.util.concurrent.TimeUnit.MILLISECONDS).execute(() ->
            ADMISSIONS.forEach((port, admission) -> {
                if (admission.server == server && admission.room == room) OnlineRelay.close(admission.local);
            }));
    }
}
