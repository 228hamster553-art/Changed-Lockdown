package lockdown;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import static lockdown.LobbyScreen.LIGHT;
import static lockdown.LobbyScreen.MUTED;

final class LobbyExtras {
    enum Section {
        SHOP("Карточки"), POSES("Позы"), SEALS("Печати"), ANIMATIONS("Анимации"), TROPHIES("Трофеи"), MUSIC("Музыка"), DOSSIER("Досье"), WEEK("Операции"), ARCHIVE("Архив");
        final String label;
        Section(String label) { this.label = label; }
        boolean decorations() { return this == SHOP || this == POSES || this == SEALS || this == ANIMATIONS; }
        boolean catalog() { return decorations() || this == TROPHIES || this == MUSIC; }
    }

    private static final String[] FILTER = {"Все", "В процессе", "Можно купить", "Куплено"};
    private final LobbyScreen owner;
    private Minecraft client;
    private Font font;
    private final LobbyPreview preview = new LobbyPreview();
    private Section section;
    private enum Category {
        POSE("Позы"), FRAME("Рамки"), BACKGROUND("Фоны"), EMBLEM("Эмблемы"),
        SEAL("Печати"), ANIMATION("Анимации"), ROOM("Карточки лобби");

        final String label;
        Category(String label) { this.label = label; }

        boolean profile() { return this == FRAME || this == BACKGROUND || this == EMBLEM || this == SEAL; }

        boolean matches(ExtrasCatalog.Item item) {
            return switch (this) {
                case ANIMATION -> item.type() == ExtrasCatalog.Type.DEATH || item.type() == ExtrasCatalog.Type.WIN;
                default -> item.type().name().equals(name());
            };
        }
    }

    private Category category = Category.POSE;
    private ExtrasCatalog.Item item;
    private final java.util.Map<String, String> stagedCard = new java.util.HashMap<>();
    private Lockdown.Role role = Lockdown.Role.LAB_ASSISTANT;
    private ExtrasCatalog.Entry record;
    private String route;
    private LobbyProtocol.State state = HealthSync.lobby;
    private int page, filter, weekScroll, weekMaxScroll, week = -1;
    private SharedShop.Song song;
    private boolean songOwned;
    private boolean confirm, rotating;
    private float yaw;
    private int left, right, center, top, amount, floor, header;
    private long playAt = -1, nextSync;

    LobbyExtras(LobbyScreen owner) { this.owner = owner; }

    void select(Section next) {
        if (section != next) {
            if (section == Section.MUSIC) LobbyMusic.endPreview();
            stagedCard.clear();
            section = next;
            category = switch (next) {
                case POSES -> Category.POSE;
                case SEALS -> Category.SEAL;
                case ANIMATIONS -> Category.ANIMATION;
                default -> Category.FRAME;
            };
            page = 0;
            weekScroll = 0;
            confirm = false;
            rotating = false;
            playAt = -1;
        }
    }

    void tick(LobbyProtocol.State current) {
        long now = System.nanoTime();
        if (current.phase() == Lockdown.Phase.LOBBY && PlayerProgress.mode != WorldStats.Mode.UNSET
                && current.stats().extras().operations().isEmpty() && (week != ProfileExtras.week() || now >= nextSync)) {
            week = ProfileExtras.week();
            nextSync = now + 5_000_000_000L;
            send(LobbyProtocol.Action.EXTRAS_SYNC, 0, "");
        }
    }

    private ProfileExtras extras() { return state.stats().extras(); }

    void build(Minecraft client, Font font, int left, int right, int header, int bottom) {
        this.client = client;
        this.font = font;
        this.left = left;
        this.right = right;
        this.header = header;
        floor = bottom;
        center = (left + right) / 2;
        top = header + (section.catalog() ? 54 : 22);
        amount = Math.max(2, (floor - top - 42) / 18);
        var previous = state.stats().extras();
        state = owner.menuState();
        if (section.catalog() && item != null && extras().owns(item.id())) {
            if (!previous.owns(item.id())) {
                page = 0;
                if (section == Section.TROPHIES) filter = 0;
            }
            confirm = false;
        }
        switch (section) {
            case SHOP, POSES, SEALS, ANIMATIONS, TROPHIES -> shop();
            case MUSIC -> music();
            case DOSSIER -> dossier();
            case WEEK -> {}
            case ARCHIVE -> archive();
        }
    }

