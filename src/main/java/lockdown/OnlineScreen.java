package lockdown;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;

import net.minecraft.network.chat.Component;

final class OnlineScreen {
    private final LobbyScreen parent;
    private net.minecraft.client.gui.Font f_96547_;
    private int bottom;

    private OnlineDirectory.Room[] rooms = {};
    private OnlineDirectory.Leader[] leaders = {};
    private int mode, page, rank, rating, change, left, top, width, rows;
    private boolean searching, ranked, busy, connecting, scoreboard, confirmed;
    private long started, pollAt, deadline;
    private String match, notice = "", draft = "";
    private EditBox invite;
    private boolean inviteOnly, catalog, creating;
    private Runnable retry;
    private long nextCatalog;
    private int generation;

    OnlineScreen(LobbyScreen parent) {
        this.parent = parent;
    }

    void open(boolean rating, boolean code) {
        creating = false;
        connecting = false;
        notice = "";
        inviteOnly = code;
        scoreboard = rating;
        catalog = false;
        page = 0;
        if (OnlineDirectory.configured()) refresh();
        else notice = "Сервис Lockdown ещё не готов.";
    }

    void build(int x, int y, int right, int floor) {
        f_96547_ = Minecraft.m_91087_().f_91062_;
        if (invite != null) draft = invite.m_94155_();
        left = x;
        top = y;
        width = right - left;
        bottom = floor;
        rows = Math.max(1, (bottom - top - 48) / 27);
        int half = (width - 4) / 2;
        if (creating) {
            add(left, top, width, modeLabel(), true, () -> { cycleMode(); parent.rebuildExtras(); });
            add(left, top + 21, half, "Публичное", !busy, () -> host("public"));
            add(left + half + 4, top + 21, half, "По приглашению", !busy, () -> host("invite"));
            add(left, top + 42, half, "Рейтинговое", !busy && !free(), () -> host("ranked"));
            if (!notice.isEmpty() && !busy) add(left + half + 4, top + 42, half, "Локальная игра", true, parent::openLocal);
            add(left, bottom - 18, 68, "Назад", true, parent::backFromOnline);
            return;
        }
        if (!notice.isEmpty() && retry != null && !busy && !notice.equals("Публичных лобби пока нет")) {
            rows = Math.max(1, (bottom - top - 69) / 27);
            add(left, bottom - 40, half, "Повторить", true, retry);
            add(left + half + 4, bottom - 40, half, "Локальная игра", true, parent::openLocal);
        }
        if (connecting || searching) {
            add(left + width - 80, top + 20, 80, "Отмена", true, () -> {
                if (connecting) OnlineClient.cancel();
                connecting = false;
                cancel();
            });
            if (match != null) add(left, top + 44, half, confirmed ? "Подтверждено" : "Подтвердить",
                    !confirmed && !busy, this::accept);
            return;
        }
        if (inviteOnly) {
            int actions = Math.min(140, width / 2);
            int field = width - actions - 6;
            invite = new EditBox(f_96547_, left, top + 20, field, 16, Component.m_237113_("Код приглашения"));
            invite.m_94199_(32);
            invite.m_94144_(draft);
            invite.m_94167_(draft.isEmpty() ? "Код приглашения" : null);
            invite.m_94151_(value -> invite.m_94167_(value.isEmpty() ? "Код приглашения" : null));
            parent.addDirectoryInput(invite);
            add(left + field + 4, top + 20, actions, "Вставить", true, () ->
                    invite.m_94144_(Minecraft.m_91087_().f_91068_.m_90876_().strip()));
            add(left, top + 40, field, "Подключиться", OnlineDirectory.configured(), () -> {
                if (!invite.m_94155_().isBlank()) join("", invite.m_94155_().strip());
            });
            add(left, bottom - 18, 60, "Назад", true, parent::backFromOnline);
            return;
        }
        if (!scoreboard && !catalog) {
            add(left, top, width, modeLabel(), true, () -> { cycleMode(); parent.rebuildExtras(); });
            add(left, top + 22, half, "Найти обычный матч", OnlineDirectory.configured(), () -> search(false));
            add(left + half + 4, top + 22, half, "Найти рейтинговый матч",
                    !free() && OnlineDirectory.configured(), () -> search(true));
            add(left, top + 46, half, "Публичные лобби", true, () -> { catalog = true; page = 0; refresh(); parent.rebuildExtras(); });
            add(left + half + 4, top + 46, half, "Мировой рейтинг", true, () -> {
                scoreboard = true; page = 0; refresh(); parent.rebuildExtras();
            });
            add(left, bottom - 18, 68, "Назад", true, parent::backFromOnline);
            return;
        }
        int count = scoreboard ? leaders.length : rooms.length;
        int last = Math.max(0, (count - 1) / rows);
        page = Math.min(last, page);
        if (!scoreboard) {
            for (int i = page * rows; i < Math.min(rooms.length, (page + 1) * rows); i++) {
                var room = rooms[i];
                boolean watch = room.status().equals("RUNNING") && room.watchable();
                boolean open = room.status().equals("LOBBY") && room.online() < room.capacity() && !room.ranked();
                add(left + width - 85, top + 26 + (i % rows) * 27, 85,
                        watch ? "Наблюдать" : room.ranked() ? "Через очередь" : "Подключиться",
                        !searching && !connecting && room.compat().equals(OnlineDirectory.COMPAT) && (open || watch), () -> join(room.id(), ""));
            }
        }
        int footer = bottom - 18;
        add(left, footer, 50, "Назад", true, () -> {
            if (scoreboard && !catalog && parent.openedFromProfile()) parent.backFromOnline();
            else { scoreboard = false; catalog = false; page = 0; parent.rebuildExtras(); }
        });
        add(left + 54, footer, 23, "‹", page > 0, () -> { page--; parent.rebuildExtras(); });
        add(left + 81, footer, 23, "›", page < last, () -> { page++; parent.rebuildExtras(); });
        add(left + width - 77, footer, 77, "Обновить", OnlineDirectory.configured(), this::refresh);
    }

