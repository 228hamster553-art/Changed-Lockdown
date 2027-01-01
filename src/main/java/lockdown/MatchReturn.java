package lockdown;

import java.io.IOException;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

final class MatchReturn {
    private record Saved(String address, String name, int room, String mode, String version, long deadline, String relayRoom) {}
    private static Saved saved;
    private static MatchTicket ticket;
    private static boolean initialized, intentional;
    private static String address, name;
    private static java.nio.file.Path file() { return DirectoryHttp.file("return.json"); }

    static void received(MatchTicket current) {
        var client = Minecraft.m_91087_();
        var server = client.m_91089_();
        if (server == null || !ServerDirectory.validAddress(server.f_105363_)) return;
        address = server.f_105363_;
        name = server.f_105362_;
        if (name == null || name.isBlank()) name = address;
        ticket = current.room() < 0 ? null : current;
        intentional = false;
        load();
        if (saved != null && (saved.address.equalsIgnoreCase(address)
                || saved.relayRoom != null && saved.relayRoom.equals(OnlineClient.room(address)))) clear();
        if (current.room() >= 0 && HealthSync.lobby.canWatch() && client.f_91080_ == null)
            client.m_91152_(new LobbyScreen(LobbyScreen.Page.WATCH));
    }

    static void leaving() { intentional = true; }

    static void disconnected() {
        if (ticket != null && !intentional && address != null) {
            saved = new Saved(address, name, ticket.room(), ticket.mode(), ticket.version(),
                    System.currentTimeMillis() + ReturnSeat.SECONDS * 1000L, OnlineClient.room(address));
            initialized = true;
            try { DirectoryHttp.save(file(), DirectoryHttp.JSON.toJson(saved)); } catch (IOException ignored) {}
        }
        ticket = null;
        address = null;
        intentional = false;
    }

    private static void load() {
        if (initialized) return;
        initialized = true;
        try {
            var value = DirectoryHttp.JSON.fromJson(Files.readString(file()), Saved.class);
            if (value != null && ServerDirectory.validAddress(value.address) && value.name != null
                    && value.mode != null && value.version != null && value.room >= 0) saved = value;
        } catch (IOException | RuntimeException ignored) {}
    }

    private static void clear() {
        saved = null;
        try { Files.deleteIfExists(file()); } catch (IOException ignored) {}
    }

    static int remaining() {
        load();
        return saved == null ? 0 : (int) Math.max(0, Math.min(ReturnSeat.SECONDS,
                (saved.deadline - System.currentTimeMillis() + 999L) / 1000L));
    }

    static String countdown() {
        int seconds = remaining();
        return seconds > 0 ? "Место сохранено · " + seconds + " с" : "Срок возврата истёк";
    }

    static void add(net.minecraftforge.client.event.ScreenEvent.Init.Post event, Screen parent) {
        load();
        if (saved == null || !(parent instanceof TitleScreen)) return;
        int w = Math.min(244, parent.f_96543_ - 16);
        int x = parent.f_96543_ - w - 8;
        var button = new LobbyScreen.FlatButton(x, 8, w, "Вернуться в матч", true, () -> {
            if (saved == null) return;
            if (saved.relayRoom != null) {
                OnlineClient.join(parent, saved.relayRoom, "", true, error ->
                    Minecraft.m_91087_().m_91152_(new net.minecraft.client.gui.screens.DisconnectedScreen(
                            parent, net.minecraft.network.chat.Component.m_237113_("Возврат в матч"),
                            net.minecraft.network.chat.Component.m_237113_(error))));
                return;
            }
            if (!DirectoryHttp.VERSION.equals(saved.version)) {
                ModUpdates.require(parent, saved.version, saved.address);
                return;
            }
            ServerBrowser.connectTo(parent, saved.name, saved.address, -1);
        });
        button.fit = true;
        event.addListener(button);
        event.addListener(new LobbyScreen.FlatButton(x + w - 18, 30, 18, "×", false, () -> {
            clear();
            Minecraft.m_91087_().m_91152_(parent);
        }));
        button.matchReturn = true;
    }

    static String button() { return remaining() > 0 ? "Вернуться в матч" : "Наблюдать или войти в лобби"; }
    static String details() { return saved == null ? "" : saved.name + " · " + saved.mode + " · " + countdown(); }

    private MatchReturn() {}
}