    private void music() {
        var catalog = SharedShop.songs().stream()
                .sorted(java.util.Comparator.comparing(track -> !SharedShop.owns("music:" + track.id())))
                .toList();
        if (catalog.isEmpty()) return;
        top = header + 35;
        amount = Math.max(1, (floor - top - 35) / 18);
        if (song == null) song = catalog.get(0);
        else {
            var id = song.id();
            song = catalog.stream().filter(track -> track.id().equals(id)).findFirst().orElse(catalog.get(0));
            if (song.id().equals(id) && !songOwned && SharedShop.owns("music:" + id)) page = 0;
        }
        songOwned = SharedShop.owns("music:" + song.id());
        page = Math.min(page, (catalog.size() - 1) / amount);
        for (int i = page * amount; i < Math.min(catalog.size(), (page + 1) * amount); i++) {
            var track = catalog.get(i);
            var row = (LobbyScreen.FlatButton) button(left, top + i % amount * 18, center - left - 6, track.title(),
                    track.equals(song), true, () -> {
                        LobbyMusic.endPreview();
                        song = track;
                        songOwned = SharedShop.owns("music:" + track.id());
                        confirm = false;
                        owner.rebuildExtras();
                    });
            row.price = SharedShop.owns("music:" + track.id()) ? "✓" : Integer.toString(track.price());
            row.fit = true;
        }
        pages(catalog.size());
        int x = center + 6, w = right - x;
        var track = song.track();
        boolean purchased = SharedShop.owns("music:" + song.id());
        if (purchased) confirm = false;
        boolean recording = track.hasRecording();
        String action = !recording ? "Аудиофайл отсутствует" : purchased
                ? (track.enabled() ? "Убрать из ротации" : "Вернуть в ротацию")
                : (confirm ? "Подтвердить · " : "Купить · ") + song.price() + " ОА";
        var buy = (LobbyScreen.FlatButton) button(x, floor - 18, w, action, confirm || purchased,
                recording && (purchased || SharedShop.ready() && SharedShop.balance() >= song.price()), () -> {
                    if (purchased) LobbyMusic.toggle(track);
                    else if (confirm) SharedShop.buy("music:" + song.id());
                    confirm = !purchased && !confirm;
                    owner.rebuildExtras();
                });
        buy.fit = true;
        ((LobbyScreen.FlatButton) button(x, floor - 36, w, LobbyMusic.previewing(track) ? "Остановить" : "Предпрослушать",
                false, recording, () -> { LobbyMusic.preview(track); owner.rebuildExtras(); })).fit = true;
        link(x, floor - 54, w / 2 - 2, "Spotify", song.spotify(), "https://open.spotify.com/track/[a-zA-Z0-9]{22}");
        link(x + w / 2 + 2, floor - 54, w / 2 - 2, "YouTube", song.youtube(), "https://www.youtube.com/watch\\?v=[a-zA-Z0-9_-]{11}");
    }

    private void link(int x, int y, int width, String label, String url, String pattern) {
        if (url == null || !url.matches(pattern)) return;
        ((LobbyScreen.FlatButton) button(x, y, width, label, false, true,
                () -> net.minecraft.Util.m_137581_().m_137648_(java.net.URI.create(url)))).fit = true;
    }

    private void renderMusic(GuiGraphics g) {
        if (song == null || SharedShop.songs().isEmpty()) {
            line(g, SharedShop.status(), left, top, right - left, MUTED);
            return;
        }
        int x = center + 6, width = right - x;
        g.m_280509_(x, top, right, floor - 56, 0x88000000);
        int size = Math.max(16, Math.min(64, Math.min(width - 8, floor - top - 91)));
        int artX = x + (width - size) / 2;
        if (song.id().equals("ludilishche")) {
            g.m_280509_(artX, top + 3, artX + size, top + 3 + size, 0xff252c31);
            line(g, "♪", artX + size / 2 - 3, top + size / 2, 10, LIGHT);
        } else {
            var art = new net.minecraft.resources.ResourceLocation("lockdown", "textures/music/" + song.id() + ".png");
            g.m_280163_(art, artX, top + 3, 0, 0, size, size, size, size);
        }
        int y = top + size + 6;
        line(g, song.artist(), x + 3, y, width - 6, MUTED);
        ProfileCard.fit(g, font, song.title(), x + 3, y + 11, width - 6, LIGHT);
        line(g, song.price() + " ОА · " + (SharedShop.owns("music:" + song.id()) ? "Куплено" : "Не куплено"),
                x + 3, y + 22, width - 6, MUTED);
    }