    void render(GuiGraphics graphics) {
        String header = creating ? "Создать лобби" : inviteOnly ? "Войти по коду" : scoreboard ? "Мировой рейтинг · " + rating + " · место " + (rank == 0 ? "—" : rank)
                + (change == 0 ? "" : " · " + (change > 0 ? "+" : "") + change) : catalog ? "Публичные лобби" : "Поиск матчей";
        line(graphics, header, top - 13, width, LobbyScreen.LIGHT);
        if (creating) {
            line(graphics, notice, top + 65, width, LobbyScreen.MUTED);
            return;
        }
        if (connecting) {
            line(graphics, notice.isBlank() ? "Подключение · e4mc…" : notice, top + 24, width - 85, LobbyScreen.LIGHT);
            return;
        }
        if (searching) {
            long seconds = Math.max(0, (System.currentTimeMillis() - started) / 1000);
            String label = match == null ? "Поиск · " + seconds + " с" : "Матч найден · "
                    + Math.max(0, (deadline - System.currentTimeMillis() + 999) / 1000) + " с";
            line(graphics, label, top + 24, width - 85, LobbyScreen.LIGHT);
            line(graphics, notice, top + 67, width, LobbyScreen.MUTED);
            return;
        }
        if (inviteOnly) {
            line(graphics, notice, top + 63, width, LobbyScreen.MUTED);
            return;
        }
        if (!scoreboard && !catalog) {
            line(graphics, notice, top + 73, width, LobbyScreen.MUTED);
            return;
        }
        line(graphics, notice, top + 4, width, LobbyScreen.MUTED);
        for (int i = page * rows; i < Math.min((scoreboard ? leaders.length : rooms.length), (page + 1) * rows); i++) {
            int y = top + 22 + (i % rows) * 27;
            graphics.m_280509_(left - 3, y, left + width + 3, y + 25, 0xd2171c20);
            if (scoreboard) {
                line(graphics, (i + 1) + ". " + leaders[i].name() + " · " + leaders[i].rating(), y + 8, width, LobbyScreen.LIGHT);
            } else {
                var room = rooms[i];
                String state = switch (room.status()) {
                    case "RUNNING" -> "Идёт раунд";
                    case "COUNTDOWN" -> "Подготовка";
                    case "WRAP_UP" -> "Итоги";
                    default -> "Ожидание";
                };
                line(graphics, room.name() + " · " + room.online() + "/" + room.capacity()
                        + (room.ranked() ? " · Рейтинговое" : ""), y + 3, width - 89, LobbyScreen.LIGHT);
                String storage = switch (room.storage() == null ? "" : room.storage()) {
                    case "MOD" -> "Модовые";
                    case "PLAYER" -> "Пользовательские";
                    case "WORLD" -> "Серверные";
                    default -> "";
                };
                line(graphics, RoundRules.Mode.valueOf(room.mode()).label + " · " + state + " · " + room.version() + " · " + storage,
                        y + 14, width - 89, LobbyScreen.MUTED);
            }
        }

    }

