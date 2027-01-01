package lockdown;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class OnlineScreen extends Screen {
    private final Screen parent;
    private OnlineDirectory.Room[] rooms = {};
    private OnlineDirectory.Leader[] leaders = {};
    private int mode, page, rank, rating, change, left, top, width, rows;
    private boolean searching, ranked, busy, connecting, scoreboard, confirmed;
    private long started, pollAt, deadline;
    private String match, notice = "", draft = "";
    private EditBox invite;

    OnlineScreen(Screen parent) {
        super(Component.m_237113_("Публичные лобби"));
        this.parent = parent;
        if (OnlineDirectory.configured()) refresh();
        else notice = "Укажите адрес сервиса и токен в конфиге.";
    }

    @Override protected void m_7856_() { layout(); }

    private void layout() {
        if (invite != null) draft = invite.m_94155_();
        m_169413_();
        width = Math.min(440, f_96543_ - 16);
        left = (f_96543_ - width) / 2;
        top = 29;
        rows = Math.max(1, (f_96544_ - 142) / 27);
        int half = (width - 4) / 2;
        add(left, top, half, "Каталог", true, () -> { scoreboard = false; page = 0; refresh(); layout(); });
        add(left + half + 4, top, half, "Мировой рейтинг", true, () -> { scoreboard = true; refresh(); layout(); });
        add(left, top + 20, width, "Режим · " + selectedMode().label, !searching, () -> {
            mode = (mode + 1) % RoundRules.Mode.values().length;
            layout();
        });
        add(left, top + 40, half, "Найти обычный матч", !searching && OnlineDirectory.configured(),
                () -> search(false));
        add(left + half + 4, top + 40, half, "Найти рейтинговый матч",
                !searching && selectedMode() != RoundRules.Mode.FREE && OnlineDirectory.configured(), () -> search(true));
        if (searching) {
            add(left + width - 80, top + 61, 80, "Отмена", !connecting, this::cancel);
            if (match != null) add(left + width - 174, top + 61, 89, confirmed ? "Подтверждено" : "Подтвердить",
                    !confirmed && !busy, this::accept);
        } else {
            invite = new EditBox(f_96547_, left, top + 62, width - 96, 16, Component.m_237113_("Код приглашения"));
            invite.m_94199_(32);
            invite.m_94144_(draft);
            m_142416_(invite);
            add(left + width - 91, top + 61, 91, "Войти по коду", !connecting && OnlineDirectory.configured(), () -> {
                if (!invite.m_94155_().isBlank()) join("", invite.m_94155_().strip());
            });
        }
        if (searching) invite = null;
        int count = scoreboard ? leaders.length : rooms.length;
        int last = Math.max(0, (count - 1) / rows);
        page = Math.min(last, page);
        if (!scoreboard) {
            for (int i = page * rows; i < Math.min(rooms.length, (page + 1) * rows); i++) {
                var room = rooms[i];
                boolean watch = room.status().equals("RUNNING") && room.watchable();
                boolean open = room.status().equals("LOBBY") && room.online() < room.capacity() && !room.ranked();
                add(left + width - 85, top + 99 + (i % rows) * 27, 85,
                        watch ? "Наблюдать" : room.ranked() ? "Через очередь" : "Подключиться",
                        !searching && !connecting && room.compat().equals(OnlineDirectory.COMPAT) && (open || watch), () -> join(room.id(), ""));
            }
        }
        int bottom = f_96544_ - 20;
        add(left, bottom, 50, "Назад", true, this::m_7379_);
        add(left + 54, bottom, 23, "‹", page > 0, () -> { page--; layout(); });
        add(left + 81, bottom, 23, "›", page < last, () -> { page++; layout(); });
        add(left + width - 77, bottom, 77, "Обновить", OnlineDirectory.configured(), this::refresh);
    }

    @Override public void m_88315_(GuiGraphics graphics, int mx, int my, float tick) {
        m_280273_(graphics);
        String header = scoreboard ? "Мировой рейтинг · " + rating + " · место " + (rank == 0 ? "—" : rank)
                + (change == 0 ? "" : " · " + (change > 0 ? "+" : "") + change) : "Публичные лобби";
        line(graphics, header, 11, width, LobbyScreen.LIGHT);
        if (searching) {
            long seconds = Math.max(0, (System.currentTimeMillis() - started) / 1000);
            String label = match == null ? "Поиск · " + seconds + " с" : "Матч найден · "
                    + Math.max(0, (deadline - System.currentTimeMillis() + 999) / 1000) + " с";
            line(graphics, label, top + 66, width - 176, LobbyScreen.LIGHT);
        } else if (invite != null && invite.m_94155_().isBlank() && !invite.m_142518_()) {
            ProfileCard.fit(graphics, f_96547_, "Код приглашения", left + 4, top + 66, width - 105, LobbyScreen.MUTED);
        }
        line(graphics, notice, top + 83, width, LobbyScreen.MUTED);
        for (int i = page * rows; i < Math.min((scoreboard ? leaders.length : rooms.length), (page + 1) * rows); i++) {
            int y = top + 95 + (i % rows) * 27;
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
                line(graphics, RoundRules.Mode.valueOf(room.mode()).label + " · " + state + " · " + room.version(),
                        y + 14, width - 89, LobbyScreen.MUTED);
            }
        }
        super.m_88315_(graphics, mx, my, tick);
    }

    private void line(GuiGraphics graphics, String text, int y, int maximum, int color) {
        if (maximum > 0) ProfileCard.fit(graphics, f_96547_, text, left, y, maximum, color);
    }

    private void add(int x, int y, int w, String text, boolean enabled, Runnable callback) {
        var button = new LobbyScreen.FlatButton(x, y, w, text, enabled, callback);
        button.f_93623_ = enabled;
        button.fit = true;
        m_142416_(button);
    }

    private RoundRules.Mode selectedMode() { return RoundRules.Mode.values()[mode]; }

    private void refresh() {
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

    private void search(boolean rated) {
        searching = true;
        ranked = rated;
        started = System.currentTimeMillis();
        match = null;
        confirmed = false;
        pollAt = 0;
        notice = "";
        layout();
    }

    @Override public void m_86600_() {
        if (!searching || busy || connecting || System.nanoTime() < pollAt) return;
        pollAt = System.nanoTime() + 1_500_000_000L;
        call(OnlineDirectory.request(Map.of("op", ranked && match != null ? "status" : "search",
                "mode", selectedMode().name(), "ranked", ranked, "compat", OnlineDirectory.COMPAT)), this::searchStatus);
    }

    private void searchStatus(OnlineDirectory.Response response) {
        if (!searching) return;
        if (response.connect() != null) {
            connect(response.connect());
            return;
        }
        match = response.match();
        confirmed = response.confirmed();
        deadline = response.deadline();
        if (response.since() > 0) started = response.since();
        if (response.ready()) {
            OnlineDirectory.request(Map.of("op", "connect", "match", match))
                    .whenComplete((result, error) -> Minecraft.m_91087_().execute(() -> {
                        if (!searching || connecting) return;
                        if (error == null && result.connect() != null) connect(result.connect());
                        else notice = "Бронирование недоступно";
                    }));
        }
    }

    private void accept() {
        if (match != null) call(OnlineDirectory.request(Map.of("op", "accept", "match", match)), this::searchStatus);
    }

    private void cancel() {
        searching = false;
        match = null;
        notice = "";
        if (ranked) OnlineDirectory.request(Map.of("op", "cancel"));
        layout();
    }

    private void join(String room, String code) {
        connecting = true;
        OnlineClient.join(this, room, code, false, this::connectionError);
        layout();
    }

    private void connect(OnlineDirectory.Ticket ticket) {
        searching = false;
        connecting = true;
        notice = "Подключение через ретранслятор…";
        OnlineClient.connect(this, ticket, this::connectionError);
    }

    private void connectionError(String error) { connecting = false; notice = error; layout(); }

    private void call(CompletableFuture<OnlineDirectory.Response> request, Consumer<OnlineDirectory.Response> success) {
        busy = true;
        request.whenComplete((response, failure) -> Minecraft.m_91087_().execute(() -> {
            busy = false;
            if (Minecraft.m_91087_().f_91080_ != this) return;
            if (failure == null && response != null) success.accept(response);
            else notice = "Общий сервис недоступен. Проверьте конфиг.";
            layout();
        }));
    }

    @Override public void m_7379_() {
        if (searching) cancel();
        Minecraft.m_91087_().m_91152_(parent);
    }

    @Override public boolean m_7043_() { return false; }
}