    private void shop() {
        int col = center - left - 6;
        int filterY = header + 34;
        if (section == Section.SHOP) {
            button(left, filterY, 18, "‹", false, true, () -> category(-1));
            ((LobbyScreen.FlatButton) button(left + 20, filterY, col - 40, category.label, true, true, () -> category(1))).fit = true;
            button(left + col - 18, filterY, 18, "›", false, true, () -> category(1));
        }
        if (section == Section.TROPHIES) {
            button(left, filterY, col, FILTER[filter], false, true, () -> {
                filter = (filter + 1) % FILTER.length;
                page = 0;
                owner.rebuildExtras();
            });
        }
        var entries = ExtrasCatalog.ITEMS.stream().filter(entry -> switch (section) {
                    case SHOP, POSES, SEALS, ANIMATIONS -> category.matches(entry);
                    case TROPHIES -> entry.type() == ExtrasCatalog.Type.TROPHY && accepts(entry);
                    default -> false;
                }).filter(entry -> entry.price() > 0 || extras().owns(entry.id()))
                .filter(entry -> SharedShop.visible("extra:" + entry.id(), extras().owns(entry.id())))
                .sorted(java.util.Comparator.comparing(entry -> !extras().owns(entry.id())))
                .toList();
        if (!entries.contains(item)) {
            String staged = stagedCard.getOrDefault(category.name(), extras().selected(category.name()));
            item = entries.stream().filter(entry -> entry.id().equals(staged)).findFirst()
                    .orElse(entries.isEmpty() ? null : entries.get(0));
            if (item != null && section.decorations() && category.profile()) {
                stagedCard.put(category.name(), item.id());
            }
        }
        page = Math.min(page, Math.max(0, (entries.size() - 1) / amount));
        for (int i = page * amount; i < Math.min(entries.size(), (page + 1) * amount); i++) {
            var entry = entries.get(i);
            var row = (LobbyScreen.FlatButton) button(left, top + (i % amount) * 18, col, entry.name(), item == entry, true, () -> {
                item = entry;
                if (section.decorations() && category.profile()) stagedCard.put(entry.slot(), entry.id());
                confirm = false;
                playAt = -1;
                yaw = 0;
                owner.rebuildExtras();
            });
            row.fit = true;
            row.price = extras().owns(entry.id()) ? "✓" : price(entry) + (col < 136 ? "" : " ОА");
            row.m_257544_(net.minecraft.client.gui.components.Tooltip.m_257550_(Component.m_237113_(entry.name()
                    + (entry.price() == 0 ? " · Операции недели" : " · " + price(entry) + " ОА"))));
            row.locked = !entry.eligible(extras());
        }
        pages(entries.size());
        if (item == null) return;
        int x = center + 6, w = right - x;
        boolean profile = section.decorations() && category.profile();
        int bottom = item.type() == ExtrasCatalog.Type.ROOM ? floor - 18 : floor - 37;
        if (profile) {
            var resetPreview = (LobbyScreen.FlatButton) button(x, bottom + 19, w, "Сбросить примерку", false, true, () -> {
                stagedCard.clear();
                item = null;
                page = 0;
                confirm = false;
                owner.rebuildExtras();
            });
            resetPreview.fit = true;
        }
        if (profile || item.type() == ExtrasCatalog.Type.ROOM) {
            String key = item.slot();
            if (!extras().selected(key).isEmpty()) {
                int resetWidth = Math.min(67, w / 2);
                var reset = (LobbyScreen.FlatButton) button(x + w - resetWidth, bottom, resetWidth, "Стандарт", false,
                        !key.equals("ROOM") || !state.joined() || state.host(), () -> send(LobbyProtocol.Action.EQUIP_EXTRA, 0, key));
                reset.fit = true;
                w -= resetWidth + 4;
            }
        }
        if (extras().owns(item.id())) {
            if (item.type() == ExtrasCatalog.Type.TROPHY) {
                equipButton(x, bottom, w, "TITLE", "Титул");
                equipButton(x, bottom + 19, w, "EMBLEM", "Эмблема");
            } else {
                String key = item.slot();
                boolean canApply = !key.equals("ROOM") || !state.joined() || state.host();
                boolean equipped = extras().selected(key).equals(item.id());
                var choose = (LobbyScreen.FlatButton) button(x, bottom, w, equipped ? "Применено" : "Применить",
                        equipped, canApply && !equipped, () -> send(LobbyProtocol.Action.EQUIP_EXTRA, 0, key + " " + item.id()));
                choose.fit = true;
                if (!canApply) choose.m_257544_(net.minecraft.client.gui.components.Tooltip.m_257550_(
                        Component.m_237113_("Тему комнаты выбирает ведущий")));
            }
        } else if (item.eligible(extras())) {
            var buy = (LobbyScreen.FlatButton) button(x, bottom, w, confirm ? "Подтвердить · " + price(item) + " ОА" : "Купить · " + price(item) + " ОА", confirm,
                    SharedShop.balance(state.stats()) >= price(item), () -> {
                        if (confirm) send(LobbyProtocol.Action.BUY_EXTRA, 0, item.id());
                        confirm = !confirm;
                        owner.rebuildExtras();
                    });
            buy.fit = true;
        }
        if (item.type() == ExtrasCatalog.Type.DEATH || item.type() == ExtrasCatalog.Type.WIN)
            button(x, bottom + 19, w, "Предпросмотр", false, true, () -> playAt = System.nanoTime());
    }