    boolean key(int key, int modifiers) {
        if (!inviteOnly || invite == null || !invite.m_142518_()) return false;
        if (key == 86 && (modifiers & 2) != 0) {
            invite.m_94144_(Minecraft.m_91087_().f_91068_.m_90876_().strip());
            return true;
        }
        if ((key == 257 || key == 335) && !invite.m_94155_().isBlank() && OnlineDirectory.configured()) {
            join("", invite.m_94155_().strip());
            return true;
        }
        return false;
    }

    private void line(GuiGraphics graphics, String text, int y, int maximum, int color) {
        if (maximum > 0) ProfileCard.fit(graphics, f_96547_, text, left, y, maximum, color);
    }

    private void add(int x, int y, int w, String text, boolean enabled, Runnable callback) {
        parent.button(x, y, w, text, enabled, false, callback);
    }

    private RoundRules.Mode selectedMode() { return RoundRules.Mode.values()[mode]; }

    String modeLabel() { return "Режим · " + selectedMode().label; }

    boolean free() { return selectedMode() == RoundRules.Mode.FREE; }

    void selectMode(RoundRules.Mode selected) { mode = selected.ordinal(); }

    void cycleMode() { mode = (mode + 1) % RoundRules.Mode.values().length; }

    private void refresh() {
        retry = this::refresh;
        nextCatalog = System.nanoTime() + 15_000_000_000L;
        call(OnlineDirectory.request(Map.of("op", "catalog")), response -> {
            rooms = response.rooms() == null ? new OnlineDirectory.Room[0] : Arrays.stream(response.rooms())
                    .filter(room -> room != null && Arrays.stream(RoundRules.Mode.values()).anyMatch(m -> m.name().equals(room.mode())))
                    .toArray(OnlineDirectory.Room[]::new);
            leaders = response.leaders() == null ? new OnlineDirectory.Leader[0] : response.leaders();
            rating = response.rating();
            rank = response.rank();
            change = response.change();
            notice = rooms.length == 0 && !scoreboard ? "Публичных лобби пока нет" : "";
        });
    }

    void search(boolean rated) {
        retry = () -> search(rated);
        if (rated && selectedMode() == RoundRules.Mode.FREE) mode = RoundRules.Mode.STANDARD.ordinal();
        searching = true;
        ranked = rated;
        started = System.currentTimeMillis();
        match = null;
        confirmed = false;
        pollAt = 0;
        notice = "";
        parent.rebuildExtras();
    }

    void tick() {
        if (catalog && !busy && !connecting && !searching && System.nanoTime() >= nextCatalog) refresh();
        if (!searching || busy || connecting || System.nanoTime() < pollAt) return;
        pollAt = System.nanoTime() + (match == null ? 5_000_000_000L : 1_500_000_000L);
        call(OnlineDirectory.request(Map.of("op", ranked && match != null ? "status" : "search",
                "mode", selectedMode().name(), "ranked", ranked, "compat", OnlineDirectory.COMPAT)), this::searchStatus);
    }

