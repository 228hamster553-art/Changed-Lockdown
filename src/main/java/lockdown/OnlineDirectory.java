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

    static boolean configured() {
        return !ServerDirectory.url().isBlank() && token().matches("[A-Za-z0-9_-]{32,128}");
    }

    static String token() {
        try { return Files.readString(DirectoryHttp.file("online-token.txt")).strip(); }
        catch (java.io.IOException ignored) { return ""; }
    }

    static CompletableFuture<Response> request(Map<String, ?> body) {
        return request(body, Response.class);
    }

    static <T> CompletableFuture<T> request(Map<String, ?> body, Class<T> type) {
        if (!configured()) return CompletableFuture.failedFuture(new IllegalStateException("Настройте адрес сервиса и токен"));
        return DirectoryHttp.request(DirectoryHttp.endpoint(ServerDirectory.url(), "/v2/online"), token(), body, 256 * 1024)
                .thenApply(raw -> DirectoryHttp.JSON.fromJson(raw, type));
    }

    static CompletableFuture<Ticket> join(String room, String code, boolean resume) {
        return requestTicket(Map.of("op", "join", "room", room, "code", code, "resume", resume, "compat", COMPAT));
    }

    private static CompletableFuture<Ticket> requestTicket(Map<String, ?> body) {
        if (!configured()) return CompletableFuture.failedFuture(new IllegalStateException("Настройте адрес сервиса и токен"));
        return DirectoryHttp.request(DirectoryHttp.endpoint(ServerDirectory.url(), "/v2/online"), token(), body, 16384)
                .thenApply(raw -> DirectoryHttp.JSON.fromJson(raw, Ticket.class));
    }

    private OnlineDirectory() {}
}