    private void equipButton(int x, int y, int width, String key, String label) {
        boolean equipped = extras().selected(key).equals(item.id());
        button(x, y, width, equipped ? label + " · снять" : label + " · выбрать", equipped, true,
                () -> send(LobbyProtocol.Action.EQUIP_EXTRA, 0, equipped ? key : key + " " + item.id()));
    }

    private boolean accepts(ExtrasCatalog.Item entry) {
        boolean bought = extras().owns(entry.id());
        boolean eligible = entry.eligible(extras());
        return switch (filter) {
            case 1 -> !bought && !eligible;
            case 2 -> !bought && eligible;
            case 3 -> bought;
            default -> true;
        };
    }

    private static int price(ExtrasCatalog.Item item) { return SharedShop.price("extra:" + item.id(), item.price()); }

    private void category(int direction) {
        var options = java.util.List.of(Category.FRAME, Category.BACKGROUND, Category.EMBLEM, Category.ROOM);
        category = options.get(Math.floorMod(options.indexOf(category) + direction, options.size()));
        owner.animateExtras();
        page = 0;
        item = null;
        confirm = false;
        owner.rebuildExtras();
    }

    private void dossier() {
        var roles = Arrays.stream(Lockdown.Role.values()).sorted(java.util.Comparator.comparingInt(r -> r.hunter ? r == Lockdown.Role.HOPPER ? 1 : 2 : 0)).toList();
        int col = center - left - 6;
        for (int i = page * amount; i < Math.min(roles.size(), (page + 1) * amount); i++) {
            var entry = roles.get(i);
            button(left, top + (i % amount) * 18, col, entry.label, role == entry, true, () -> {
                role = entry;
                yaw = 0;
                owner.rebuildExtras();
            });
        }
        pages(roles.size());
        button(center + 4, floor - 17, right - center - 4, "Опробовать на полигоне", false, state.phase() == Lockdown.Phase.LOBBY,
                () -> send(LobbyProtocol.Action.PRACTICE, role.ordinal(), ""));
    }

    private List<String> routes() {
        return extras().counts().keySet().stream().filter(key -> key.startsWith("archive:")).sorted().map(key -> key.substring(8)).toList();
    }

    private void archive() {
        var entries = ExtrasCatalog.ARCHIVE;
        var routes = routes();
        int total = entries.size() + routes.size();
        for (int i = page * amount; i < Math.min(total, (page + 1) * amount); i++) {
            int index = i;
            var entry = i < entries.size() ? entries.get(i) : null;
            boolean open = entry == null || opened(entry);
            var label = entry == null ? routeTitle(routes.get(i - entries.size())) : entry.title();
            button(left, top + (i % amount) * 18, center - left - 6, (open ? "✓ " : "· ") + label,
                    entry != null && record == entry || entry == null && routes.get(i - entries.size()).equals(route), true, () -> {
                        record = entry;
                        route = entry == null ? routes.get(index - entries.size()) : null;
                        owner.rebuildExtras();
                    });
        }
        pages(total);
    }