    private void searchStatus(OnlineDirectory.Response response) {
        if (!searching) return;
        if (response.maintenance()) {
            connectionError("Lockdown · Техническое обслуживание");
            return;
        }
        if (response.connect() != null) {
            connect(response.connect());
            return;
        }
        match = response.match();
        confirmed = response.confirmed();
        deadline = response.deadline();
        if (response.since() > 0) started = response.since();
        if (response.ready()) {
            connecting = true;
            notice = "Lockdown · Подтверждение состава…";
            OnlineDirectory.request(Map.of("op", "connect", "match", match))
                    .whenComplete((result, error) -> Minecraft.m_91087_().execute(() -> {
                        if (!searching || !connecting) return;
                        connecting = false;
                        if (error == null && result.connect() != null) connect(result.connect());
                        else connectionError("Lockdown · Бронирование недоступно");
                    }));
        }
    }

    private void accept() {
        if (match != null) call(OnlineDirectory.request(Map.of("op", "accept", "match", match)), this::searchStatus);
    }

    private void cancel() {
        generation++;
        busy = false;
        connecting = false;
        searching = false;
        match = null;
        notice = "";
        OnlineDirectory.request(Map.of("op", "cancel"));
        parent.rebuildExtras();
    }

    private void join(String room, String code) {
        retry = () -> join(room, code);
        connecting = true;
        notice = "Lockdown · Проверка доступа…";
        OnlineClient.join(parent, room, code, false, this::connectionError);
        parent.rebuildExtras();
    }

    private void connect(OnlineDirectory.Ticket ticket) {
        searching = false;
        connecting = true;
        notice = "Подключение · e4mc…";
        OnlineClient.connect(parent, ticket, this::connectionError);
        parent.rebuildExtras();
    }

    void connectionError(String error) {
        connecting = false;
        searching = false;
        notice = error;
        parent.rebuildExtras();
    }

    void create() {
        generation++;
        busy = false;
        connecting = false;
        creating = true;
        inviteOnly = catalog = scoreboard = false;
        notice = "";
        retry = null;
    }

    private void host(String visibility) {
        notice = "Lockdown · Проверка профиля…";
        retry = () -> host(visibility);
        call(OnlineDirectory.request(Map.of("op", "catalog")), response -> {
            if (response.maintenance()) {
                notice = "Lockdown · Техническое обслуживание";
            } else if (visibility.equals("ranked") && !response.verified()) {
                notice = "Lockdown · Для рейтинга нужен проверенный хост";
            } else parent.host(selectedMode(), visibility);
        });
    }

    private void call(CompletableFuture<OnlineDirectory.Response> request, Consumer<OnlineDirectory.Response> success) {
        busy = true;
        int operation = ++generation;
        request.whenComplete((response, failure) -> Minecraft.m_91087_().execute(() -> {
            if (generation != operation) return;
            busy = false;
            if (Minecraft.m_91087_().f_91080_ != parent) return;
            if (failure == null && response != null) {
                notice = "";
                success.accept(response);
            } else {
                var cause = DirectoryHttp.cause(failure);
                searching = false;
                notice = "Lockdown · " + (cause instanceof DirectoryHttp.ServiceError || cause instanceof IllegalStateException
                        ? cause.getMessage() : "Сервис недоступен");
            }
            parent.rebuildExtras();
        }));
    }

    boolean back() {
        if (searching || connecting) { leave(); parent.rebuildExtras(); return true; }
        if (catalog || scoreboard && !parent.openedFromProfile()) {
            catalog = false;
            scoreboard = false;
            page = 0;
            parent.rebuildExtras();
            return true;
        }
        return false;
    }

    void leave() {
        generation++;
        busy = false;
        if (connecting) OnlineClient.cancel();
        connecting = false;
        if (searching) cancel();
    }

    void resume() {
        retry = this::resume;
        connecting = true;
        parent.rebuildExtras();
        MatchReturn.resume(parent, this::connectionError);
    }

    void returned() {
        if (connecting) {
            connecting = false;
            notice = "";
        }
    }

    void failedConnection(String message) {
        connecting = false;
        searching = false;
        notice = (message.startsWith("Lockdown") ? "" : "e4mc · ") + message;
        if (retry == null) retry = this::refresh;
    }
}
