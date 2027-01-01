package lockdown;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class AdminPanel {
    private enum Action {
        BALANCE("Очки", "Ник", "Изменение ОА со знаком"),
        GRANT("Выдать предмет", "ID товара", "Ник получателя или *"),
        CATALOG("Изменить товар", "ID товара", "Цена | показать/скрыть [| скидка (%) | начало | конец]"),
        EVENT("Операция", "Новый ID", "Название | событие | цель | ОА | начало | конец [| режим]"),
        GIFT("Подарок", "Новый ID", "Название | ник или * | ОА | срок [| ID товара]"),
        HOST("Проверка хоста", "Ник", "да / нет"),
        VOID("Аннулировать матч", "ID матча", ""),
        DISABLE("Доступность", "ID класса, карты или режима", "class/map/mode | срок или 0"),
        NEWS("Объявление", "ID объявления", "Заголовок | начало | конец | текст"),
        MAINTENANCE("Обслуживание", "service", "да / нет"),
        UNDO("Отменить действие", "ID операции", "");

        final String label, target, hint;
        Action(String label, String target, String hint) { this.label = label; this.target = target; this.hint = hint; }
    }

    private enum Tab {
        PLAYERS("Игроки", Action.BALANCE, Action.GRANT),
        CATALOG("Каталог", Action.CATALOG),
        EVENTS("События", Action.EVENT, Action.GIFT),
        MATCHES("Матчи и рейтинг", Action.VOID, Action.HOST),
        BALANCE("Баланс игры", Action.DISABLE),
        NEWS("Новости", Action.NEWS),
        SERVICE("Состояние сервиса", Action.MAINTENANCE),
        AUDIT("История действий", Action.UNDO);

        final String label;
        final Action[] actions;
        Tab(String label, Action... actions) { this.label = label; this.actions = actions; }
    }

    private final LobbyScreen owner;
    private final LobbyPreview catalogPreview = new LobbyPreview();
    private Tab tab = Tab.PLAYERS;
    private Action action = Action.BALANCE;
    private String query = "", target = "", value = "", reason = "", status = "";
    private String confirmation;
    private List<String> preview = List.of();
    private List<JsonObject> rows = List.of();
    private JsonObject selected;
    private int offset, total, rowOffset, detailOffset;
    private boolean busy, editing;
    private Font font;
    private int left, right, y, bottom, split, body, detailHeight;

    AdminPanel(LobbyScreen owner) { this.owner = owner; }

    void open() { if (!busy) refresh(false); }

    void build(Font font, int left, int right, int y, int bottom) {
        this.font = font;
        this.left = left;
        this.right = right;
        this.y = y;
        this.bottom = bottom;
        split = left + (right - left) * 2 / 5;
        body = y + 52;
        if (!SharedShop.admin()) return;
        for (int i = 0; i < Tab.values().length; i++) {
            Tab option = Tab.values()[i];
            int x = left + (right - left + 3) * (i % 4) / 4;
            int edge = left + (right - left + 3) * (i % 4 + 1) / 4;
            owner.button(x, y + 12 + i / 4 * 19, edge - x - 3, option.label, !busy, option == tab, () -> {
                if (option == tab) return;
                tab = option;
                action = option.actions[0];
                editing = false;
                confirmation = null;
                query = "";
                refresh(true);
            });
        }
        if (confirmation != null) buildConfirmation();
        else if (editing) buildForm();
        else buildList();
    }

    private void buildList() {
        int width = split - left - 4;
        int find = Math.min(42, width / 2);
        input(left, body, width - find - 3, "Поиск", 140, query, value -> query = value);
        owner.button(left + width - find, body, find, "Найти", !busy, false, () -> refresh(true));
        int maxRows = Math.max(1, (bottom - body - 41) / 18);
        for (int i = rowOffset; i < Math.min(rows.size(), rowOffset + maxRows); i++) {
            var row = rows.get(i);
            owner.button(left, body + 20 + (i - rowOffset) * 18, width, rowName(row), !busy, row == selected, () -> {
                selected = row;
                detailOffset = 0;
                owner.rebuildExtras();
            });
        }
        owner.button(left, bottom - 18, width / 2 - 2, "‹", !busy && (rowOffset > 0 || offset > 0), false,
                () -> page(-1, maxRows));
        owner.button(left + width / 2 + 2, bottom - 18, width / 2 - 2, "›",
                !busy && (rowOffset + maxRows < rows.size() || offset + rows.size() < total), false, () -> page(1, maxRows));
        for (int i = 0; i < tab.actions.length; i++) {
            var option = tab.actions[i];
            int x = split + 4 + (right - split - 4) * i / tab.actions.length;
            int edge = split + 4 + (right - split - 4) * (i + 1) / tab.actions.length;
            owner.button(x, body, edge - x - 2, option.label, !busy, false, () -> {
                action = option;
                editing = true;
                detailOffset = 0;
                target = option == Action.MAINTENANCE ? "service" : switch (option) {
                    case BALANCE, HOST, VOID, UNDO, CATALOG -> field(selected, "id");
                    default -> "";
                };
                value = "";
                reason = "";
                status = "";
                owner.rebuildExtras();
            });
        }
    }

    private void page(int direction, int size) {
        int next = rowOffset + direction * size;
        if (next >= 0 && next < rows.size()) {
            rowOffset = next;
            owner.rebuildExtras();
            return;
        }
        offset = Math.max(0, offset + direction * 10);
        refresh(false);
    }

    private void buildForm() {
        int width = right - left;
        input(left, body, width, action.target, 80, target, text -> target = text);
        if (!action.hint.isEmpty()) input(left, body + 21, width, action.hint, 1500, value, text -> value = text);
        input(left, body + 42, width, "Причина действия", 240, reason, text -> reason = text);
        owner.button(left, bottom - 18, width / 2 - 2, "Предпросмотр", !busy, false, this::preview);
        owner.button(left + width / 2 + 2, bottom - 18, width / 2 - 2, "Назад", !busy, false, () -> {
            editing = false;
            status = "";
            owner.rebuildExtras();
        });
    }

    private void buildConfirmation() {
        int width = right - left;
        owner.button(left, bottom - 18, width / 2 - 2, "Подтвердить", !busy, true, this::commit);
        owner.button(left + width / 2 + 2, bottom - 18, width / 2 - 2, "Назад", !busy, false, () -> {
            confirmation = null;
            preview = List.of();
            detailOffset = 0;
            owner.rebuildExtras();
        });
    }

    private void input(int x, int y, int width, String hint, int length, String draft, Consumer<String> change) {
        var box = new EditBox(font, x, y, width, 16, Component.m_237113_(hint));
        box.m_94199_(length);
        box.m_94144_(draft);
        box.m_94167_(draft.isEmpty() ? hint : null);
        box.m_94151_(text -> { change.accept(text); box.m_94167_(text.isEmpty() ? hint : null); });
        owner.addDirectoryInput(box);
    }

    private void refresh(boolean begin) {
        if (begin) offset = 0;
        rowOffset = 0;
        detailOffset = 0;
        selected = null;
        rows = List.of();
        total = 0;
        request(Map.of("op", "admin_list", "tab", tab.name().toLowerCase(Locale.ROOT), "query", query, "offset", offset),
                result -> {
                    var items = new ArrayList<JsonObject>();
                    result.getAsJsonArray("entries").forEach(row -> items.add(row.getAsJsonObject()));
                    rows = List.copyOf(items);
                    total = result.get("total").getAsInt();
                });
    }

    private void preview() {
        if (target.isBlank() || reason.isBlank()) {
            status = "Укажите цель и причину.";
            return;
        }
        Map<String, Object> payload;
        try {
            payload = actionValue(value);
        } catch (RuntimeException error) {
            status = "Проверьте значения и формат дат.";
            return;
        }
        request(Map.of("op", "admin_preview", "action", Map.of(
                "type", action.name().toLowerCase(Locale.ROOT), "target", target.strip(), "value", payload, "reason", reason.strip())),
                result -> {
                    confirmation = result.get("id").getAsString();
                    var lines = new ArrayList<String>();
                    result.getAsJsonArray("details").forEach(row -> lines.add(row.getAsString()));
                    if (action == Action.CATALOG) lines.add(0, itemName(target.strip()));
                    preview = List.copyOf(lines);
                    detailOffset = 0;
                });
    }

    private Map<String, Object> actionValue(String input) {
        var fields = input.split("\\s*\\|\\s*", 5 + (action == Action.EVENT ? 2 : 0));
        return switch (action) {
            case BALANCE -> Map.of("points", Integer.parseInt(input.strip()));
            case GRANT -> Map.of("player", input.strip());
            case CATALOG -> fields.length <= 2
                    ? Map.of("price", Integer.parseInt(fields[0]), "hidden", hidden(fields[1]))
                    : Map.of("price", Integer.parseInt(fields[0]), "hidden", hidden(fields[1]),
                            "discount", Integer.parseInt(fields[2]), "from", date(fields[3]), "until", date(fields[4]));
            case EVENT -> Map.of("title", fields[0], "event", fields[1], "goal", Integer.parseInt(fields[2]),
                    "points", Integer.parseInt(fields[3]), "from", date(fields[4]), "until", date(fields[5]),
                    "mode", fields.length > 6 ? fields[6].toUpperCase(Locale.ROOT) : "");
            case GIFT -> Map.of("title", fields[0], "player", fields[1], "points", Integer.parseInt(fields[2]),
                    "until", date(fields[3]), "item", fields.length > 4 ? fields[4] : "");
            case HOST, MAINTENANCE -> Map.of("enabled", yes(input.strip()));
            case DISABLE -> Map.of("kind", fields[0], "until", date(fields[1]));
            case NEWS -> Map.of("title", fields[0], "from", date(fields[1]), "until", date(fields[2]),
                    "body", fields[3] + (fields.length == 5 ? " | " + fields[4] : ""));
            case VOID, UNDO -> Map.of();
        };
    }

    private static long date(String value) {
        if (value.equals("сейчас")) return System.currentTimeMillis();
        if (value.matches("\\d+")) return Long.parseLong(value);
        if (value.matches("\\d{4}-\\d{2}-\\d{2}")) value += "T00:00:00Z";
        return Instant.parse(value).toEpochMilli();
    }

    private static boolean yes(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "да" -> true;
            case "нет" -> false;
            default -> throw new IllegalArgumentException();
        };
    }

    private static boolean hidden(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "скрыть" -> true;
            case "показать" -> false;
            default -> throw new IllegalArgumentException();
        };
    }

    private void commit() {
        request(Map.of("op", "admin_commit", "id", confirmation), result -> {
            confirmation = null;
            editing = false;
            SharedShop.reload();
            refresh(false);
        });
    }

    private void request(Object body, Consumer<JsonObject> done) {
        if (busy || !SharedShop.admin()) return;
        busy = true;
        status = "Подключение…";
        owner.rebuildExtras();
        var client = Minecraft.m_91087_();
        DirectoryHttp.request(DirectoryHttp.endpoint(ServerDirectory.url(), "/v2/online"), OnlineDirectory.token(), body, 256 * 1024)
                .thenApply(raw -> DirectoryHttp.JSON.fromJson(raw, JsonObject.class))
                .whenComplete((result, error) -> client.execute(() -> {
                    busy = false;
                    status = "";
                    if (error == null && result != null) done.accept(result);
                    else {
                        Throwable cause = error;
                        while (cause != null && cause.getCause() != null) cause = cause.getCause();
                        status = cause instanceof DirectoryHttp.ServiceError ? cause.getMessage() : "Сервис недоступен. Повторите запрос.";
                    }
                    if (client.f_91080_ == owner) owner.rebuildExtras();
                }));
    }

    void render(GuiGraphics g) {
        if (!SharedShop.admin() || font == null) return;
        ProfileCard.fit(g, font, "Администрирование", left, y, right - left, LobbyScreen.LIGHT);
        if (confirmation != null) {
            boolean showCard = action == Action.CATALOG && right - left >= 155 && bottom - body >= 69;
            int edge = showCard ? split + 4 : right;
            drawDetails(g, left, body, edge, preview);
            if (showCard) renderCatalog(g, edge + 4);
        } else if (editing) {
            if (bottom - body >= 92) {
                ProfileCard.fit(g, font, action.hint, left, body + 61, right - left, LobbyScreen.MUTED);
                if (action == Action.CATALOG || action == Action.EVENT || action == Action.GIFT
                        || action == Action.DISABLE || action == Action.NEWS)
                    ProfileCard.fit(g, font, "Дата в UTC · ГГГГ-ММ-ДД или ISO 8601", left, body + 72, right - left, LobbyScreen.MUTED);
            }
        } else if (selected != null) {
            var details = new ArrayList<String>();
            details.add(rowName(selected));
            selected.entrySet().forEach(entry -> {
                if (!entry.getKey().equals("name")) details.add(label(entry.getKey()) + " · " + readable(entry.getKey(), entry.getValue()));
            });
            drawDetails(g, split + 4, body + 21, right, details);
        }
        if (!status.isEmpty()) ProfileCard.fit(g, font, status, left, bottom - 29, right - left, LobbyScreen.LIGHT);
    }

    private void renderCatalog(GuiGraphics g, int x) {
        int width = right - x;
        int y = body + 13;
        int base = bottom - 31;
        int center = x + width / 2;
        String id = target.strip();
        g.m_280509_(x, body, right, base, 0x99000000);
        ProfileCard.fit(g, font, itemName(id), x + 4, body + 3, width - 8, LobbyScreen.LIGHT);
        LobbyScreen.clip(g, x, y, right, base);
        try {
            int size = Math.max(9, Math.min(20, (base - y) / 3));
            float yaw = 180 + (System.nanoTime() / 30_000_000L) % 360;
            for (var role : Lockdown.Role.values()) if (id.equals("class:" + role.id())) {
                catalogPreview.dossier(g, role, role.hunter ? role.defaultForm() : "", center, base - 2, size, yaw, false);
                return;
            }
            for (var skin : HunterSkins.ALL) if (id.equals("skin:" + skin.id())) {
                catalogPreview.skin(g, skin.form(), center, base - 2, size, yaw);
                return;
            }
            for (var song : SharedShop.songs()) if (id.equals("music:" + song.id())) {
                int art = Math.min(Math.min(width - 8, base - y), 44);
                if (song.id().equals("ludilishche")) {
                    g.m_280509_(center - art / 2, y, center + art / 2, y + art, 0xff252c31);
                    ProfileCard.fit(g, font, "♪", center - 3, y + art / 3, 10, LobbyScreen.LIGHT);
                } else {
                    var image = new net.minecraft.resources.ResourceLocation("lockdown", "textures/music/" + song.id() + ".png");
                    g.m_280163_(image, center - art / 2, y, 0, 0, art, art, art, art);
                }
                return;
            }
            for (var item : ExtrasCatalog.ITEMS) if (id.equals("extra:" + item.id())) {
                switch (item.type()) {
                    case POSE -> catalogPreview.dossier(g, item.role(), item.role().hunter ? item.role().defaultForm() : "",
                            center, base - 2, size, yaw, true);
                    case ROOM -> ProfileCard.room(g, font, "Лобби · 2/6", "Войти", item.id(), x + 4, y, width - 8, false);
                    case DEATH, WIN -> RoundCinematic.preview(g, font, x + 3, y, width - 6, base - y,
                            item.type() == ExtrasCatalog.Type.DEATH, item.id(), (System.nanoTime() / 1_000_000L) % 4500);
                    default -> ProfileCard.of(owner.menuState().stats().extras().equip(item.slot(), item.id()))
                            .draw(g, font, owner.ownName(), x + 4, y, width - 8, 24);
                }
                return;
            }
        } finally {
            g.m_280618_();
        }
    }

    private void drawDetails(GuiGraphics g, int x, int top, int right, List<String> details) {
        int edge = bottom - 31;
        var wrapped = new ArrayList<FormattedCharSequence>();
        for (String line : details) wrapped.addAll(font.m_92923_(Component.m_237113_(line), Math.max(1, right - x - 12)));
        detailHeight = Math.max(0, wrapped.size() - Math.max(0, (edge - top) / 11));
        detailOffset = Math.min(detailOffset, detailHeight);
        if (edge <= top) return;
        g.m_280509_(x, top, right, edge, 0x99000000);
        for (int i = detailOffset; i < wrapped.size() && top + (i - detailOffset + 1) * 11 <= edge; i++)
            g.m_280649_(font, wrapped.get(i), x + 5, top + (i - detailOffset) * 11, LobbyScreen.LIGHT, false);
    }

    boolean scroll(double x, double y, double delta) {
        if (editing && confirmation == null || x < (confirmation != null ? left : split) || x >= right || y < body || y >= bottom - 29)
            return false;
        detailOffset = Math.max(0, Math.min(detailHeight, detailOffset + (delta < 0 ? 2 : -2)));
        return true;
    }

    private static String rowName(JsonObject row) {
        String name = field(row, "name");
        if (name.isEmpty()) name = field(row, "title");
        String id = field(row, "id");
        return name.isEmpty() ? itemName(id) : name;
    }

    private static String itemName(String id) {
        for (var item : ExtrasCatalog.ITEMS) if (id.equals("extra:" + item.id())) return item.name();
        for (var role : Lockdown.Role.values()) if (id.equals("class:" + role.id())) return role.label;
        for (var skin : HunterSkins.ALL) if (id.equals("skin:" + skin.id())) return skin.label();
        for (var song : SharedShop.songs()) if (id.equals("music:" + song.id())) return song.artist() + " — " + song.title();
        return id;
    }

    private static String field(JsonObject row, String key) {
        return row != null && row.has(key) && row.get(key).isJsonPrimitive() ? row.get(key).getAsString() : "";
    }

    private static String readable(String key, JsonElement value) {
        if (value.isJsonNull()) return "—";
        if (value.isJsonArray()) {
            var items = new ArrayList<String>();
            value.getAsJsonArray().forEach(entry -> items.add(entry.isJsonPrimitive() ? itemName(entry.getAsString()) : entry.toString()));
            return items.isEmpty() ? "—" : String.join(", ", items);
        }
        if (!value.isJsonPrimitive()) return value.toString();
        if (value.getAsJsonPrimitive().isBoolean()) return value.getAsBoolean() ? "да" : "нет";
        if (value.getAsJsonPrimitive().isNumber() && List.of("time", "from", "until", "date").contains(key))
            return Instant.ofEpochMilli(value.getAsLong()).toString();
        return value.getAsString();
    }

    private static String label(String key) {
        return switch (key) {
            case "balance" -> "Баланс ОА";
            case "owned" -> "Покупки";
            case "price" -> "Цена";
            case "hidden" -> "Скрыт";
            case "reason" -> "Причина";
            case "time", "date" -> "Дата";
            case "verified" -> "Проверен";
            case "changes" -> "Изменения";
            case "target" -> "Цель";
            case "host" -> "Хост";
            case "members" -> "Участники";
            case "mode" -> "Режим";
            default -> key;
        };
    }
}