    private static String routeTitle(String key) {
        return ExitSite.Kind.read(key.split(":", 2)[0].toUpperCase(java.util.Locale.ROOT)).label + " · журнал эвакуации";
    }

    private boolean opened(ExtrasCatalog.Entry entry) {
        return entry.event().equals("archive_count") ? extras().count(entry.event()) >= 10 : extras().archived(entry.event());
    }

    private void pages(int total) {
        int last = Math.max(0, (total - 1) / amount);
        if (last == 0) return;
        int y = floor - 35;
        button(left, y, 35, "‹", false, page > 0, () -> { page--; owner.rebuildExtras(); });
        button(left + 39, y, 35, "›", false, page < last, () -> { page++; owner.rebuildExtras(); });
    }

    void render(GuiGraphics g, int x, int y) {
        if (section.catalog()) {
            long balance = section == Section.MUSIC ? SharedShop.balance() : SharedShop.balance(state.stats());
            line(g, "Баланс · " + RoundPoints.format(balance), left, header, center - left - 6, LIGHT);
            String total = SharedShop.label();
            if (SharedShop.active() && !SharedShop.status().isEmpty()) total += " · " + SharedShop.status();
            ProfileCard.fit(g, font, total, center + 6, header, right - center - 6, MUTED);
        } else line(g, switch (section) {
            case DOSSIER -> "Досье классов";
            case WEEK -> "Операции недели";
            case ARCHIVE -> "Архив происшествий";
            default -> section.label;
        }, left, header, right - left, LIGHT);
        switch (section) {
            case SHOP, POSES, SEALS, ANIMATIONS, TROPHIES -> renderShop(g);
            case MUSIC -> renderMusic(g);
            case DOSSIER -> renderDossier(g, x, y);
            case WEEK -> renderWeek(g);
            case ARCHIVE -> renderArchive(g);
        }

    }

    private void renderShop(GuiGraphics g) {
        if (item == null) {
            line(g, section == Section.MUSIC ? "Каталог пока пуст" : "Нет позиций", left, top + 5, right - left, MUTED);
            return;
        }
        int x = center + 6, width = right - x;
        g.m_280509_(x, header + 35, right, floor - 4, 0x88000000);
        int labelY = item.type() == ExtrasCatalog.Type.ROOM && floor - top < 116 ? header + 39 : top;
        ProfileCard.fit(g, font, item.name(), x + 3, labelY, width - 6, LIGHT);
        String status = extras().owns(item.id()) ? "Куплено" : item.eligible(extras()) ? price(item) + " ОА" : "Закрыто · " + price(item) + " ОА";
        line(g, status, x + 3, labelY + 12, width - 6, MUTED);
        if (item.type() == ExtrasCatalog.Type.TROPHY) {
            int y = wrap(g, item.condition(), x, top + 25, width, MUTED);
            line(g, Math.min(item.goal(), extras().count(item.counter())) + "/" + item.goal(), x, y + 3, width, LIGHT);
            if (y + 40 < floor - 40) ProfileCard.of(extras().equip("TITLE", item.id()).equip("EMBLEM", item.id()))
                    .draw(g, font, owner.ownName(), x, y + 17, width, 24);
        } else if (item.type() == ExtrasCatalog.Type.ROOM) {
            String label = new LobbyProtocol.RoomInfo(0, owner.ownName(), 2, 6, RoundRules.Mode.STANDARD,
                    false, false, item.id(), SharedShop.label()).title();
            int first = Math.min(top + 26, floor - 90);
            ProfileCard.room(g, font, label, "Войти", item.id(), x, first, width, false);
            ProfileCard.room(g, font, label, "Наблюдать", item.id(), x, first + 36, width, false);
        } else if (item.type() == ExtrasCatalog.Type.POSE) {
            var actor = item.role();
            preview.dossier(g, actor, actor.hunter ? actor.defaultForm() : "", x + width / 2, floor - 39,
                    Math.min(32, Math.max(10, (floor - top - 56) / 2)), yaw, true);
            line(g, "ЛКМ · вращать", x, top + 23, width, MUTED);
        } else if (item.type() == ExtrasCatalog.Type.DEATH || item.type() == ExtrasCatalog.Type.WIN) {
            if (playAt >= 0) RoundCinematic.preview(g, font, x, top + 26, width, Math.max(14, floor - top - 65),
                    item.type() == ExtrasCatalog.Type.DEATH, item.id(), (System.nanoTime() - playAt) / 1_000_000L);
        } else {
            var equipped = extras();
            for (var entry : stagedCard.entrySet()) equipped = equipped.equip(entry.getKey(), entry.getValue());
            equipped = equipped.equip(item.slot(), item.id());
            var card = ProfileCard.of(equipped);
            String name = owner.ownName();
            card.draw(g, font, name, x, top + 26, width, Math.min(32, floor - top - 65));
            if (floor - top >= 126) {
                int compact = Math.min(106, width);
                card.draw(g, font, name, x + (width - compact) / 2, top + 62, compact, 24);
            }
        }
    }

