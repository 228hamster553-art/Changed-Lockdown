package lockdown;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

final class OnlineClient {
    private static String bridgeAddress, room;
    private static volatile int pending;

    static void cancel() { pending++; }

    static boolean publish() {
        var server = Minecraft.m_91087_().m_91092_();
        return server != null && OnlineDirectory.configured() && OnlineHost.listen(server);
    }

    static String room(String address) { return address.equals(bridgeAddress) ? room : null; }

    static void join(Screen parent, String room, String code, boolean resume, Consumer<String> error) {
        int request = ++pending;
        OnlineDirectory.join(room, code, resume).whenComplete((ticket, failure) ->
            Minecraft.m_91087_().execute(() -> {
                if (pending != request || Minecraft.m_91087_().f_91080_ != parent) return;
                if (failure != null) {
                    error.accept(resume ? "Лобби недоступно. Возможно, хост закрыл мир." : "Подключение отклонено. Проверьте код, версию и свободные места.");
                } else connect(parent, ticket, error);
            }));
    }

    static void connect(Screen parent, OnlineDirectory.Ticket ticket, Consumer<String> error) {
        var client = Minecraft.m_91087_();
        int request = ++pending;
        if (ticket.local()) {
            client.m_91152_(new LobbyScreen());
            return;
        }
        OnlineRelay.IO.execute(() -> {
            OnlineRelay relay = null;
            ServerSocket local = null;
            try {
                relay = OnlineRelay.connect(ticket);
                local = listener();
                local.setSoTimeout(20000);
                String address = "127.0.0.1:" + local.getLocalPort();
                client.execute(() -> {
                    if (pending != request || client.f_91080_ != parent) return;
                    bridgeAddress = address;
                    room = ticket.id();
                    ServerBrowser.connectTo(parent, ticket.name(), address, -1);
                });
                Socket minecraft = local.accept();
                OnlineRelay.bridge(minecraft, relay, () -> {});
                relay = null;
            } catch (Exception failure) {
                client.execute(() -> {
                    if (pending == request) error.accept("Ретранслятор недоступен или хост закрыл мир.");
                });
            } finally {
                OnlineRelay.close(local);
                OnlineRelay.close(relay);
            }
        });
    }

    private static ServerSocket listener() throws IOException {
        var socket = new ServerSocket();
        try {
            socket.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 1);
            return socket;
        } catch (IOException error) {
            OnlineRelay.close(socket);
            throw error;
        }
    }

    private OnlineClient() {}
}
