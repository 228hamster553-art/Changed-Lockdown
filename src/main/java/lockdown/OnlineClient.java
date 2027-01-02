package lockdown;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

final class OnlineClient {
    private static String address, room;
    private static int pending;

    static void cancel() { pending++; }

    static String room(String target) { return target.equals(address) ? room : null; }

    static void join(Screen parent, String room, String code, boolean resume, Consumer<String> error) {
        int request = ++pending;
        OnlineDirectory.join(room, code, resume).whenComplete((ticket, failure) ->
            Minecraft.m_91087_().execute(() -> {
                if (pending != request || Minecraft.m_91087_().f_91080_ != parent) return;
                if (failure != null) {
                    var cause = DirectoryHttp.cause(failure);
                    error.accept("Lockdown · " + (cause instanceof DirectoryHttp.ServiceError
                            ? cause.getMessage() : "Сервис недоступен"));
                } else connect(parent, ticket, error);
            }));
    }

    static void connect(Screen parent, OnlineDirectory.Ticket ticket, Consumer<String> error) {
        if (ticket.pending()) {
            waitForHost(parent, ticket.id(), error, ++pending, System.nanoTime() + 20_000_000_000L);
            return;
        }
        if (ticket.local()) {
            if (parent instanceof LobbyScreen lobby) lobby.backToPlay();
            return;
        }
        if (!OnlineTunnel.valid(ticket.address())) {
            error.accept("e4mc · Некорректный адрес комнаты");
            return;
        }
        address = ticket.address();
        room = ticket.id();
        ServerBrowser.connectTo(parent, ticket.name(), address, -1);
    }

    private static void waitForHost(Screen parent, String room, Consumer<String> error, int request, long deadline) {
        var client = Minecraft.m_91087_();
        java.util.concurrent.CompletableFuture.delayedExecutor(2, java.util.concurrent.TimeUnit.SECONDS).execute(() ->
            OnlineDirectory.request(java.util.Map.of("op", "admission", "room", room), OnlineDirectory.Ticket.class)
                .whenComplete((ticket, failure) -> client.execute(() -> {
                    if (pending != request || client.f_91080_ != parent) return;
                    if (failure != null || ticket == null) error.accept("Lockdown · Комната недоступна");
                    else if (!ticket.pending()) connect(parent, ticket, error);
                    else if (System.nanoTime() >= deadline) error.accept("e4mc · Хост не подтвердил подключение");
                    else waitForHost(parent, room, error, request, deadline);
                })));
    }

    private OnlineClient() {}
}