    private void renderDossier(GuiGraphics g, int mouseX, int mouseY) {
        int x = center + 4, width = right - x;
        line(g, role.label, x, top, width, LIGHT);
        line(g, role.maxHealth() + " ХП · Защита " + role.protection() + " · " + (state.stats().unlocked(role) ? "Доступен" : role.price() + " ОА"), x, top + 12, width, MUTED);
        String form = role.hunter ? HunterSkins.form(role, state.stats(), role.defaultForm()) : "";
        int modelY = Math.max(top + 34, floor - 62);
        int size = Math.min(Math.min(width / 3, 54), Math.max(9, (modelY - top - 25) / 2));
        preview.dossier(g, role, form, x + width / 2, modelY, size, yaw,
                !extras().selected("POSE:" + role.id()).isEmpty());

        int band = floor - 50;
        ClassGuide.Entry hovered = null;
        var entries = ClassGuide.entries(role, false, state.rules().pace());
        for (boolean passive : new boolean[]{false, true}) {
            line(g, passive ? "Пассивные" : "Активные", x, band + 3, width, MUTED);
            var total = entries.stream().filter(skill -> skill.passive() == passive).toList();
            int start = x + 61, gap = Math.min(17, Math.max(8, (width - 63) / Math.max(1, total.size())));
            for (var entry : total) {
                if (mouseX >= start && mouseX < start + gap && mouseY >= band && mouseY < band + 15) hovered = entry;
                g.m_280509_(start, band, start + gap - 1, band + 14, 0xff26282a);
                g.m_280411_(new ResourceLocation("lockdown", "textures/ability/" + entry.icon() + ".png"),
                        start + 1, band + 1, Math.min(12, gap - 2), 12, 0, 0, 16, 16, 16, 16);
                start += gap;
            }
            band += 16;
        }
        if (hovered != null) {
            var pose = g.m_280168_();
            pose.m_85836_();
            pose.m_85837_(0, 0, 350);
            int w = Math.min(230, right - left - 8);
            int tx = Math.max(left, right - w - 4);
            var lines = font.m_92923_(Component.m_237113_(hovered.title() + "\n" + hovered.detail()), w - 12);
            int ty = Math.max(50, floor - 93 - lines.size() * 10);
            g.m_280509_(tx, ty, tx + w, ty + lines.size() * 10 + 9, 0xff080808);
            for (var line : lines) {
                ty += 10;
                g.m_280649_(font, line, tx + 6, ty - 5, LIGHT, false);
            }
            pose.m_85849_();
        }
    }

    static String refreshLabel() {
        long time = ProfileExtras.untilRefresh();
        if (time >= 86400) return time / 86400 + " д " + time / 3600 % 24 + " ч";
        if (time >= 3600) return time / 3600 + " ч " + time / 60 % 60 + " мин";
        return time / 60 + " мин " + time % 60 + " с";
    }

    static void renderOperation(GuiGraphics g, Font font, ProfileExtras profile, int index, int x, int y, int width) {
        var op = ExtrasCatalog.OPERATIONS.get(index);
        String progress = Math.min(op.goal(), profile.count("weekly:" + op.event())) + "/" + op.goal();
        int progressWidth = font.m_92895_(progress);
        g.m_280056_(font, font.m_92834_(op.title(), Math.max(1, width - progressWidth - 5)), x, y, LIGHT, false);
        g.m_280056_(font, progress, x + width - progressWidth, y, MUTED, false);
    }

