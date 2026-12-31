package lockdown;

import java.io.IOException;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;

final class ServerBrowser {
    private static int pendingRoom = -1;
    private static String pendingAddress;
    private static long pendingUntil;
    private final LobbyScreen owner;
    private List<ServerDirectory.Entry> entries = List.of();
    private List<String> favorites = ServerDirectory.favorites();
    private boolean loading, loaded, error, empty;
    private int page, x, top, width;
    private String addressDraft = "", notice = "";
    private EditBox address;
    private List<ServerDirectory.Entry> visible = List.of();

    ServerBrowser(LobbyScreen owner) { this.owner = owner; }

    void reset() { page = 0; notice = ""; }

    void refresh() {
        String url = ServerDirectory.url();
        if (loading || url.isBlank()) return;
        loading = true;
        error = false;
        owner.rebuildExtras();
        DirectoryHttp.request(DirectoryHttp.endpoint(url, "/v1/servers"), "", null, 512 * 1024)
                .thenApply(raw -> DirectoryHttp.JSON.fromJson(raw, ServerDirectory.Entry[].class))
                .whenComplete((rows, failure) -> Minecraft.m_91087_().execute(() -> {
                    loading = false;
                    loaded = true;
                    error = failure != null || rows == null;
                    entries = error ? List.of() : Arrays.stream(rows).filter(Objects::nonNull)
                            .filter(row -> ServerDirectory.validAddress(row.address()))
                            .filter(row -> row.name() != null && row.mode() != null && row.status() != null && row.version() != null && row.protocol() != null)
                            .limit(500).toList();
                    if (Minecraft.m_91087_().f_91080_ == owner) owner.rebuildExtras();
                }));
    }

    void build(boolean saved, int left, int top, int right, int bottom) {
        this.x = left;
        this.top = top;
        this.width = right - left;
        if (address != null) addressDraft = address.m_94155_();
        var font = Minecraft.m_91087_().f_91062_;
        address = null;
        if (saved) {
            address = new EditBox(font, left, top + 1, width - 70, 17, Component.m_237113_("Адрес сервера"));
            address.m_94199_(255);
            address.m_94144_(addressDraft);
            owner.addDirectoryInput(address);
            control(right - 66, top, 66, "Сохранить", true, false, this::save);
        } else {
            control(left, top, width - 77, "Показывать пустые", true, empty, () -> {
                empty = !empty;
                page = 0;
                owner.rebuildExtras();
            });
            control(right - 73, top, 73, "Обновить", !loading && !ServerDirectory.url().isBlank(), false, this::refresh);
        }
        List<ServerDirectory.Entry> filtered;
        if (saved) {
            var byAddress = new HashMap<String, ServerDirectory.Entry>();
            entries.forEach(entry -> byAddress.put(entry.address().toLowerCase(Locale.ROOT), entry));
            filtered = favorites.stream().map(addr -> byAddress.getOrDefault(addr.toLowerCase(Locale.ROOT),
                    new ServerDirectory.Entry(addr, addr, -1, 0, "—", "Подключение по адресу", "", "", -1, "", ""))).toList();
        } else filtered = entries.stream().filter(row -> empty || row.online() > 0).toList();
        int perPage = Math.max(1, (bottom - top - 48) / 44);
        int maxPage = Math.max(0, (filtered.size() - 1) / perPage);
        page = Math.min(page, maxPage);
        visible = filtered.subList(page * perPage, Math.min(filtered.size(), (page + 1) * perPage));
        for (int i = 0; i < visible.size(); i++) {
            var row = visible.get(i);
            int y = top + 25 + i * 44;
            boolean usable = row.protocol().isBlank() || row.compatible();
            boolean watching = row.watchRoom() >= 0 && row.status().equals("Идёт раунд");
            int action = Math.min(92, width / 2);
            int controls = right - action - 3;
            String dependencies = row.dependencies();
            control(controls, y + 23, action, !dependencies.isEmpty() ? "Зависимости" :
                            !usable ? "Скачать и перезапустить" : watching ? "Наблюдать" : "Подключиться",
                    true, false, () -> {
                        if (dependencies.isEmpty()) connect(row);
                        else {
                            notice = "Требуются " + dependencies;
                            owner.rebuildExtras();
                        }
                    });
            if (saved) control(controls - 20, y + 23, 17, "×", true, false, () -> remove(row.address()));
            else if (!favorites.contains(row.address())) control(controls - 20, y + 23, 17, "+", true, false, () -> add(row.address()));
        }
        if (maxPage > 0) {
            control(left, bottom - 17, 26, "‹", page > 0, false, () -> {
                page--;
                owner.rebuildExtras();
            });
            control(left + 30, bottom - 17, 26, "›", page < maxPage, false, () -> {
                page++;
                owner.rebuildExtras();
            });
        }
    }

