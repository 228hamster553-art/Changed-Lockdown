package lockdown;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

final class OnlineDirectory {
    record Room(String id, String name, String mode, String version, String compat, int online,
                int capacity, String status, boolean watchable, boolean ranked, String storage) {}
    record Ticket(String id, String name, String address, boolean local, String player, String uuid, boolean pending) {}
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
    static void enableLogin(Login provider) { login = provider; }
    static boolean validToken(String value) { return value != null && value.matches("[A-Za-z0-9_-]{32,128}"); }

    static boolean configured() { return login != null; }

    private static CompletableFuture<Access> access() {
        String explicit = System.getProperty("lockdown.directory", "");
        var provider = login;
        if (provider != null) return provider.access(explicit);
        return CompletableFuture.failedFuture(new IllegalStateException("Сервис Lockdown ещё не готов"));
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
