package lockdown;

import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

final class OnlineDirectory {
    record Room(String id, String name, String mode, String version, String compat, int online,
                int capacity, String status, boolean watchable, boolean ranked, String storage) {}
    record Ticket(String id, String name, String ticket, String relay, int port, boolean tls, boolean local,
                  String player, boolean websocket) {}
    record Leader(String name, int rating) {}
    record Response(Room[] rooms, Ticket connect, Ticket[] incoming, String code, String match, String[] roster,
                    boolean verified, boolean waiting, boolean ready, boolean confirmed, long since, long deadline,
                    int rating, int rank, int change, Leader[] leaders,
                    boolean maintenance, boolean blocked, String[] disabledClasses) {}

    static final String COMPAT = HealthSync.VERSION + "_" + DirectoryHttp.VERSION + "_"
            + DirectoryHttp.installed("changed") + "_" + DirectoryHttp.installed("changed_addon");

    record Access(String url, String token, boolean automatic) {}
    interface Login {
        CompletableFuture<Access> access(String explicit);
        void invalidate(Access access);
        void unreachable(Access access);
    }

    private static volatile Login login;
    private static volatile long lastOnline;
    static void enableLogin(Login provider) { login = provider; }
    static boolean validToken(String value) { return value != null && value.matches("[A-Za-z0-9_-]{32,128}"); }

    static boolean configured() {
        return login != null || legacyConfigured();
    }

    static boolean readyToPublish() {
        return legacyConfigured() || lastOnline != 0 && System.nanoTime() - lastOnline < 30_000_000_000L;
    }

    private static boolean legacyConfigured() {
        return !ServerDirectory.configuredUrl().isBlank() && validToken(token());
    }

    private static String token() {
        try { return Files.readString(DirectoryHttp.file("online-token.txt")).strip(); }
        catch (java.io.IOException ignored) { return ""; }
    }

    private static CompletableFuture<Access> access() {
        String explicit = ServerDirectory.configuredUrl();
        if (!explicit.isEmpty()) {
            String legacy = token();
            if (validToken(legacy)) return CompletableFuture.completedFuture(new Access(explicit, legacy, false));
        }
        var provider = login;
        if (provider != null) return provider.access(explicit);
        return CompletableFuture.failedFuture(new IllegalStateException("Настройте адрес сервиса и токен"));
    }

    static CompletableFuture<Response> request(Map<String, ?> body) {
        return request(body, Response.class);
    }

    static <T> CompletableFuture<T> request(Object body, Class<T> type) {
        return request(body, type, 256 * 1024);
    }

    private static <T> CompletableFuture<T> request(Object body, Class<T> type, int maximum) {
        return access().thenCompose(credentials -> send(credentials, body, maximum)
                .exceptionallyCompose(error -> {
                    Throwable cause = DirectoryHttp.cause(error);
                    var provider = login;
                    if (credentials.automatic() && provider != null
                            && (!(cause instanceof DirectoryHttp.ServiceError status) || status.status >= 500))
                        provider.unreachable(credentials);
                    if (!credentials.automatic() || provider == null
                            || !(cause instanceof DirectoryHttp.ServiceError status) || status.status != 401)
                        return CompletableFuture.failedFuture(error);
                    provider.invalidate(credentials);
                    return access().thenCompose(refreshed -> send(refreshed, body, maximum));
                })).thenApply(raw -> {
                    lastOnline = System.nanoTime();
                    return DirectoryHttp.JSON.fromJson(raw, type);
                });
    }

    private static CompletableFuture<String> send(Access credentials, Object body, int maximum) {
        return DirectoryHttp.request(DirectoryHttp.endpoint(credentials.url(), "/v2/online"),
                credentials.token(), body, maximum);
    }

    static CompletableFuture<Ticket> join(String room, String code, boolean resume) {
        return request(Map.of("op", "join", "room", room, "code", code, "resume", resume, "compat", COMPAT),
                Ticket.class, 16384);
    }

    private OnlineDirectory() {}
}