    void render(GuiGraphics g, boolean saved) {
        var font = Minecraft.m_91087_().f_91062_;
        if (saved && address != null && address.m_94155_().isEmpty() && !address.m_142518_())
            ProfileCard.fit(g, font, "Адрес сервера", x + 5, top + 6, width - 80, LobbyScreen.MUTED);
        if (!notice.isEmpty() || visible.isEmpty()) {
            String message = !notice.isEmpty() ? notice : saved ? "Добавьте сервер по адресу"
                    : ServerDirectory.url().isBlank() ? "Адрес общего каталога не настроен"
                    : loading || !loaded ? "Загрузка…" : error ? "Каталог недоступен" : "Серверов нет";
            int messageY = visible.isEmpty() ? top + 28 : top - 8;
            ProfileCard.fit(g, font, message, x + 4, messageY, width - 9, LobbyScreen.MUTED);
            if (visible.isEmpty()) return;
        }
        for (int i = 0; i < visible.size(); i++) {
            var row = visible.get(i);
            int y = top + 25 + i * 44;
            g.m_280509_(x, y, x + width, y + 41, 0xd2171c20);
            String online = row.online() < 0 ? "" : row.online() + "/" + row.capacity();
            int numberWidth = font.m_92895_(online);
            ProfileCard.fit(g, font, row.name(), x + 4, y + 3, width - numberWidth - 13, LobbyScreen.LIGHT);
            g.m_280056_(font, online, x + width - numberWidth - 5, y + 3, LobbyScreen.LIGHT, false);
            String info = row.version().isEmpty() ? "Версия неизвестна" : row.version() + (row.compatible() ? " · совместима" : " · несовместима");
            String details = row.status() + (row.mode().equals("—") ? "" : " · " + row.mode());
            ProfileCard.fit(g, font, details, x + 4, y + 14, width - 8, LobbyScreen.MUTED);
            ProfileCard.fit(g, font, info, x + 4, y + 27, width - Math.min(92, width / 2) - 31, LobbyScreen.MUTED);
        }
    }

    boolean submit() {
        if (address == null || !address.m_142518_()) return false;
        save();
        return true;
    }

    private void save() { if (address != null) add(address.m_94155_().strip()); }

    private void add(String value) {
        notice = "";
        if (!ServerDirectory.validAddress(value)) notice = "Проверьте адрес";
        else if (favorites.stream().anyMatch(value::equalsIgnoreCase)) notice = "Адрес уже сохранён";
        else if (favorites.size() >= 100) notice = "Достигнут лимит в 100 серверов";
        else {
            var next = new ArrayList<>(favorites);
            next.add(value);
            persist(next);
            if (address != null && notice.isEmpty()) address.m_94144_("");
        }
        owner.rebuildExtras();
    }

    private void remove(String value) {
        persist(favorites.stream().filter(addr -> !addr.equalsIgnoreCase(value)).toList());
        owner.rebuildExtras();
    }

    private void persist(List<String> next) {
        try {
            ServerDirectory.favorites(next);
            favorites = List.copyOf(next);
            notice = "";
        } catch (IOException e) { notice = "Не удалось сохранить список"; }
    }

    private void control(int x, int y, int width, String text, boolean enabled, boolean active, Runnable action) {
        ((LobbyScreen.FlatButton) owner.button(x, y, width, text, enabled, active, action)).fit = true;
    }

    private void connect(ServerDirectory.Entry row) {
        if (!row.protocol().isBlank() && !row.compatible()) {
            ModUpdates.require(owner, row.version(), row.address());
            return;
        }
        connectTo(owner, row.name(), row.address(), row.status().equals("Идёт раунд") ? row.watchRoom() : -1);
    }

    static void connectTo(net.minecraft.client.gui.screens.Screen parent, String name, String target, int watchRoom) {
        var client = Minecraft.m_91087_();
        pendingRoom = watchRoom;
        pendingAddress = target;
        pendingUntil = System.nanoTime() + 90_000_000_000L;
        var back = client.f_91073_ == null ? parent : new LobbyScreen(new net.minecraft.client.gui.screens.TitleScreen());
        if (client.f_91073_ != null) {
            MatchReturn.leaving();
            client.f_91073_.m_7462_();
            if (client.m_91092_() != null) client.m_91320_(new GenericDirtMessageScreen(Component.m_237113_("Сохранение мира…")));
            else client.m_91399_();
        }
        var address = ServerAddress.m_171864_(target);
        boolean loopback = Set.of("localhost", "127.0.0.1", "::1", "[::1]").contains(address.m_171863_());
        ConnectScreen.m_278792_(back, client, address, new ServerData(name, target, loopback), false);
    }

    static void watchOnJoin(Minecraft client, LobbyProtocol.State state) {
        if (pendingRoom < 0 || System.nanoTime() > pendingUntil) return;
        var server = client.m_91089_();
        if (server == null || !server.f_105363_.equalsIgnoreCase(pendingAddress)) return;
        for (var room : state.rooms()) if (room.id() == pendingRoom && room.watchable()) {
            pendingRoom = -1;
            HealthSync.request(LobbyProtocol.Action.JOIN, room.id(), "");
            break;
        }
    }

    static boolean essential() { return ModList.get().isLoaded("essential"); }

    static void openEssential(LobbyScreen parent) {
        try {
            Class<?> command = Class.forName("gg.essential.commands.impl.CommandMcFriends");
            command.getMethod("handle").invoke(command.getConstructor().newInstance());
        } catch (ReflectiveOperationException | LinkageError ignored) {
            Minecraft.m_91087_().m_91152_(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(parent));
        }
    }
}