    private void renderWeek(GuiGraphics g) {
        line(g, "Обновление · " + refreshLabel(), left, top - 6, right - left, MUTED);
        LobbyScreen.clip(g, left, top + 8, right, floor);
        int y = top + 8 - weekScroll;
        for (int index : extras().operations()) {
            var op = ExtrasCatalog.OPERATIONS.get(index);
            var reward = op.reward() > 0 ? op.reward() + " ОА" : index == 18 ? "Эвакуация подтверждена" : "Смена закрыта";
            String progress = Math.min(op.goal(), extras().count("weekly:" + op.event())) + "/" + op.goal();
            String paid = extras().count("weekly:paid:" + index) > 0 ? " · Получено" : "";
            line(g, op.title() + " · " + progress + " · " + reward + paid, left, y, right - left, LIGHT);
            String detail = op.detail();
            if (index == 2) detail += " · " + Lockdown.Role.values()[extras().count("weekly:role")].label;
            y = wrap(g, detail, left, y + 12, right - left, MUTED) + 6;
        }
        g.m_280618_();
        weekMaxScroll = Math.max(0, y + weekScroll - floor);
        weekScroll = Math.min(weekScroll, weekMaxScroll);
    }

    boolean scroll(double x, double y, double delta) {
        if (section != Section.WEEK || x < left || x >= right || y < top || y >= floor) return false;
        weekScroll = Math.max(0, Math.min(weekMaxScroll, weekScroll + (delta > 0 ? -22 : 22)));
        return true;
    }

    private void renderArchive(GuiGraphics g) {
        if (route != null) {
            line(g, routeTitle(route), center + 4, top, right - center - 4, LIGHT);
            String[] parts = route.split(":");
            String number = parts[0].equals("plain") ? "Пост: " + route
                    : "Точка эвакуации: " + net.minecraft.core.BlockPos.m_122022_(Long.parseLong(parts[parts.length - 1])).m_123344_();
            var kind = parts[0].equals("plain") ? "gate" : parts[0];
            var note = ExtrasCatalog.ARCHIVE.stream().filter(entry -> entry.event().equals("exit_" + kind)).findFirst();
            int y = wrap(g, number, center + 4, top + 14, right - center - 4, MUTED);
            wrap(g, note.map(ExtrasCatalog.Entry::text).orElse("Пост пройден. Пропуск передан дежурному."), center + 4, y + 6, right - center - 4, LIGHT);
            return;
        }
        if (record == null) return;
        int x = center + 4, width = right - x;
        int y = wrap(g, record.title(), x, top, width, LIGHT) + 6;
        wrap(g, opened(record) ? record.text() : record.condition(), x, y, width, opened(record) ? LIGHT : MUTED);
    }

    private int wrap(GuiGraphics g, String text, int x, int y, int width, int color) {
        for (var line : font.m_92923_(Component.m_237113_(text), width)) {
            g.m_280649_(font, line, x, y, color, false);
            y += 11;
        }
        return y;
    }

    private void line(GuiGraphics g, String text, int x, int y, int width, int color) {
        g.m_280056_(font, font.m_92834_(text, Math.max(1, width)), x, y, color, false);
    }

    private net.minecraft.client.gui.components.Button button(int x, int y, int width, String name, boolean selected, boolean enabled, Runnable callback) {
        return owner.button(x, y, Math.max(1, width), name, enabled, selected, callback);
    }

    private void send(LobbyProtocol.Action action, int value, String message) { owner.send(action, value, message); }

    boolean click(double x, double y, int button) {
        rotating = button == 0 && x > center && x < right && y >= top && y < floor - 50 && (section == Section.DOSSIER
                || section.catalog() && item != null && item.type() == ExtrasCatalog.Type.POSE);
        return rotating;
    }

    boolean drag(int button, double dx) {
        if (!rotating || button != 0) return false;
        yaw = (yaw + (float) dx * 3) % 360;
        return true;
    }

    boolean release(int button) {
        if (!rotating || button != 0) return false;
        rotating = false;
        return true;
    }
}
