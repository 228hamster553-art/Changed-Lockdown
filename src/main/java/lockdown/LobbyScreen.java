package lockdown;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import static lockdown.LobbyProtocol.*;

public final class LobbyScreen extends Screen {
    enum Page { PLAY, ONLINE, LOCAL, HISTORY, GAME, CLASSES, RULES, BANS, TIMES, WATCH, PUBLIC, SAVED, PROFILE, SHOP, SKINS, EXTRAS, SETTINGS, ADMIN, REWARDS, NEWS }
    private enum Settings { MUSIC, PALETTE, KEYS, VOICE, ACOUSTICS, UPDATES }

    static final int LIGHT = 0xffeff2f3;
    static final int MUTED = 0xffa4adb3;
    private static final int ROW = 18;
    private static final int GAP = 4;
    private static final int CLASS_GRID_TOP = 14;
    private static final List<Lockdown.Role> CLASS_ORDER = Arrays.stream(Lockdown.Role.values())
            .sorted(Comparator.comparingInt(role -> role == Lockdown.Role.HOPPER ? 0 : 1))
            .toList();
    private Lockdown.Role shopRole = Lockdown.Role.GUARD;
    private boolean browsedShopClasses;
    private boolean confirmClass;
    private WorldStats.Mode storage;
    private Screen titleParent;
    private ReleaseNotes.Release offeredRelease;
    private lockdown.updater.SignedRelease.Build update;
    private boolean updateReady;
    private ReleaseNotes.Release firstRelease;
    private final ReleasePanel releases = new ReleasePanel();
    private int releasesX, releasesWidth, releasesHeight;
    private final ServerBrowser servers = new ServerBrowser(this);
    private final OnlineScreen online = new OnlineScreen(this);
    private final LobbyPane pane = new LobbyPane(this);

    boolean embed(net.minecraftforge.client.event.ScreenEvent.Opening event) { return pane.route(event); }
    public boolean embedded(Screen view) { return pane.contains(view); }
    void returned() { online.returned(); }
    private int historyPage, playlistPage;
    private float scale = 1;
    private static float renderScale = 1;

    static void clip(GuiGraphics graphics, int x, int y, int right, int bottom) {
        graphics.m_280588_(Math.round(x * renderScale), Math.round(y * renderScale),
                Math.round(right * renderScale), Math.round(bottom * renderScale));
    }
    private static String pendingWorldAction;
    private final ShopSkills shopSkills = new ShopSkills();
    private final LobbyExtras extrasPanel = new LobbyExtras(this);
    private Page extrasReturn = Page.GAME;
    private LobbyExtras.Section extrasSection = LobbyExtras.Section.SHOP;
    private Lockdown.Role skinRole;
    private HunterSkins.Skin skin;
    private boolean wardrobe, confirmSkin, rotating;
    private float skinYaw;

    private int classPage;

    private int rowsPerPage() {
        return Math.max(3, (bottom - 106 - CLASS_GRID_TOP) / ROW);
    }

    private int classPages() {
        return 1 + (classRows() - 1) / rowsPerPage();
    }

    private boolean listed(Lockdown.Role role) {
        return state.rules().allows(role);
    }

    private int classRows() {
        int survivors = 0, hunters = 0;
        for (var role : Lockdown.Role.values()) {
            if (!listed(role)) continue;
            if (role.hunter) hunters++;
            else survivors++;
        }
        return Math.max(survivors, hunters);
    }

    private int classGridEnd() {
        return CLASS_GRID_TOP + Math.min(classRows(), rowsPerPage()) * ROW;
    }

    private static boolean entered;
    private static LobbyProtocol.Stats lastStats;
    private final LobbyMotion motion = new LobbyMotion();
    private final LobbySchedule schedule = new LobbySchedule();
    private final LobbyVoiceTest voiceTest = new LobbyVoiceTest();
    private final LobbyPreview preview = new LobbyPreview();
    private RoundCinematic returning;
    private long returnAt, countdownAt, trackAt, cancelledAt;
    private float countdownCover;
    private boolean cancellationPending;
    private LobbyMusic.Track track, previousTrack;
    private double seekFraction;
    private int countdown;
    private boolean initialized;
    private KeyMapping conflict;
    private long conflictAt;
    private Team hoveredTeam;
    private int mouseX, mouseY;
    private boolean seeking;
    private Page page;

    static void resetEntrance() {
        entered = false;
        lastStats = null;
    }

    LobbyScreen(RoundCinematic returning) {
        this();
        this.returning = returning;
        returnAt = LobbyTransition.now();
    }
    private Settings settings = Settings.MUSIC;
    private State state = State.EMPTY;
    private int menuX;
    private int menuWidth;
    private int navigationY;
    private int left;
    private int settingsLeft;
    private Page onlineReturn = Page.PLAY;
    private int right;
    private int content;
    private int bottom;
    private int chatScroll;
    private int chatLeft;
    private int chatRight;
    private int chatTop;
    private int chatBottom;
    private boolean chatDocked;
    private boolean chatExpanded;
    private boolean generalChat = true;
    private String chatDraft = "";
    private int rosterScroll;
    private int roomPage;
    private int watchPage;
    private int noticeTicks;
    private String notice = "";
    private KeyMapping rebinding;
    private LobbyColorPicker colorPicker;
    private EditBox chatInput;
    private EditBox durationInput;
    private final EditBox[] timeInputs = new EditBox[5];

    static LobbyScreen voice() {
        var menu = new LobbyScreen(Page.SETTINGS);
        menu.settings = Settings.VOICE;
        return menu;
    }

    LobbyScreen() {
        this(Page.GAME);
    }

    LobbyScreen(Screen parent) {
        this(Page.PLAY);
        titleParent = parent;
    }

    private final AdminPanel adminPanel = new AdminPanel(this);
    private State sharedSource, sharedState;
    private long sharedRevision = -1;
    private int rewardIndex, newsIndex;

    boolean standalone() { return titleParent != null; }

    private State currentState() {
        var source = standalone() ? State.EMPTY : HealthSync.lobby;
        if (!standalone() && !SharedShop.active()) return source;
        if (source != sharedSource || sharedRevision != SharedShop.revision()) {
            sharedSource = source;
            sharedRevision = SharedShop.revision();
            sharedState = source.withStats(SharedShop.stats(source.stats()));
        }
        return sharedState;
    }

    State menuState() { return state; }

    LobbyScreen(Page page) {
        super(label("Changed: Lockdown"));
        this.page = page;
    }

    @Override
    protected void m_7856_() {
        if (standalone()) HostWorld.clear();
        int screenWidth = f_96543_, screenHeight = f_96544_;
        scale = Math.min(1, Math.min(screenWidth / 480f, screenHeight / 330f));
        if (scale < 1) {
            f_96543_ = Math.round(screenWidth / scale);
            f_96544_ = Math.round(screenHeight / scale);
        }
        state = currentState();
        SharedShop.refresh();
        ReleaseNotes.refresh(f_96541_);
        ModUpdates.check(f_96541_);
        if (!initialized) {
            initialized = true;
            motion.enter(!entered);
            entered = true;
            motion.update(state, true);
            if (returning != null && lastStats != null) motion.animateStats(lastStats);
            lastStats = state.stats();
            if (state.phase() == Lockdown.Phase.COUNTDOWN) beginCountdown();
        }
        if (!state.notice().isEmpty()) notify(state.notice());
        build();
        if (page == Page.PUBLIC || page == Page.SAVED) servers.refresh();
    }

    @Override
    public void m_86600_() {
        ReleaseNotes.refresh(f_96541_);
        ModUpdates.check(f_96541_);
        var newest = ReleaseNotes.available();
        if (!java.util.Objects.equals(newest, offeredRelease) ||
                updateReady != (ModUpdates.ready() != null) ||
                !java.util.Objects.equals(update, ModUpdates.ready() != null ? ModUpdates.ready() : ModUpdates.latest())) build();
        if (state.phase() == Lockdown.Phase.LOBBY && !chatExpanded && ReleaseNotes.unseen() && f_96541_.f_91080_ == this) {
            firstRelease = ReleaseNotes.installed();
            ReleaseNotes.markSeen();
        }
        if (page == Page.ONLINE) online.tick();
        pane.tick();
        HostWorld.tick(this);
        if (standalone() || storePage() || page == Page.PROFILE || page == Page.REWARDS || page == Page.NEWS) SharedShop.refresh();
        if (!standalone() && pendingWorldAction != null && f_96541_.m_91092_() != null
                && PlayerProgress.mode != WorldStats.Mode.UNSET && !state.joined() && state.phase() == Lockdown.Phase.LOBBY) {
            String action = pendingWorldAction;
            pendingWorldAction = null;
            if (action.equals("practice")) extras(LobbyExtras.Section.DOSSIER);
            else if (action.equals("edit") && state.canEdit()) send(Action.EDIT, 0);
        }
        State incoming = currentState();
        if (standalone() && incoming.stats().equals(state.stats())) incoming = state;
        if (incoming != state) {
            State previous = state;
            state = incoming;
            if (incoming.phase() == Lockdown.Phase.COUNTDOWN && previous.phase() != incoming.phase()) beginCountdown();
            if (previous.phase() == Lockdown.Phase.COUNTDOWN && incoming.phase() == Lockdown.Phase.LOBBY) {
                cancelledAt = LobbyTransition.now();
            }
            motion.update(incoming, false);
            lastStats = incoming.stats();
            if (confirmClass && incoming.stats().unlocked(shopRole)) confirmClass = false;
            for (var role : Lockdown.Role.values()) {
                if (previous.banned(role) != incoming.banned(role)) preview.banned(role);
            }
            if (page != Page.SHOP && previous.team() != incoming.team()) preview.select(teamRole(incoming.team()), true);
            if (!previous.joined() && incoming.joined()) changePage(true);
            if (chatScroll > 0) {
                var old = generalChat ? previous.generalChat() : previous.chat();
                var next = generalChat ? incoming.generalChat() : incoming.chat();
                if (next.size() > old.size()) chatScroll += wrappedLines(next.subList(old.size(), next.size()));
            }
            if (!incoming.notice().isEmpty()) notify(incoming.notice());
            if (previous.phase() == Lockdown.Phase.COUNTDOWN && incoming.phase() != Lockdown.Phase.COUNTDOWN
                    && incoming.phase() != Lockdown.Phase.LOBBY) {
                LobbyTransition.enterGame();
                m_7379_();
                return;
            }
            if (!canOpen(page)) page = Page.GAME;
            if (!controlsEqual(previous, incoming)) build();
        }
        if (storage != PlayerProgress.mode) build();
        if (!standalone()) extrasPanel.tick(state);
        if (chatInput != null) chatInput.m_94120_();
        if (noticeTicks > 0) noticeTicks--;
    }

    private static boolean controlsEqual(State a, State b) {
        return a.inviteCode().equals(b.inviteCode()) && a.visibility().equals(b.visibility()) && (a.joined() || a.rooms().equals(b.rooms())) && a.exists() == b.exists() && a.joined() == b.joined() && a.host() == b.host()
                && a.random() == b.random() && a.editing() == b.editing() && a.phase() == b.phase()
                && a.locked() == b.locked() && a.canEdit() == b.canEdit() && a.operator() == b.operator()
                && a.minutes() == b.minutes() && a.team() == b.team()
                && a.survivorClass() == b.survivorClass() && a.hunterClass() == b.hunterClass()
                && a.stats().equals(b.stats()) && a.rules().equals(b.rules()) && a.bans() == b.bans() && a.modifiers() == b.modifiers()
                && a.roster().size() == b.roster().size() && a.ready().equals(b.ready())
                && a.spectators().equals(b.spectators()) && a.canWatch() == b.canWatch()
                && a.watchable().equals(b.watchable()) && a.practice() == b.practice();
    }

    private boolean editable() {
        return state.joined() && state.phase() == Lockdown.Phase.LOBBY;
    }

    private boolean changesRules() {
        return editable() && (state.host() || state.operator());
    }

    private boolean canChat() {
        return !standalone() && state.phase() == Lockdown.Phase.LOBBY && !state.editing();
    }

    private boolean canOpen(Page target) {
        return switch (target) {
            case CLASSES -> editable();
            case SKINS -> !wardrobe || editable();
            case EXTRAS -> state.phase() == Lockdown.Phase.LOBBY;
            case RULES -> editable();
            case BANS -> changesRules();
            case TIMES -> changesRules() && !state.rules().standard();
            case WATCH -> state.canWatch();
            default -> true;
        };
    }

    private void beginCountdown() {
        countdownAt = LobbyTransition.now();
        countdown = state.seconds();
        cancelledAt = 0;
        countdownCover = 0;
        cancellationPending = false;
        chatExpanded = false;
        page = Page.GAME;
        rebinding = null;
    }

    private Lockdown.Role teamRole(Team team) {
        if (team == Team.ANY) return null;
        int choice = team == Team.HUNTER ? state.hunterClass() : state.survivorClass();
        if (choice >= 0) return Lockdown.Role.values()[choice];
        if (team == Team.SURVIVOR) return Lockdown.Role.LAB_ASSISTANT;
        return state.rules().infection() ? Lockdown.Role.MIMIC : Lockdown.Role.HOPPER;
    }

    private void changePage(boolean create) {
        voiceTest.stop();
        motion.changePage(this, left, right, content, create);
        conflict = null;
        hoveredTeam = null;
    }

    private void navigate(Page target) {
        if (page == Page.ONLINE && target != page) online.leave();
        pane.clear();
        if (target == Page.LOCAL) pendingWorldAction = null;
        if (target == Page.PLAY) pendingWorldAction = null;
        if (page == Page.EXTRAS && extrasSection == LobbyExtras.Section.MUSIC) LobbyMusic.endPreview();
        if (page != target) changePage(false);
        confirmClass = false;
        rotating = false;
        classPage = 0;
        if (target == Page.CLASSES || target == Page.BANS) {
            var role = teamRole(state.team());
            preview.select(target == Page.SHOP ? Lockdown.Role.GUARD : role == null ? Lockdown.Role.LAB_ASSISTANT : role, false);
        }
        if (target == Page.SHOP && page != target) {
            browsedShopClasses = false;
            shopSkills.reset();
        }
        page = target;
        servers.reset();
        chatExpanded = false;
        rebinding = null;
        build();
        if (target == Page.PUBLIC || target == Page.SAVED) servers.refresh();
        if (target == Page.LOCAL) openWorld(null);
    }

    private void build() {
        storage = PlayerProgress.mode;
        if (chatInput != null) chatDraft = chatInput.m_94155_();
        boolean focused = chatInput != null && chatInput.m_142518_();
        if (!editable()) generalChat = true;
        if (!canChat()) {
            chatExpanded = false;
            chatDraft = "";
            chatScroll = 0;
        }
        if (colorPicker != null) colorPicker.release();
        colorPicker = null;
        chatInput = null;
        durationInput = null;
        java.util.Arrays.fill(timeInputs, null);
        m_169413_();
        m_7522_(null);
        menuX = f_96543_ >= 400 ? 22 : 12;
        menuWidth = Math.min(f_96543_ / 3, Math.max(110, f_96547_.m_92895_("Администрирование") + 16));
        left = menuX + menuWidth + 16;
        chatDocked = canChat() && f_96543_ >= 650;
        if (chatDocked) chatExpanded = false;
        right = Math.min(left + 416, f_96543_ - (chatDocked ? 195 : 12));
        bottom = f_96544_ - 43;
        classPage = Math.min(classPage, classPages() - 1);
        int contentHeight = switch (page) {
            case PLAY, LOCAL, HISTORY -> 154;
            case ONLINE -> Math.min(290, Math.max(170, bottom - 65));
            case WATCH -> 153;
            case GAME, PUBLIC, SAVED -> 144;
            case CLASSES -> classGridEnd() + 2 * ROW + 4;
            case RULES -> CLASS_GRID_TOP + 7 * ROW + 3;
            case BANS -> classGridEnd() + ROW + 4;
            case TIMES -> 144;
            case SHOP, ADMIN, REWARDS, NEWS -> 184;
            case PROFILE -> 126;
            case SKINS -> 184;
            case EXTRAS -> switch (extrasSection) {
                case WEEK -> 120;
                case SHOP, POSES, SEALS, ANIMATIONS, TROPHIES, MUSIC -> 184;
                default -> Math.min(290, Math.max(130, bottom - 65));
            };
            case SETTINGS -> switch (settings) {
                case MUSIC -> 174;
                case UPDATES -> 115;
                case PALETTE -> 170;
                case KEYS -> 182;
                case VOICE -> 171;
                case ACOUSTICS -> 110;
            };
        };
        int minimum = f_96544_ < 245 ? 39 : f_96544_ < 310 ? 54 : 61;
        content = Math.max(minimum, bottom - contentHeight);
        if (page == Page.PUBLIC || page == Page.SAVED) content = Math.max(57, content);
        if (pane.active()) content = Math.max(minimum, bottom - 245);
        settingsLeft = page == Page.SETTINGS ? left + Math.min(98, (right - left) / 4) + GAP : left;

        if (state.phase() == Lockdown.Phase.COUNTDOWN) {
            pane.clear();
            if (state.ready().contains(ownName())) {
                String cancel = "Esc · Снять готовность";
                int width = f_96547_.m_92895_(cancel) + 20;
                var control = new FlatButton((f_96543_ - width) / 2, Math.min(f_96544_ - 28, f_96544_ / 2 + 70),
                        width, 18, cancel, false, this::cancelReady);
                control.countdownControl = true;
                m_142416_(control);
            }
            return;
        }

        buildNavigation();
        var exit = new FlatButton(menuX, bottom + 7, menuWidth, ROW, MenuFrame.label(standalone() ? "menu.quit" : "menu.disconnect").getString(), false,
                standalone() ? f_96541_::m_91395_ : this::disconnect);
        exit.owner = this;
        m_142416_(exit);
        if (!chatExpanded) buildReleases();
        if (page == Page.GAME && state.phase() == Lockdown.Phase.LOBBY && !state.practice() && !state.joined()
                || page == Page.PUBLIC || page == Page.SAVED) buildServerTabs();
        if (page == Page.GAME && state.joined() && state.phase() == Lockdown.Phase.LOBBY && !state.inviteCode().isEmpty() && !chatExpanded) {
            button(second(), content + 112, half(), state.inviteCode() + " · Скопировать", true, false, () -> {
                f_96541_.f_91068_.m_90911_(state.inviteCode());
                notify("Код скопирован");
            });
        }
        if (canChat()) buildChat(focused);
        if (chatExpanded) return;
        if (!standalone() && state.phase() == Lockdown.Phase.LOBBY) buildWeekly();
        if (pane.active()) {
            pane.layout(left, content, right, bottom);
            return;
        }
        switch (page) {
            case PLAY -> {
                buildPlay();

            }
            case LOCAL -> buildLocal();
            case HISTORY -> buildHistory();
            case ONLINE -> online.build(left, content + 14, right, bottom);
            case ADMIN -> adminPanel.build(f_96547_, left, right, content, bottom);
            case REWARDS -> buildRewards();
            case NEWS -> buildNews();
            case GAME -> buildGame();
            case PUBLIC, SAVED -> servers.build(page == Page.SAVED, left, content + 2, right, bottom);
            case PROFILE -> buildProfile();
            case CLASSES -> buildClasses(false);
            case RULES -> buildRules();
            case BANS -> buildClasses(true);
            case TIMES -> buildTimes();
            case WATCH -> buildWatch();
            case SETTINGS -> buildSettings();
            case SHOP -> buildShop();
            case SKINS -> buildSkins();
            case EXTRAS -> {
                if (extrasSection.catalog()) shopTabs();
                extrasPanel.build(f_96541_, f_96547_, left, right, content, bottom);
            }
        }
    }

    private record Navigation(String label, boolean selected, Runnable action) {}

    private void buildNavigation() {
        boolean shop = storePage();
        boolean lobbyPage = !shop && page != Page.SETTINGS && (page != Page.EXTRAS || extrasSection != LobbyExtras.Section.WEEK);
        var entries = new ArrayList<Navigation>();
        entries.add(new Navigation(standalone() ? "Играть" : "Лобби", lobbyPage && page != Page.PROFILE && page != Page.LOCAL,
                this::backToPlay));
        entries.add(new Navigation("Магазин", shop, () -> navigate(Page.SHOP)));
        if (standalone()) {
            entries.add(new Navigation("Профиль", page == Page.PROFILE || page == Page.HISTORY, () -> navigate(Page.PROFILE)));
            entries.add(new Navigation("Локальная игра", page == Page.LOCAL, () -> navigate(Page.LOCAL)));
            if (SharedShop.admin()) entries.add(new Navigation("Администрирование", page == Page.ADMIN, () -> {
                navigate(Page.ADMIN);
                adminPanel.open();
            }));
        }
        entries.add(new Navigation("Настройки", page == Page.SETTINGS, () -> navigate(Page.SETTINGS)));

        int step = ROW + 2;
        navigationY = bottom - entries.size() * step + GAP;
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            var button = new FlatButton(menuX, navigationY + i * step, menuWidth, ROW - 1,
                    entry.label(), entry.selected(), entry.action());
            button.owner = this;
            button.fit = true;
            m_142416_(button);
        }
    }

    private record TitleLayout(int y, int height, float scale) {}

    private TitleLayout titleLayout() {
        int bottom = Math.max(32, content - (page == Page.GAME ? content < 96 ? 22 : 55 : page == Page.PROFILE ? 20
                : page == Page.PUBLIC || page == Page.SAVED ? 22 : 6));
        if (page == Page.CLASSES || page == Page.BANS) bottom = Math.max(32, bottom - 61);
        int top = Math.max(23, Math.min(f_96544_ / 6, bottom - 36));
        int titleWidth = f_96547_.m_92895_(m_96636_().getString());
        int titleRight = !chatDocked && top < releasesHeight + 10 ? Math.min(right, releasesX - 10) : right;
        float scale = Math.min((titleRight - menuX) / (float) titleWidth, Math.max(9, bottom - top) / 9F);
        int height = (int) Math.ceil(scale * 9);
        return new TitleLayout(top + Math.max(0, (bottom - top - height) / 2), height, scale);
    }

    private void buildReleases() {
        offeredRelease = ReleaseNotes.available();
        update = ModUpdates.ready() != null ? ModUpdates.ready() : ModUpdates.latest();
        updateReady = ModUpdates.ready() != null;
        int rightEdge = f_96543_ - (chatDocked ? 18 : 12);
        releasesWidth = chatDocked ? rightEdge - right - 22 : Math.min(290, f_96543_ / 2);
        releasesX = rightEdge - releasesWidth;
        int available = chatDocked ? Math.max(43, f_96544_ - 200 - (f_96544_ >= 350 ? 76 : 29))
                : Math.max(24, content - 28);
        releasesHeight = Math.min(available, Math.max(43, f_96544_ * 27 / 100));
        if (update != null) {
            String label = (update.equals(ModUpdates.ready()) ? "Обновление готово · " : "Доступно обновление · ") + update.version();
            var header = new FlatButton(releasesX, 8, releasesWidth, label, true,
                    () -> ModUpdates.require(this, update.version(), null));
            header.fit = true;
            m_142416_(header);
        } else if (offeredRelease != null) {
            String label = "Доступно обновление · " + offeredRelease.version() + " · " + offeredRelease.date();
            var header = new FlatButton(releasesX, 8, releasesWidth, label, true, () -> firstRelease = null);
            header.fit = true;
            m_142416_(header);
        }
    }

    void addDirectoryInput(net.minecraft.client.gui.components.AbstractWidget box) { m_142416_(box); }

    private void buildServerTabs() {
        int count = ServerBrowser.essential() ? 5 : 4;
        String[] names = {"Текущий сервер", "Публичные серверы", "Мои серверы", "Поиск матчей", "Друзья в Essential"};
        int span = right - left + 4;
        for (int i = 0; i < count; i++) {
            int x = left + i * span / count;
            int width = left + (i + 1) * span / count - x - 4;
            int tab = i;
            var control = (FlatButton) button(x, content - 19, width, names[i], !standalone() || i != 0,
                    i == 0 && page == Page.GAME || i == 1 && page == Page.PUBLIC || i == 2 && page == Page.SAVED, () -> {
                        if (tab == 4) {
                            ServerBrowser.openEssential(this);
                        } else if (tab == 3) {
                            openOnline(false);
                        } else {
                            Page target = tab == 0 ? Page.GAME : tab == 1 ? Page.PUBLIC : Page.SAVED;
                            if (target != page) navigate(target);
                        }
                    });
            control.fit = true;
            control.m_257544_(Tooltip.m_257550_(label(names[i])));
        }
    }

    private boolean storePage() {
        return page == Page.SHOP || page == Page.SKINS && !wardrobe || page == Page.EXTRAS && extrasSection.catalog();
    }

    private int half() {
        return (right - settingsLeft - 12) / 2;
    }

    private int second() {
        return right - half();
    }

    private void cancelReady() {
        if (cancellationPending || !state.ready().contains(ownName())) return;
        cancellationPending = true;
        send(Action.READY, 0);
    }

    String ownName() {
        return f_96541_.m_91094_().m_92548_().getName();
    }

    private void extras(LobbyExtras.Section section) {
        if (page != Page.EXTRAS) extrasReturn = page;
        openExtras(section);
    }

    void openExtras(LobbyExtras.Section section) {
        if (page == Page.EXTRAS && extrasSection != section) changePage(false);
        extrasSection = section;
        extrasPanel.select(section);
        navigate(Page.EXTRAS);
    }

    void rebuildExtras() {
        if (standalone() || SharedShop.active()) {
            state = currentState();
            motion.update(state, false);
        }
        build();
    }

    void animateExtras() { changePage(false); }

    void backToPlay() { navigate(standalone() ? Page.PLAY : Page.GAME); }

    private void openOnline(boolean rating) {
        if (page != Page.ONLINE) onlineReturn = page;
        online.open(rating, false);
        navigate(Page.ONLINE);
    }

    boolean openedFromProfile() { return onlineReturn == Page.PROFILE; }

    void backFromOnline() { navigate(onlineReturn); }

    private void buildPlay() {
        int y = content + 18;
        button(left, y, half(), "Найти матч", true, true, () -> openOnline(false));
        button(left, y + ROW, half(), "Создать лобби", true, false, () -> {
            onlineReturn = Page.PLAY;
            online.create();
            navigate(Page.ONLINE);
        });
        button(left, y + 2 * ROW, half(), "Войти по коду", true, false, this::openInvite);

        if (MatchReturn.available()) {
            button(left, y + 3 * ROW, half(), MatchReturn.button(), true, false, () -> {
                openOnline(false);
                online.resume();
            });
        }
    }

    private void openInvite() {
        if (page != Page.ONLINE) onlineReturn = page;
        online.open(false, true);
        navigate(Page.ONLINE);
    }

    private void createDefault() {
        var mode = RoundRules.Mode.STANDARD;
        HealthSync.request(Action.CREATE, mode.rules().minutes(), "standard");
    }

    void host(RoundRules.Mode mode, String visibility) {
        HostWorld.open(this, mode, visibility);
    }

    void startRankedSearch(RoundRules.Mode mode) {
        openOnline(false);
        online.selectMode(mode);
        online.search(true);
    }

    void openLocal() {
        if (standalone()) navigate(Page.LOCAL);
        else backToPlay();
    }

    void connectionFailure(net.minecraft.network.chat.Component reason) {
        if (page != Page.ONLINE) {
            page = Page.ONLINE;
            onlineReturn = standalone() ? Page.PLAY : Page.GAME;
        }
        online.failedConnection(reason.getString());
    }

    public void worldAction(String action) { pendingWorldAction = action; }

    private void openWorld(String action) {
        pendingWorldAction = action;
        f_96541_.m_91152_(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(this));
    }

    private void buildLocal() {
        int y = content + 18;
        button(left, y, half(), "Мои миры", true, true, () -> openWorld(null));
        button(second(), y, half(), "Создать мир", true, false, () -> {
            pendingWorldAction = null;
            net.minecraft.client.gui.screens.worldselection.CreateWorldScreen.m_232896_(f_96541_, this);
        });
        button(left, y + ROW, half(), "Тренировка", true, false, () -> openWorld("practice"));
        button(second(), y + ROW, half(), "Строительство", true, false, () -> openWorld("edit"));
        button(left, y + 2 * ROW, half(), MenuFrame.label("lockdown.menu.servers").getString(), true, false,
                () -> navigate(Page.SAVED));
        button(second(), y + 2 * ROW, half(), MenuFrame.label("multiplayer.title").getString(), true, false,
                () -> f_96541_.m_91152_(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(this)));
    }

    private void buildHistory() {
        int amount = Math.max(1, (bottom - content - 38) / 17);
        int last = Math.max(0, (SharedShop.history().size() - 1) / amount);
        historyPage = Math.min(historyPage, last);
        button(left, bottom - ROW, half(), "Профиль", true, false, () -> navigate(Page.PROFILE));
        button(second(), bottom - ROW, 22, "‹", historyPage > 0, false, () -> { historyPage--; build(); });
        button(second() + 26, bottom - ROW, 22, "›", historyPage < last, false, () -> { historyPage++; build(); });
    }

    private void buildGame() {
        if (state.practice()) {
            button(left, content + 24, half(), "Вернуться", true, true, () -> send(Action.PRACTICE, -1));
            button(left, content + 44, half(), "Сбросить тренировку", true, false, () -> send(Action.PRACTICE, -2));
            return;
        }
        if (state.phase() == Lockdown.Phase.LOBBY) {
            int profileY = content - 52;
            var profile = new FlatButton(left, profileY, half(), content < 96 ? 18 : 25, "Профиль", false, () -> navigate(Page.PROFILE));
            profile.owner = this;
            profile.profile = true;
            profile.m_257544_(Tooltip.m_257550_(label("Статистика, досье и архив")));
            m_142416_(profile);
            if (PlayerProgress.owner) {
                int configX = content < 96 ? menuX : second();
                int configY = content < 96 ? bottom - 4 * (f_96544_ < 260 ? 15 : 18) : content - 48;
                var config = (FlatButton) button(configX, configY, content < 96 ? menuWidth : half(),
                        PlayerProgress.mode.label, true, false, () -> f_96541_.m_91152_(new ProgressScreen(this)));
                config.fit = true;
            }
        }
        if (state.canEdit() && !state.joined()) {
            button(left, content + 64, half(), "Строительство", true, false, () -> send(Action.EDIT, 0));
        }
        var integrated = f_96541_.m_91092_();
        if (state.phase() == Lockdown.Phase.LOBBY && integrated != null && !integrated.m_6992_()) {
            if (!state.joined()) button(left, content + 85, half(), "Открыть по LAN", true, false, this::publishLan);
        }
        if (state.phase() != Lockdown.Phase.LOBBY) {
            if (state.canWatch()) {
                button(left, content + 24, half(), "Наблюдать", true, true, () -> navigate(Page.WATCH));
                int slots = Math.min(6, state.watchable().size());
                for (int i = 0; i < slots; i++) {
                    String name = state.watchable().get(i);
                    button(second(), content + 24 + i * ROW, half(), name, true, false, () -> watch(name));
                }
                return;
            }
            if (state.phase() != Lockdown.Phase.COUNTDOWN && !state.locked()) {
                button(left, content + 24, half(), "Вернуться к игре", true, true, this::m_7379_);
                if (!state.canWatch() && state.phase() != Lockdown.Phase.WRAP_UP) {
                    button(left, content + 44, half(), "Я застрял", true, false, () -> {
                        send(Action.UNSTUCK, 0);
                        m_7379_();
                    });
                }
            }
            return;
        }
        if (!state.joined()) {
            button(left, content + 23, half(), "Создать лобби", true, true, this::createDefault);
            int pages = Math.max(1, (state.rooms().size() + 2) / 3);
            roomPage = Math.min(roomPage, pages - 1);
            for (int i = 0; i < 3 && roomPage * 3 + i < state.rooms().size(); i++) {
                var room = state.rooms().get(roomPage * 3 + i);
                int y = content + 20 + i * 36;
                var entry = new FlatButton(second(), y, half(), 33, room.title(), false, () -> send(Action.JOIN, room.id()));
                entry.room = room;
                entry.owner = this;
                entry.f_93623_ = room.watchable() || !room.playing() && room.size() < room.capacity();
                entry.m_257544_(Tooltip.m_257550_(label(room.title())));
                m_142416_(entry);
            }
            if (pages > 1) {
                button(left, content + 47, 28, "‹", roomPage > 0, false, () -> { roomPage--; build(); });
                button(left + 34, content + 47, 28, "›", roomPage + 1 < pages, false, () -> { roomPage++; build(); });
            }
            return;
        }
        button(left, content + 25, half(), "Роль и класс", true, false, () -> navigate(Page.CLASSES));
        long emergencies = java.util.Arrays.stream(FacilitySystems.Emergency.values())
                .filter(event -> state.enabled(event.modifier)).count();
        String rulesLabel = FacilitySystems.supported(state.rules()) ? "Правила · аварии " + emergencies : "Правила раунда";
        button(left, content + 44, half(), rulesLabel, true, false, () -> navigate(Page.RULES));
        String own = ownName();
        boolean ready = state.ready().contains(own);
        String readiness = ready ? "Снять готовность" : state.spectators().contains(own) ? "В игру" : "Готов";
        int readyWidth = Math.min(75, half() / 2);
        int leaveY = content + 63;
        if (state.host()) {
            int players = state.participants();
            String blocker = players < 2 ? "Нужны два участника"
                    : state.ready().size() != players ? "Все участники должны быть готовы" : "";
            var start = button(left, leaveY, half() - readyWidth - GAP, "Начать раунд",
                    blocker.isEmpty(), blocker.isEmpty(), () -> send(Action.START, 0));
            if (!blocker.isEmpty()) start.m_257544_(Tooltip.m_257550_(label(blocker)));
            button(left + half() - readyWidth, leaveY, readyWidth, ready ? "Готов ✓" : readiness, true, ready,
                    () -> send(Action.READY, ready ? 0 : 1));
            leaveY += 28;
        } else {
            button(left, leaveY, half(), readiness, true, ready, () -> send(Action.READY, ready ? 0 : 1));
            leaveY += 19;
        }
        button(left, leaveY, half(), "Выйти из лобби", true, false, () -> send(Action.LEAVE, 0));
        button(left, content + 112, half(), "Интерактивное лобби", true, false, () -> send(Action.INTERACTIVE_LOBBY, 0));
        if (state.host() && state.visibility().isEmpty() && f_96541_.m_91092_() != null
                && "Lockdown-Online".equals(f_96541_.m_91092_().m_129910_().m_5462_())) {
            button(second(), content + 112, half(), "Повторить публикацию", true, false,
                    () -> send(Action.VISIBILITY, 0, HostWorld.lastAccess()));
        }
    }

    private void buildProfile() {
        button(left, content + 19, half(), "Досье классов", true, false, () -> extras(LobbyExtras.Section.DOSSIER));
        button(left, content + 19 + ROW, half(), "Архив", true, false, () -> extras(LobbyExtras.Section.ARCHIVE));
        button(left, content + 19 + 2 * ROW, half(), "Мировой рейтинг", true, false, () -> openOnline(true));
        button(left, content + 19 + 3 * ROW, half(), "История матчей", true, false, () -> navigate(Page.HISTORY));
        button(left, content + 19 + 4 * ROW, half(), "Трофеи", true, false, () -> openStore(LobbyExtras.Section.TROPHIES));
        if (SharedShop.active()) button(second(), content + 19, half(), "Подарки и операции", true, false, () -> navigate(Page.REWARDS));
        if (!SharedShop.news().isEmpty()) button(second(), content + 19 + ROW, half(), "Объявления", true, false, () -> navigate(Page.NEWS));
    }

    private void buildRewards() {
        var gifts = SharedShop.gifts();
        rewardIndex = Math.min(rewardIndex, Math.max(0, gifts.size() - 1));
        if (!gifts.isEmpty()) {
            var gift = gifts.get(rewardIndex);
            button(left, content + 40, half(), "Забрать", SharedShop.ready(), false, () -> SharedShop.claim(gift.id()));
            button(left, content + 60, half(), "Следующий подарок", gifts.size() > 1, false, () -> {
                rewardIndex = (rewardIndex + 1) % gifts.size();
                build();
            });
        }
    }

    private void buildNews() {
        var items = SharedShop.news();
        newsIndex = Math.min(newsIndex, Math.max(0, items.size() - 1));
        button(left, bottom - ROW, half(), "Следующее объявление", items.size() > 1, false, () -> {
            newsIndex = (newsIndex + 1) % items.size();
            build();
        });
    }

    private int shopSkillTop() { return content + 107; }
    private boolean wideSkillBlock() { return half() >= 150; }
    private int classPreviewBottom() { return wideSkillBlock() ? bottom - 4 : shopSkillTop() - 3; }

    private static int classPrice(Lockdown.Role role) { return SharedShop.price("class:" + role.id(), role.price()); }
    private static int skinPrice(HunterSkins.Skin item) { return SharedShop.price("skin:" + item.id(), item.price()); }

    private java.util.List<Lockdown.Role> shopClasses(boolean hunter) {
        return CLASS_ORDER.stream().filter(role -> role.hunter == hunter && role.price() > 0)
                .filter(role -> SharedShop.visible("class:" + role.id(), state.stats().unlocked(role)))
                .sorted(java.util.Comparator.comparing(role -> !state.stats().unlocked(role))).toList();
    }

    private void buildShop() {
        shopTabs();
        int y = content + 16 + ROW;
        int split = half() / 2;
        var current = shopClasses(shopRole.hunter);
        if (!current.isEmpty() && (!current.contains(shopRole) || !browsedShopClasses && shopRole != current.get(0))) {
            shopRole = current.get(0);
            shopSkills.reset();
            confirmClass = false;
        }
        button(left, y, split - 2, "Выжившие", !shopClasses(false).isEmpty(), !shopRole.hunter, () -> browseClasses(false, 0));
        button(left + split + 2, y, half() - split - 2, "Охотники", !shopClasses(true).isEmpty(), shopRole.hunter, () -> browseClasses(true, 0));
        if (current.isEmpty()) return;
        y += ROW;
        button(left, y, 18, "‹", true, false, () -> browseClasses(shopRole.hunter, -1));
        var selection = button(left + 20, y, half() - 40, shopRole.label, true, true, () -> browseClasses(shopRole.hunter, 1));
        selection.m_257544_(Tooltip.m_257550_(label(shopRole.label)));
        button(left + half() - 18, y, 18, "›", true, false, () -> browseClasses(shopRole.hunter, 1));

        y += ROW;
        boolean owned = state.stats().unlocked(shopRole);
        boolean affordable = SharedShop.balance(state.stats()) >= classPrice(shopRole);
        if (owned) {
            button(left, y, half(), "Куплено · " + classPrice(shopRole) + " ОА", false, true, () -> {});
        } else if (confirmClass) {
            button(left, y, half() - 46, "Купить · " + classPrice(shopRole), affordable, true, () -> {
                confirmClass = false;
                send(Action.BUY_CLASS, shopRole.ordinal());
                build();
            });
            button(left + half() - 42, y, 42, "Отмена", true, false, () -> {
                confirmClass = false;
                build();
            });
        } else {
            var buy = button(left, y, half(), "Купить · " + classPrice(shopRole) + " ОА", affordable, false, () -> {
                browsedShopClasses = true;
                confirmClass = true;
                build();
            });
            if (!affordable) buy.m_257544_(Tooltip.m_257550_(label("Недостаточно очков адаптации")));
        }
        var toggle = (FlatButton) button(left, y + ROW, half(), shopSkills.includeBase() ? "Скрыть базовые навыки" : "Показать базовые навыки", true, shopSkills.includeBase(), () -> {
            shopSkills.toggle();
            build();
        });
        toggle.fit = true;
        shopSkills.layout(shopRole, state, left, shopSkillTop(), wideSkillBlock() ? half() : right - left, bottom - shopSkillTop());
    }

    private void browseClasses(boolean hunter, int direction) {
        var items = shopClasses(hunter);
        if (items.isEmpty()) return;
        if (direction == 0 && shopRole.hunter == hunter) return;
        int index = items.indexOf(shopRole);
        shopRole = items.get(index < 0 ? 0 : Math.floorMod(index + direction, items.size()));
        browsedShopClasses = direction != 0;
        confirmClass = false;
        skinYaw = 0;
        shopSkills.reset();
        build();
    }

    private void shopTabs() {
        int y = content + 16;
        if (page == Page.SKINS && wardrobe) {
            button(left, y, half(), "К выбору класса", true, false, () -> navigate(Page.CLASSES));
            return;
        }
        String[] names = {"Классы", "Скины", "Позы", "Карточки", "Печати", "Анимации", "Трофеи", "Музыка"};
        Runnable[] actions = {() -> navigate(Page.SHOP), () -> openSkins(false),
                () -> openStore(LobbyExtras.Section.POSES), () -> openStore(LobbyExtras.Section.SHOP),
                () -> openStore(LobbyExtras.Section.SEALS), () -> openStore(LobbyExtras.Section.ANIMATIONS),
                () -> openStore(LobbyExtras.Section.TROPHIES),
                () -> openStore(LobbyExtras.Section.MUSIC)};
        int active = switch (page) {
            case SKINS -> 1;
            case EXTRAS -> switch (extrasSection) {
                case POSES -> 2;
                case SEALS -> 4;
                case ANIMATIONS -> 5;
                case TROPHIES -> 6;
                case MUSIC -> 7;
                default -> 3;
            };
            default -> 0;
        };
        int width = right - left + 4;
        for (int i = 0; i < names.length; i++) {
            int x = left + i * width / names.length;
            int w = left + (i + 1) * width / names.length - x - 4;
            int tab = i;
            ((FlatButton) button(x, y, w, names[i], true, i == active, () -> {
                if (tab != active) actions[tab].run();
            })).fit = true;
        }
    }

    private void openStore(LobbyExtras.Section section) {
        extrasReturn = Page.SHOP;
        openExtras(section);
    }

    private java.util.List<Lockdown.Role> skinRoles(boolean fromClasses) {
        return CLASS_ORDER.stream().filter(role -> !HunterSkins.forRole(role).isEmpty()
                && (!fromClasses || state.rules().allows(role))).toList();
    }

    private void openSkins(boolean fromClasses) {
        var roles = skinRoles(fromClasses);
        if (roles.isEmpty()) return;
        wardrobe = fromClasses;
        var preferred = teamRole(Team.HUNTER);
        chooseSkinRole(roles.contains(preferred) ? preferred : roles.get(0));
        navigate(Page.SKINS);
    }

    private void chooseSkinRole(Lockdown.Role role) {
        skinRole = role;
        skin = HunterSkins.forRole(role).stream().filter(state.stats()::selected).findFirst().orElse(null);
        confirmSkin = false;
        skinYaw = 0;
    }

    private void cycleSkinRole(int direction) {
        var roles = skinRoles(wardrobe);
        if (roles.isEmpty()) return;
        chooseSkinRole(roles.get(Math.floorMod(roles.indexOf(skinRole) + direction, roles.size())));
        build();
    }

    private void buildSkins() {
        shopTabs();
        int y = content + 16 + ROW;
        boolean cycle = skinRoles(wardrobe).size() > 1;
        button(left, y, 18, "‹", cycle, false, () -> cycleSkinRole(-1));
        button(left + 20, y, half() - 40, skinRole.label, false, false, () -> {});
        button(left + half() - 18, y, 18, "›", cycle, false, () -> cycleSkinRole(1));
        var owned = state.stats();
        var options = HunterSkins.forRole(skinRole).stream()
                .filter(option -> SharedShop.visible("skin:" + option.id(), owned.unlocked(option)))
                .toList();
        if (skin != null && !options.contains(skin)) skin = null;
        for (var option : options) {
            if (owned.unlocked(option)) skinOption(option, y += ROW);
        }
        y += ROW;
        button(left, y, half(), "Базовая · 0 ОА", true, skin == null, () -> {
            skin = null;
            confirmSkin = false;
            build();
        });
        for (var option : options) {
            if (!owned.unlocked(option)) skinOption(option, y += ROW);
        }
        y += ROW;
        boolean unlocked = skin == null || state.stats().unlocked(skin);
        if (unlocked) {
            boolean chosen = skin == null ? (state.stats().selected() & HunterSkins.mask(skinRole)) == 0 : state.stats().selected(skin);
            button(left, y, half(), chosen ? "Выбрано" : "Выбрать", !chosen, chosen,
                    () -> send(Action.SELECT_SKIN, skin == null ? -skinRole.ordinal() - 1 : skin.id()));
        } else if (confirmSkin) {
            button(left, y, half() - 46, "Купить · " + skinPrice(skin), SharedShop.balance(state.stats()) >= skinPrice(skin), true, () -> {
                confirmSkin = false;
                send(Action.BUY_SKIN, skin.id());
                build();
            });
            button(left + half() - 42, y, 42, "Отмена", true, false, () -> {
                confirmSkin = false;
                build();
            });
        } else {
            button(left, y, half(), "Купить · " + skinPrice(skin) + " ОА", SharedShop.balance(state.stats()) >= skinPrice(skin), false, () -> {
                confirmSkin = true;
                build();
            });
        }
    }

    private void skinOption(HunterSkins.Skin option, int y) {
        var widget = (FlatButton) button(left, y, half(), option.label(), true, skin == option, () -> {
            skin = option;
            skinYaw = 0;
            confirmSkin = false;
            build();
        });
        widget.locked = !state.stats().unlocked(option);
        widget.price = widget.locked ? skinPrice(option) + (half() < 136 ? "" : " ОА") : "✓";
        widget.m_257544_(Tooltip.m_257550_(label(option.label() + " · "
                + (widget.locked ? skinPrice(option) + " ОА" : "Куплено"))));
    }

    private void buildClasses(boolean bans) {
        if (!bans) {
            int width = (right - left - 2 * GAP) / 3;
            for (var team : Team.values()) button(left + team.ordinal() * (width + GAP), content + 11, width,
                    team.label, !state.random(), state.team() == team && !state.random(), () -> send(Action.TEAM, team.ordinal()));
        }
        int base = content + CLASS_GRID_TOP + (bans ? 0 : ROW);
        int first = classPage * rowsPerPage();
        int hunters = 0, survivors = 0;
        for (Lockdown.Role role : CLASS_ORDER) {
            if (!listed(role)) continue;
            int x = role.hunter ? second() : left;
            int row = (role.hunter ? hunters++ : survivors++) - first;
            if (row < 0 || row >= rowsPerPage()) continue;
            int y = base + row * ROW;
            boolean banned = state.banned(role);
            boolean selected = role.ordinal() == (role.hunter ? state.hunterClass() : state.survivorClass());
            boolean locked = !state.stats().unlocked(role);
            String title = bans ? (banned ? "× " : "✓ ") + role.label : role.label;
            boolean enabled = bans ? changesRules() : !banned && !locked;
            var widget = (FlatButton) button(x, y, half(), title, enabled,
                    bans ? banned : selected, () -> {
                        preview.select(role, true);
                        send(bans ? Action.BAN : Action.CLASS, role.ordinal());
                    });
            widget.role = role;
            widget.locked = !bans && locked;
            if (widget.locked) {
                widget.price = role.price() + " ОА";
                if (half() < 136) widget.price = widget.price.replace(" ОА", "");
            }
            if (bans) widget.m_257544_(Tooltip.m_257550_(label(banned ? "Запрещён" : "Разрешён")));
        }
        if (page == Page.CLASSES && !skinRoles(true).isEmpty()) {
            button(second(), content + classGridEnd() + ROW + 3, half(), "Скины охотников", true, false, () -> openSkins(true));
        }
        int pages = classPages();
        if (pages > 1) {
            int y = content + classGridEnd() + (bans ? 0 : ROW) + 3;
            button(left, y, page == Page.CLASSES ? half() / 2 - 2 : half(), "‹  " + (classPage + 1) + "/" + pages, classPage > 0, false, () -> {
                classPage--;
                build();
            });
            button(page == Page.CLASSES ? left + half() / 2 + 2 : second(), y, page == Page.CLASSES ? half() / 2 - 2 : half(), "›  " + (classPage + 1) + "/" + pages, classPage + 1 < pages, false, () -> {
                classPage++;
                build();
            });
        }
    }

    private void buildRules() {
        int y = content + CLASS_GRID_TOP;
        if (changesRules() && !state.rules().standard()) {
            durationInput = minutesField(left, y, 32, Integer.toString(state.minutes()));
            button(left + 36, y, half() - 36, "Применить", true, false, this::submitDuration);
            button(left, y + ROW, 24, "−", state.minutes() > 1, false,
                    () -> send(Action.DURATION, state.minutes() - 1));
            button(left + 28, y + ROW, 24, "+", state.minutes() < 60, false,
                    () -> send(Action.DURATION, state.minutes() + 1));
            button(left + 56, y + ROW, 28, "+5", state.minutes() < 60, false,
                    () -> send(Action.DURATION, Math.min(60, state.minutes() + 5)));
            button(left, y + 2 * ROW, half(), "Задержка и выходы", true, false, () -> navigate(Page.TIMES));
        }
        button(left, y + 3 * ROW, half(), "Доступные классы", changesRules(), false, () -> navigate(Page.BANS));
        for (var mode : RoundRules.Mode.values()) {
            button(second(), y + mode.ordinal() * ROW, half(), mode.label, changesRules(), state.rules().mode() == mode,
                    () -> send(Action.MODE, mode.ordinal()));
        }
        int options = y + 4 * ROW;
        button(second(), options, half(), "Доступ · " + visibilityName(state.visibility()),
                state.host(), false, () -> {
                    var choices = java.util.List.of("", "invite", "public", "ranked");
                    int next = (choices.indexOf(state.visibility()) + 1) % choices.size();
                    if (next == 3 && !state.rules().standard()) next = 0;
                    send(Action.VISIBILITY, 0, choices.get(next));
                });
        button(second(), options + ROW, half(), state.random() ? "Роли · случайно" : "Роли · вручную",
                changesRules(), state.random(), () -> send(Action.RANDOM, state.random() ? 0 : 1));
        if (FacilitySystems.supported(state.rules())) {
            for (var event : FacilitySystems.Emergency.values()) {
                var modifier = event.modifier;
                button(left, y + (event.ordinal() + 4) * ROW, half(),
                        (state.enabled(modifier) ? "✓ " : "□ ") + event.label, changesRules(), state.enabled(modifier),
                        () -> send(Action.MODIFIER, modifier.ordinal()));
            }
        }
        if (state.rules().standard()) return;
        for (Modifier modifier : Modifier.values()) {
            if (modifier.emergency()) continue;
            button(left, y + (modifier.ordinal() + 4) * ROW, half(),
                    (state.enabled(modifier) ? "✓ " : "") + modifier.label, changesRules() && !state.rules().standard(), state.enabled(modifier),
                    () -> send(Action.MODIFIER, modifier.ordinal()));
        }
    }

    private static String visibilityName(String value) {
        return switch (value) {
            case "invite" -> "По приглашению";
            case "public" -> "Публичное";
            case "ranked" -> "Рейтинговое";
            default -> "Локальное";
        };
    }

    private static final String[] TIME_LABELS = {
        "Задержка охотника, с", "Грузовой лифт, мин", "Служебный лифт, мин", "Главный выход 2, мин", "Главный выход 1, мин"
    };

    private void buildTimes() {
        String[] times = state.rules().times().split(" ");
        for (int i = 0; i < timeInputs.length; i++) {
            var input = new EditBox(f_96547_, left + 116, content + 18 + i * ROW, 36, 16, label(TIME_LABELS[i]));
            input.m_94199_(i == 0 ? 3 : 2);
            input.m_94153_(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
            input.m_94144_(times[i]);
            m_142416_(input);
            timeInputs[i] = input;
        }
        button(left, content + 18 + 5 * ROW, 88, "Применить", true, true, this::submitTimes);
        button(left + 94, content + 18 + 5 * ROW, 58, "Назад", true, false, () -> navigate(Page.RULES));
    }

    private void submitTimes() {
        String times = java.util.Arrays.stream(timeInputs).map(EditBox::m_94155_).collect(java.util.stream.Collectors.joining(" "));
        try {
            state.rules().withTimes(times);
        } catch (IllegalArgumentException ex) {
            notify("Задержка 0–600 с, время выходов 0–60 мин.");
            return;
        }
        HealthSync.request(Action.EXIT_TIMES, 0, times);
    }

    private EditBox minutesField(int x, int y, int width, String current) {
        var input = new EditBox(f_96547_, x, y, width, 16, label("Длительность раунда в минутах"));
        input.m_94199_(2);
        input.m_94153_(value -> value.chars().allMatch(ch -> ch >= '0' && ch <= '9'));
        input.m_94144_(current);
        m_142416_(input);
        return input;
    }

    private void submitDuration() {
        if (durationInput == null) return;
        String value = durationInput.m_94155_();
        int minutes = value.isEmpty() ? 0 : Integer.parseInt(value);
        if (minutes < 1 || minutes > 60) {
            notify("Введите от 1 до 60 минут.");
            return;
        }
        send(Action.DURATION, minutes);
    }

    void focusChat() {
        if (!canChat()) return;
        if (chatInput == null) {
            chatExpanded = true;
            build();
        }
        if (chatInput != null) m_264313_(chatInput);
    }

    private void closeChat() {
        chatExpanded = false;
        build();
    }

    private void selectChat(boolean general) {
        if (generalChat == general) return;
        generalChat = general;
        chatScroll = 0;
        build();
    }

    private void buildChat(boolean focused) {
        chatLeft = chatDocked ? right + 22 : left;
        chatRight = chatDocked ? f_96543_ - 18 : right;
        chatBottom = f_96544_ - (chatDocked || chatExpanded ? 24 : 21);
        boolean inline = !chatDocked && !chatExpanded;
        int y = chatBottom - ROW;
        chatTop = inline ? y : Math.max(60, f_96544_ - 200);
        int sendWidth = inline ? 19 : Math.min(72, (chatRight - chatLeft) / 2);
        int channelWidth = inline ? 42 : 58;
        int inputX = inline ? chatLeft + 2 * channelWidth + 26 : chatLeft + 1;
        chatInput = new EditBox(f_96547_, inputX, y + 1, chatRight - inputX - sendWidth - 5, ROW, label("Сообщение"));
        chatInput.m_94199_(180);
        chatInput.m_94144_(chatDraft);
        String hint = f_96547_.m_92834_("Сообщение…", Math.max(1, chatInput.m_5711_() - 9));
        chatInput.m_94167_(chatDraft.isEmpty() ? hint : null);
        var input = chatInput;
        input.m_94151_(value -> input.m_94167_(value.isEmpty() ? hint : null));
        m_142416_(chatInput);
        button(chatRight - sendWidth, y, sendWidth, inline ? "↑" : "Отправить", true, true, this::sendChat)
                .m_257544_(Tooltip.m_257550_(label("Отправить")));
        ((FlatButton) button(chatLeft, chatTop, channelWidth, "Общий", true, generalChat, () -> selectChat(true))).fit = true;
        ((FlatButton) button(chatLeft + channelWidth + 3, chatTop, channelWidth, "Лобби", editable(),
                !generalChat, () -> selectChat(false))).fit = true;
        if (inline) button(chatLeft + 2 * channelWidth + 6, chatTop, 17, "…", true, false, () -> {
            chatExpanded = true;
            build();
        }).m_257544_(Tooltip.m_257550_(label("История чата")));
        if (chatExpanded) button(chatRight - 18, chatTop - 1, 18, "×", true, false, this::closeChat);
        if (focused) m_264313_(chatInput);
    }

    private void buildWeekly() {
        boolean tall = chatDocked && f_96544_ >= 350;
        int x = chatDocked ? chatLeft : menuX;
        int width = chatDocked ? chatRight - chatLeft : Math.min(162, releasesX - menuX - 6);
        int y = chatDocked ? chatTop - (tall ? 68 : 21) : 5;
        var card = new FlatButton(x, y, width, tall ? 61 : 17, "Операции недели",
                page == Page.EXTRAS && extrasSection == LobbyExtras.Section.WEEK, () -> extras(LobbyExtras.Section.WEEK));
        card.owner = this;
        card.weekly = true;
        m_142416_(card);
    }

    private void renderWeekly(GuiGraphics g, FlatButton card, int x, int y, int width, int height) {
        g.m_280509_(x, y, x + width, y + height, card.m_93696_() ? 0xb832373b : 0xba13171b);
        g.m_280509_(x, y + height - 1, x + width, y + height, palette().border);
        String time = LobbyExtras.refreshLabel();
        int timerWidth = f_96547_.m_92895_(time);
        line(g, "Операции недели", x + 5, y + 5, width - timerWidth - 14, LIGHT);
        line(g, time, x + width - timerWidth - 5, y + 5, timerWidth, MUTED);
        if (height <= 17) return;
        var profile = state.stats().extras();
        int row = y + 20;
        for (int index : profile.operations()) {
            LobbyExtras.renderOperation(g, f_96547_, profile, index, x + 5, row, width - 10);
            row += 12;
        }
        if (row == y + 20) line(g, "Загрузка заданий…", x + 5, row, width - 10, MUTED);
    }

    private void buildWatch() {
        int rows = Math.max(1, (bottom - content - 38) / ROW);
        int pageSize = rows * 2;
        int maxPage = Math.max(0, (state.watchable().size() - 1) / pageSize);
        watchPage = Math.min(watchPage, maxPage);
        int end = Math.min(state.watchable().size(), (watchPage + 1) * pageSize);
        for (int i = watchPage * pageSize; i < end; i++) {
            String name = state.watchable().get(i);
            int index = i - watchPage * pageSize;
            button(index % 2 == 0 ? left : second(), content + 15 + index / 2 * ROW, half(), name,
                    true, false, () -> watch(name));
        }
        button(left, bottom - ROW, half(), "В меню", true, false, () -> navigate(Page.GAME));
        if (maxPage > 0) {
            button(second(), bottom - ROW, 30, "‹", watchPage > 0, false, () -> { watchPage--; build(); });
            button(second() + 34, bottom - ROW, 30, "›", watchPage < maxPage, false, () -> { watchPage++; build(); });
        }
    }

    private void watch(String name) {
        HealthSync.request(Action.WATCH, 0, name);
        if (!name.isEmpty()) {
            LobbyTransition.watch(name);
            f_96541_.f_91066_.m_92157_(net.minecraft.client.CameraType.FIRST_PERSON);
        }
        m_7379_();
    }

    private void buildVoice(int y) {
        var config = de.maxhenkel.voicechat.VoicechatClient.CLIENT_CONFIG;
        var state = de.maxhenkel.voicechat.voice.client.ClientManager.getPlayerStateManager();
        if (config == null || state == null) return;
        boolean setup = de.maxhenkel.voicechat.gui.onboarding.OnboardingManager.isOnboarding();
        button(settingsLeft, y, half(), setup ? "Включить голосовой чат" : state.isDisabled() ? "Чат выключен" : "Чат включён",
                true, !setup && !state.isDisabled(), () -> {
                    if (setup) {
                        de.maxhenkel.voicechat.gui.onboarding.OnboardingManager.finishOnboarding();
                        f_96541_.m_91152_(this);
                    } else {
                        state.setDisabled(!state.isDisabled());
                        build();
                    }
                });
        button(second(), y, half(), state.isMuted() ? "Микрофон выключен" : "Микрофон включён",
                !setup, !state.isMuted(), () -> {
                    state.setMuted(!state.isMuted());
                    build();
                });
        var mode = de.maxhenkel.voicechat.voice.client.MicrophoneActivationType.PTT;
        boolean push = config.microphoneActivationType.get() == mode;
        button(settingsLeft, y + ROW, half(), push ? "Передача · по кнопке" : "Передача · по голосу", true, push, () -> {
            config.microphoneActivationType.set(push ? de.maxhenkel.voicechat.voice.client.MicrophoneActivationType.VOICE : mode).save();
            reloadVoice();
            build();
        });
        var key = de.maxhenkel.voicechat.voice.client.KeyEvents.KEY_PTT;
        if (key != null) {
            button(second(), y + ROW, half(), "Говорить · " + (rebinding == key ? "Нажмите клавишу" : BindingLabel.of(key)),
                    true, rebinding == key, () -> { rebinding = key; build(); });
        }
        deviceButton(settingsLeft, y + ROW * 2, "Микрофон", config.microphone, true);
        deviceButton(settingsLeft, y + ROW * 3, "Вывод", config.speaker, false);
        m_142416_(new AudioSlider(settingsLeft, y + ROW * 4, "Громкость", 0, 3, config.voiceChatVolume.get(), value ->
                config.voiceChatVolume.set(value).save(), true));
        m_142416_(new AudioSlider(second(), y + ROW * 4, "Усиление", -40, 24, config.microphoneGain.get(), value ->
                config.microphoneGain.set(value).save(), false));
        if (!push) {
            m_142416_(new AudioSlider(settingsLeft, y + ROW * 5, "Порог", -127, 0, config.voiceActivationThreshold.get(),
                    value -> config.voiceActivationThreshold.set(value).save(), false));
        }
        button(settingsLeft, y + ROW * 6, half(), "Тест · микрофон", !setup, false, () -> testVoice(false));
        button(second(), y + ROW * 6, half(), "Тест · интерком", !setup, false, () -> testVoice(true));
        button(second(), y + ROW * 5, half(), "Акустика", true, false, () -> {
            settings = Settings.ACOUSTICS;
            build();
        });
    }

    private void deviceButton(int x, int y, String name,
            de.maxhenkel.voicechat.configbuilder.entry.ConfigEntry<String> entry, boolean microphone) {
        String current = entry.get();
        String label = current.isEmpty() ? "По умолчанию" : current;
        var widget = button(x, y, right - settingsLeft, name + " · " + label, true, false, () -> {
            var devices = new ArrayList<String>();
            devices.add("");
            devices.addAll(microphone ? de.maxhenkel.voicechat.voice.client.microphone.MicrophoneManager.deviceNames()
                    : de.maxhenkel.voicechat.voice.client.SoundManager.getAllSpeakers());
            entry.set(devices.get((devices.indexOf(current) + 1) % devices.size())).save();
            reloadVoice();
            build();
        });
        widget.m_257544_(Tooltip.m_257550_(label(label + " · Нажмите для смены устройства")));
    }

    private void testVoice(boolean radio) {
        if (voiceTest.start(radio, () -> notify("Не удалось воспроизвести тест."))) {
            notify(radio ? "Интерком · говорите 3 секунды" : "Микрофон · говорите 3 секунды");
        } else notify("Включите микрофон и дождитесь завершения теста.");
    }

    @Override public void m_7861_() {
        voiceTest.stop();
        super.m_7861_();
    }

    private static void reloadVoice() {
        var voice = de.maxhenkel.voicechat.voice.client.ClientManager.getClient();
        if (voice != null) voice.reloadAudio();
    }

    private void buildAcoustics(int y) {
        var config = com.sonicether.soundphysics.SoundPhysicsMod.CONFIG;
        if (config == null) return;
        acousticToggle(settingsLeft, y, "Обработка звука", config.enabled);
        acousticToggle(second(), y, "Обработка голосов", config.simpleVoiceChatIntegration);
        acousticToggle(settingsLeft, y + ROW, "Направление звука", config.soundDirectionEvaluation);
        acousticToggle(second(), y + ROW, "Слышать своё эхо", config.hearSelf);
        m_142416_(new AudioSlider(settingsLeft, y + ROW * 2, "Эхо", 0.1, 2, config.reverbGain.get(), value -> {
            config.reverbGain.set(value.floatValue()).save();
            config.reloadClient();
        }, true));
        m_142416_(new AudioSlider(second(), y + ROW * 2, "Стены", 0, 3, config.defaultBlockOcclusionFactor.get(),
                value -> config.defaultBlockOcclusionFactor.set(value.floatValue()).save(), true));
        m_142416_(new AudioSlider(settingsLeft, y + ROW * 3, "Затухание", 0.1, 1, config.attenuationFactor.get(),
                value -> config.attenuationFactor.set(value.floatValue()).save(), true));
        button(second(), y + ROW * 3, half(), "Сбросить акустику", true, false, () -> {
            config.enabled.reset().save();
            config.simpleVoiceChatIntegration.reset().save();
            config.soundDirectionEvaluation.reset().save();
            config.hearSelf.reset().save();
            config.reverbGain.reset().save();
            config.defaultBlockOcclusionFactor.reset().save();
            config.attenuationFactor.reset().save();
            config.reloadClient();
            build();
        });
    }

    private void acousticToggle(int x, int y, String name,
            de.maxhenkel.sound_physics_remastered.configbuilder.entry.ConfigEntry<Boolean> entry) {
        button(x, y, half(), name + (entry.get() ? " · Вкл" : " · Выкл"), true, entry.get(), () -> {
            entry.set(!entry.get()).save();
            build();
        });
    }

    private final class AudioSlider extends AbstractSliderButton {
        private final String name;
        private final double minimum;
        private final double maximum;
        private final boolean percent;
        private final java.util.function.Consumer<Double> update;

        AudioSlider(int x, int y, String name, double minimum, double maximum, double value,
                    java.util.function.Consumer<Double> update, boolean percent) {
            super(x, y, half(), 17, label(""), Math.max(0, Math.min(1, (value - minimum) / (maximum - minimum))));
            this.name = name;
            this.minimum = minimum;
            this.maximum = maximum;
            this.update = update;
            this.percent = percent;
            m_5695_();
        }

        private double value() {
            return minimum + f_93577_ * (maximum - minimum);
        }

        @Override
        protected void m_5695_() {
            m_93666_(label(name + " · " + (percent ? Math.round(value() * 100) + "%" : Math.round(value()) + " дБ")));
        }

        @Override
        protected void m_5697_() {
            update.accept(percent ? Math.round(value() * 100) / 100.0 : (double) Math.round(value()));
        }

        @Override
        public void m_87963_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = m_252754_(), y = m_252907_(), width = m_5711_();
            graphics.m_280509_(x, y, x + width, y + 17, palette().panel);
            graphics.m_280509_(x, y + 15, x + width, y + 17, palette().border);
            graphics.m_280509_(x, y + 15, x + (int) Math.round(f_93577_ * width), y + 17, palette().accent);
            line(graphics, m_6035_().getString(), x + 5, y + 4, width - 10, LIGHT);
        }
    }

    private void buildSettings() {
        int tabWidth = settingsLeft - left - GAP;
        for (Settings tab : Settings.values()) {
            String name = switch (tab) {
                case MUSIC -> "Музыка";
                case PALETTE -> "Палитра";
                case KEYS -> "Бинды";
                case VOICE -> "Голос";
                case ACOUSTICS -> "Акустика";
                case UPDATES -> "Обновления";
            };
            var tabButton = (FlatButton) button(left, content + tab.ordinal() * (ROW + 3), tabWidth, name, true, settings == tab,
                    () -> { changePage(false); settings = tab; rebinding = null; build(); });
            tabButton.fit = true;
        }
        var minecraft = (FlatButton) button(left, content + Settings.values().length * (ROW + 3), tabWidth,
                MenuFrame.label("lockdown.menu.minecraft").getString(), true, false,
                () -> f_96541_.m_91152_(new VanillaSettingsScreen(this)));
        minecraft.fit = true;
        int y = content + 21;
        if (settings == Settings.UPDATES) {
            var prefs = LobbyPreferences.get();
            for (boolean auto : new boolean[]{false, true}) {
                var choice = (FlatButton) button(settingsLeft, y + (auto ? ROW : 0), right - settingsLeft,
                        auto ? "Скачивать автоматически" : "Только уведомлять", true, auto == prefs.autoUpdate, () -> {
                            prefs.autoUpdate = auto;
                            prefs.save();
                            if (auto) ModUpdates.automatic(f_96541_);
                            build();
                        });
                choice.fit = true;
            }
        } else if (settings == Settings.MUSIC) {
            m_142416_(new VolumeSlider(settingsLeft, y, half(), false));
            m_142416_(new VolumeSlider(second(), y, half(), true));
            button(settingsLeft, y + ROW, half(), "Следующий трек", true, false, () -> LobbyMusic.skip(f_96541_));
            int trackY = y + 2 * ROW + 2;
            var tracks = Arrays.stream(LobbyMusic.Track.values()).filter(LobbyMusic.Track::available).toList();
            int amount = Math.max(1, (bottom - trackY - ROW) / ROW);
            int last = (tracks.size() - 1) / amount;
            playlistPage = Math.min(playlistPage, last);
            for (var track : tracks.subList(playlistPage * amount, Math.min(tracks.size(), (playlistPage + 1) * amount))) {
                var widget = button(settingsLeft, trackY, right - settingsLeft, (track.enabled() ? "✓ " : "× ") + track.title,
                        true, track.enabled(), () -> { LobbyMusic.toggle(track); build(); });
                widget.m_257544_(Tooltip.m_257550_(label(track.enabled() ? "Убрать из плейлиста" : "Вернуть в плейлист")));
                trackY += ROW;
            }
            if (last > 0) {
                button(settingsLeft, bottom - ROW, half(), "‹", playlistPage > 0, false, () -> { playlistPage--; build(); });
                button(second(), bottom - ROW, half(), "›", playlistPage < last, false, () -> { playlistPage++; build(); });
            }
        } else if (settings == Settings.VOICE) {
            buildVoice(y);
        } else if (settings == Settings.ACOUSTICS) {
            buildAcoustics(y);
        } else if (settings == Settings.PALETTE) {
            buildPalette(y);
        } else {
            KeyMapping[] keys = LobbyClient.keys();
            String[] names = {"Меню", "Чат лобби", "Способность 1", "Способность 2", "Способность 3", "Наблюдение",
                    "Граб", "Удар", "Обоняние", "Смягчение", "Ползание"};
            for (int i = 0; i < keys.length; i++) {
                KeyMapping key = keys[i];
                int x = i % 2 == 0 ? settingsLeft : second();
                var clash = LobbyClient.conflictFor(key, f_96541_);
                var widget = button(x, y + i / 2 * 20, half(), (clash == null ? "" : "! ") + names[i] + " · "
                                + (rebinding == key ? "Нажмите клавишу" : BindingLabel.of(key)),
                        true, rebinding == key, () -> { rebinding = key; build(); });
                ((FlatButton) widget).binding = key;
                widget.m_257544_(Tooltip.m_257550_(label(names[i] + " · " + BindingLabel.of(key)
                        + (clash == null ? "" : " · Конфликт с " + Component.m_237115_(clash.m_90860_()).getString()))));
            }
        }
    }

    private void buildPalette(int y) {
        var preferences = LobbyPreferences.get();
        var choices = LobbyPreferences.Palette.values();
        int column = (right - settingsLeft - 2 * GAP) / 3;
        for (int i = 0; i < choices.length; i++) {
            var choice = choices[i];
            var widget = (FlatButton) button(settingsLeft + i % 3 * (column + GAP),
                    y + i / 3 * ROW, column, choice.label, true, preferences.palette == choice, () -> {
                        preferences.palette = choice;
                        preferences.save();
                        build();
                    });
            widget.paletteChoice = choice;
        }
        int top = y + 3 * ROW + 5;
        int size = Math.max(32, Math.min(87, Math.min(bottom + 18 - top, right - settingsLeft - 75)));
        colorPicker = new LobbyColorPicker(f_96547_, settingsLeft, top, size, right - settingsLeft);
        m_142416_(colorPicker.input());
    }

    @Override
    public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var matrix = graphics.m_280168_();
        matrix.m_85836_();
        matrix.m_85841_(scale, scale, 1);
        renderScale = scale;
        try {
            drawMenu(graphics, (int) (mouseX / scale), (int) (mouseY / scale), partialTick);
        } finally {
            renderScale = 1;
            matrix.m_85849_();
        }
    }

    public void connecting(GuiGraphics g, net.minecraft.network.chat.Component status, Button cancel, int width, int height) {
        int x = Math.round(left * scale);
        int y = Math.round(content * scale);
        int end = Math.round(right * scale);
        if (end <= x || end > width || y >= height - 40) {
            x = width / 4;
            y = height / 2;
            end = width - x;
        }
        g.m_280509_(0, 0, width, height, palette().background);
        LobbyBackground.render(g, width, height, palette().background);
        MenuFrame.brand(g, f_96547_, Math.round(menuX * scale), y);
        for (var child : m_6702_()) {
            if (child instanceof FlatButton button && button.m_252754_() == menuX) {
                var old = button.f_93623_;
                button.f_93623_ = false;
                var pose = g.m_280168_();
                pose.m_85836_();
                pose.m_85841_(scale, scale, 1);
                button.m_88315_(g, -1, -1, 0);
                pose.m_85849_();
                button.f_93623_ = old;
            }
        }
        MenuFrame.text(g, f_96547_, MenuFrame.label("lockdown.menu.connect"), x, y, end - x, LIGHT);
        MenuFrame.text(g, f_96547_, status, x, y + 22, end - x - 83, MUTED);
        MenuFrame.place(cancel, end - 78, y + 17, 78, 18);
    }

    private void drawMenu(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var palette = palette();
        graphics.m_280509_(0, 0, f_96543_, f_96544_, palette.background);
        if (state.phase() == Lockdown.Phase.LOBBY || state.phase() == Lockdown.Phase.COUNTDOWN) {
            LobbyBackground.render(graphics, f_96543_, f_96544_, palette.background);
        }
        motion.frame();
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (state.phase() == Lockdown.Phase.COUNTDOWN) {
            renderCountdown(graphics);
            super.m_88315_(graphics, mouseX, mouseY, partialTick);
            return;
        }
        motion.page(graphics, left, content, right, bottom);
        graphics.m_280509_(left - 8, content, left - 7, bottom, palette.border);
        int statsY = content + 6;
        var pose = graphics.m_280168_();
        pose.m_85836_();
        String title = m_96636_().getString();
        int titleWidth = f_96547_.m_92895_(title);
        var layout = titleLayout();
        float titleScale = layout.scale();
        int titleY = layout.y(), titleHeight = layout.height();
        float opening = motion.title();
        int middle = titleY + titleHeight / 2;
        int extent = Math.round(titleHeight * opening / 2);
        int end = menuX + (int) Math.ceil(titleWidth * titleScale);
        if (opening < 1) {
            graphics.m_280509_(menuX, middle, end, middle + 1, LIGHT);
            LobbyScreen.clip(graphics, menuX, middle - extent, end, middle + extent + 1);
        }
        pose.m_252880_(menuX, titleY, 0);
        pose.m_85841_(titleScale, titleScale, 1);
        line(graphics, title, 0, 0, titleWidth, LIGHT);
        pose.m_85849_();
        if (opening < 1) graphics.m_280618_();
        if (!chatExpanded && page == Page.PROFILE) motion.stats(graphics, second(), statsY, half(), 13, 14);
        if (standalone() && opening >= 1) line(graphics, DirectoryHttp.VERSION, menuX, Math.min(titleY + titleHeight + 3, content - 10), 70, MUTED);

        if (!chatExpanded) {
            float progress = motion.pageProgress(content, content);
            pose.m_85836_();
            pose.m_85837_((1 - progress) * 8, 0, 0);
            graphics.m_280246_(1, 1, 1, progress);
            if (!pane.active()) renderContent(graphics);
            graphics.m_280262_();
            graphics.m_280246_(1, 1, 1, 1);
            pose.m_85849_();
        }
        if (chatInput != null && (chatDocked || chatExpanded)) renderChat(graphics);
        if (!chatExpanded) {
            var notes = firstRelease != null ? firstRelease : offeredRelease != null ? offeredRelease : ReleaseNotes.installed();
            if (notes == null && !ReleaseNotes.notes().isEmpty()) notes = ReleaseNotes.notes().get(0);
            int header = offeredRelease == null && update == null ? 0 : 19;
            releases.layout(f_96547_, notes, releasesX, 8 + header, releasesWidth, Math.max(20, releasesHeight - header));
            releases.render(graphics, f_96547_, mouseX, mouseY);
        }
        if (!chatExpanded) pane.draw(graphics, mouseX, mouseY, partialTick, scale);
        if (colorPicker != null) colorPicker.render(graphics, f_96547_);
        super.m_88315_(graphics, mouseX, mouseY, partialTick);
        if (!chatExpanded && (page == Page.TIMES || page == Page.RULES)) {
            schedule.render(graphics, state.rules(), state.minutes(), left, content - 38, right - left, mouseX, mouseY);
        }
        if (!chatExpanded && (page == Page.CLASSES || page == Page.BANS)) {
            int height = Math.min(86, content - titleY - titleHeight - 14);
            int top = content - height - 6;
            if (height < 58 && page != Page.BANS) {
                height = 58;
                top = content - height - 4;
            }
            preview.classes(graphics, state, left, top, right - left, height, mouseX, mouseY,
                    f_96543_, f_96544_, page != Page.BANS);
        }
        if (!chatExpanded && page == Page.SHOP) {
            shopSkills.render(graphics, f_96547_, mouseX, mouseY);
        }
        if (returning != null) {
            float p = LobbyTransition.ease(LobbyTransition.now() - returnAt, 540);
            returning.returnToMenu(graphics, left + half() / 2, content - 17, f_96543_, f_96544_, p);
            if (p >= 1) returning = null;
        }

        renderFooter(graphics);
        renderCancelled(graphics);
    }

    private void renderFooter(GuiGraphics graphics) {
        int y = f_96544_ - 16;
        var current = LobbyMusic.current();
        if (current != track) {
            previousTrack = track;
            track = current;
            trackAt = LobbyTransition.now();
            seeking = false;
        }
        if (noticeTicks > 0 || current == null) {
            line(graphics, noticeTicks > 0 ? notice : state.locked() || standalone() && page == Page.PLAY ? "" : "Esc · Назад",
                    left, y, right - left, noticeTicks > 0 ? palette().accent : MUTED);
            return;
        }
        int shift = Math.round(11 * LobbyTransition.ease(LobbyTransition.now() - trackAt, 260));
        LobbyScreen.clip(graphics, left, y, right, y + 10);
        if (previousTrack != null && shift < 11) line(graphics, "♪ " + previousTrack.title, left, y - shift, right - left, MUTED);
        line(graphics, "♪ " + track.title, left, y + 11 - shift, right - left, LIGHT);
        graphics.m_280618_();
        double fraction = seeking ? seekFraction : LobbyMusic.progress();
        graphics.m_280509_(left, y + 11, right, y + 13, 0x99666666);
        graphics.m_280509_(left, y + 11, left + (int) ((right - left) * fraction), y + 13, LIGHT);
    }

    private void seek(double x) {
        seekFraction = Math.max(0, Math.min(1, (x - left) / (right - left)));
    }

    @Override public boolean m_7979_(double x, double y, int button, double dx, double dy) {
        x /= scale;
        y /= scale;
        dx /= scale;
        dy /= scale;
        if (!chatExpanded && pane.drag(x, y, button, dx, dy)) return true;
        if (page == Page.EXTRAS && extrasPanel.drag(button, dx)) return true;
        if (rotating && button == 0) {
            skinYaw = (skinYaw + (float) dx * 3) % 360;
            return true;
        }
        if (button == 0 && colorPicker != null && colorPicker.move(x, y)) return true;
        if (!seeking) return super.m_7979_(x, y, button, dx, dy);
        seek(x);
        return true;
    }

    @Override public boolean m_6348_(double x, double y, int button) {
        x /= scale;
        y /= scale;
        if (!chatExpanded && pane.release(x, y, button)) return true;
        if (page == Page.EXTRAS && extrasPanel.release(button)) return true;
        if (button == 0 && rotating) {
            rotating = false;
            return true;
        }
        if (button == 0 && colorPicker != null && colorPicker.release()) return true;
        if (!seeking || button != 0) return super.m_6348_(x, y, button);
        seeking = false;
        seek(x);
        LobbyMusic.seek(f_96541_, seekFraction);
        return true;
    }

    private void renderCountdown(GuiGraphics g) {
        long elapsed = LobbyTransition.now() - countdownAt;
        if (state.seconds() != countdown) {
            countdown = state.seconds();
            countdownAt = LobbyTransition.now();
            elapsed = 0;
        }
        int cx = f_96543_ / 2, cy = f_96544_ / 2;
        float phase = Math.min(1, elapsed / 1000f);
        float alpha = Math.min(1, (1 - phase) * 4);
        var pose = g.m_280168_();
        pose.m_85836_();
        pose.m_85837_(cx, cy, 0);
        float scale = 4 + phase;
        pose.m_85841_(scale, scale, 1);
        String digit = Integer.toString(countdown);
        g.m_280056_(f_96547_, digit, -f_96547_.m_92895_(digit) / 2, -4,
                Math.max(5, Math.round(255 * alpha)) << 24 | 0xffffff, false);
        pose.m_85849_();
        if (state.random() && state.team() != Team.ANY && state.joined()) {
            boolean hunter = countdown == 3 && elapsed < 610 ? (elapsed / 70) % 2 == 0 : state.team() == Team.HUNTER;
            String name = hunter ? "Образец" : "Выживший";
            var icon = new net.minecraft.resources.ResourceLocation("lockdown", "textures/ability/"
                    + (hunter ? "hunter_strike" : "lab_assistant") + ".png");
            g.m_280163_(icon, cx - 8, cy + 30, 0, 0, 16, 16, 16, 16);
            g.m_280056_(f_96547_, name, cx - f_96547_.m_92895_(name) / 2, cy + 52, LIGHT, false);
        }
        countdownCover = countdown == 1 ? LobbyTransition.ease(elapsed - 650, 310) : 0;
        RoundCinematic.corners(g, f_96543_, f_96544_, countdownCover, countdownCover);
    }

    private void renderCancelled(GuiGraphics g) {
        long elapsed = LobbyTransition.now() - cancelledAt;
        if (elapsed >= 480) return;
        float fade = 1 - LobbyTransition.ease(elapsed, 480);
        var pose = g.m_280168_();
        pose.m_85836_();
        pose.m_85837_(0, 0, 300);
        g.m_280509_(0, 0, f_96543_, f_96544_, Math.round(100 * fade) << 24);
        float cover = countdownCover * fade;
        if (cover > 0) RoundCinematic.corners(g, f_96543_, f_96544_, cover, cover);
        pose.m_85849_();
    }

    private void renderRewards(GuiGraphics g) {
        line(g, "Подарки", left, content, half(), LIGHT);
        var gifts = SharedShop.gifts();
        if (gifts.isEmpty()) line(g, "Нет доступных подарков", left, content + 17, half(), MUTED);
        else if (rewardIndex < gifts.size()) {
            var gift = gifts.get(rewardIndex);
            line(g, gift.title(), left, content + 15, half(), LIGHT);
            line(g, gift.points() + " ОА" + (gift.item().isEmpty() ? "" : " · " + gift.item()), left, content + 27, half(), MUTED);
        }
        line(g, "Операции", second(), content, half(), LIGHT);
        int y = content + 15;
        for (var event : SharedShop.events()) {
            if (y + 22 > bottom) break;
            line(g, event.title(), second(), y, half(), LIGHT);
            line(g, event.progress() + "/" + event.goal() + " · " + event.points() + " ОА", second(), y + 11, half(), MUTED);
            y += 28;
        }
    }

    private void renderNews(GuiGraphics g) {
        var items = SharedShop.news();
        if (newsIndex >= items.size()) return;
        var news = items.get(newsIndex);
        line(g, news.title(), left, content, right - left, LIGHT);
        int y = content + 16;
        for (var row : f_96547_.m_92923_(label(news.body()), right - left)) {
            if (y + 11 > bottom - ROW) break;
            g.m_280649_(f_96547_, row, left, y, MUTED, false);
            y += 11;
        }
    }

    private void renderContent(GuiGraphics graphics) {
        switch (page) {
            case PLAY -> {
                line(graphics, "Играть", left, content, right - left, LIGHT);
                if (MatchReturn.available()) line(graphics, MatchReturn.details(), left, content + 5 * ROW + 23, right - left, MUTED);
                line(graphics, SharedShop.status(), left, bottom - 16, right - left, MUTED);
            }
            case LOCAL -> line(graphics, "Локальная игра", left, content, right - left, LIGHT);
            case ONLINE -> online.render(graphics);
            case ADMIN -> adminPanel.render(graphics);
            case REWARDS -> renderRewards(graphics);
            case NEWS -> renderNews(graphics);
            case HISTORY -> {
                line(graphics, "История матчей", left, content, right - left, LIGHT);
                var matches = SharedShop.history();
                if (matches.isEmpty()) line(graphics, "Нет записей", left, content + 18, right - left, MUTED);
                int amount = Math.max(1, (bottom - content - 38) / 17);
                for (int i = 0; i < amount && historyPage * amount + i < matches.size(); i++) {
                    var match = matches.get(historyPage * amount + i);
                    String date = java.time.Instant.ofEpochMilli(match.date()).atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm"));
                    line(graphics, date + " · " + RoundRules.Mode.valueOf(match.mode()).label + " · "
                            + (match.hunter() ? "Образец" : "Выживший") + " · " + (match.won() ? "Победа" : "Поражение")
                            + " · " + match.points() + " ОА", left, content + 18 + i * 17, right - left, LIGHT);
                }
            }
            case GAME -> {
                renderGame(graphics);
                if (state.joined() && state.phase() == Lockdown.Phase.LOBBY && state.host()) {
                    String reason = state.participants() < 2 ? "Нужны два участника"
                            : state.ready().size() < state.participants() ? "Все участники должны быть готовы" : "";
                    line(graphics, reason, left, content + 82, half(), MUTED);
                }
            }
            case PUBLIC, SAVED -> servers.render(graphics, page == Page.SAVED);
            case PROFILE -> {
                ProfileCard.of(state.stats().extras()).draw(graphics, f_96547_, ownName(), left, content - 14, half(), 27);
                line(graphics, SharedShop.label(), second(), content - 12, half(), MUTED);
                if (SharedShop.active()) line(graphics, SharedShop.status(), second(), content, half(), MUTED);
            }
            case EXTRAS -> extrasPanel.render(graphics, mouseX, mouseY);
            case TIMES -> {
                line(graphics, "Время от начала раунда", left, content + 3, right - left, LIGHT);
                for (int i = 0; i < TIME_LABELS.length; i++) {
                    line(graphics, TIME_LABELS[i], left, content + 22 + i * ROW, 113, MUTED);
                }
            }
            case CLASSES, BANS -> {
                line(graphics, "Классы выживших", left, content, half(), MUTED);
                line(graphics, "Классы охотников", second(), content, half(), MUTED);
                if (page == Page.CLASSES && classPages() == 1) {
                    line(graphics, "Выбор виден только вам", left, content + classGridEnd() + ROW + 7, half(), MUTED);
                }
            }
            case RULES -> {
                line(graphics, "Длительность · " + state.minutes() + " мин", left, content, half(), MUTED);
                line(graphics, "Режим игры", second(), content, half(), MUTED);
                int y = content + CLASS_GRID_TOP;
                if (state.rules().standard()) {
                    line(graphics, state.rules().infection() ? "Общий спавн" : "Задержка · " + state.rules().hunterDelay() + " с",
                            left, y + 2, half(), MUTED);
                    if (FacilitySystems.supported(state.rules())) line(graphics, "Аварии", left, y + 2 * ROW + 2, half(), LIGHT);
                    if (state.rules().mode() == RoundRules.Mode.PLUS) {
                        line(graphics, "Таймеры ×2 · ОА ×1,5", left, y + ROW + 2, half(), MUTED);
                    }
                } else {
                    line(graphics, "Очки отключены", second(), y + 6 * ROW + 2, half(), MUTED);
                }
            }
            case WATCH -> line(graphics, state.watchable().isEmpty() ? "Активных игроков нет" : "Выберите игрока",
                    left, content, right - left, MUTED);
            case SHOP, SKINS -> {
                if (page == Page.SHOP && !shopClasses(shopRole.hunter).isEmpty()) {
                    graphics.m_280509_(second(), content + 35, right, classPreviewBottom(), 0x88000000);
                    line(graphics, shopRole.label, second() + 6, content + 39, half() - 12, LIGHT);
                    line(graphics, shopRole.maxHealth() + " ХП · Защита " + shopRole.protection(),
                            second() + 6, content + 50, half() - 12, MUTED);
                    String form = shopRole.hunter ? HunterSkins.form(shopRole, state.stats(), shopRole.defaultForm()) : "";
                    int modelY = classPreviewBottom() - 13;
                    int modelTop = content + 63;
                    int size = Math.min(32, Math.max(9, (modelY - modelTop) / 3));
                    LobbyScreen.clip(graphics, second() + 2, modelTop, right - 2, modelY + 2);
                    preview.dossier(graphics, shopRole, form, second() + half() / 2, modelY, size, skinYaw,
                            !state.stats().extras().selected("POSE:" + shopRole.id()).isEmpty());
                    graphics.m_280618_();
                    line(graphics, "ЛКМ · вращать", second() + 6, classPreviewBottom() - 11, half() - 12, MUTED);
                } else if (page == Page.SKINS) {
                    int cx = second() + half() / 2;
                    graphics.m_280509_(second(), content + 35, right, bottom - 4, 0x88000000);
                    preview.skin(graphics, skin == null ? skinRole.defaultForm() : skin.form(), cx, bottom - 19,
                            Math.min(32, half() / 4), skinYaw);
                    line(graphics, "ЛКМ · вращать", second() + 6, bottom - 15, half() - 8, MUTED);
                }
                line(graphics, "Баланс · " + RoundPoints.format(SharedShop.balance(state.stats())), left, content, half(), LIGHT);
                line(graphics, SharedShop.label() + (SharedShop.active() ? " · " + SharedShop.status() : ""), second(), content, half(), MUTED);
            }
            case SETTINGS -> {
                line(graphics, MenuFrame.label("lockdown.menu.mod").getString(), settingsLeft, content + 4, right - settingsLeft, LIGHT);
                if (settings == Settings.UPDATES) {
                    line(graphics, "Установлено · " + DirectoryHttp.VERSION, settingsLeft, content + 66, right - settingsLeft, LIGHT);
                    line(graphics, ModUpdates.notice(), settingsLeft, content + 81, right - settingsLeft, MUTED);
                } else if (settings == Settings.VOICE) {
                    var connection = de.maxhenkel.voicechat.voice.client.ClientManager.getPlayerStateManager();
                    String status = connection == null || connection.isDisconnected() ? "Голосовой сервер не подключён"
                            : connection.isDisabled() ? "Голосовой чат выключен" : "Голосовой сервер подключён";
                    line(graphics, status, settingsLeft, content + 155, right - settingsLeft, MUTED);
                } else if (settings == Settings.KEYS) {
                    line(graphics, "Клавиатура или мышь. Backspace очищает, Esc отменяет.",
                            settingsLeft, content + 163, right - settingsLeft, MUTED);
                }
            }
        }
    }

    private void renderGame(GuiGraphics graphics) {
        var integrated = f_96541_.m_91092_();
        if (state.phase() == Lockdown.Phase.LOBBY && integrated != null && integrated.m_6992_()) {
            if (!state.joined()) line(graphics, "LAN · " + integrated.m_7010_(), left, content + 89, half(), MUTED);
        }
        if (state.phase() == Lockdown.Phase.COUNTDOWN) {
            line(graphics, "Начало раунда через " + state.seconds() + " сек.", left, content + 5, right - left, LIGHT);
            return;
        }
        if (state.practice()) {
            line(graphics, "Полигон · без наград", left, content + 5, half(), LIGHT);
            return;
        }
        if (state.phase() == Lockdown.Phase.LOBBY && !PlayerProgress.owner && content >= 96) {
            line(graphics, PlayerProgress.mode.label, second(), content - 43, half(), MUTED);
        }
        if (state.phase() != Lockdown.Phase.LOBBY) {
            line(graphics, state.phase() == Lockdown.Phase.WRAP_UP ? "Раунд завершён" : "Раунд идёт",
                    left, content + 5, right - left, LIGHT);
            if (state.canWatch()) {
                line(graphics, "В игре · " + state.watchable().size(), second(), content + 5, half(), MUTED);
                line(graphics, BindingLabel.of(LobbyClient.WATCH) + " · Выбор игрока",
                        left, content + 50, half(), MUTED);
                line(graphics, BindingLabel.of(LobbyClient.MENU) + " · В меню",
                        left, content + 63, half(), MUTED);
            }
            return;
        }
        if (!state.joined()) {
            if (content >= 96) line(graphics, "Лобби", left, content + 5, half(), LIGHT);
            line(graphics, state.rooms().isEmpty() ? "Нет комнат" : "Присоединиться · " + state.rooms().size(),
                    second(), content + 5, half(), MUTED);
            return;
        }
        if (content >= 96) line(graphics, state.random() ? "Роли распределяются случайно" : state.team().label,
                left, content + 5, half(), LIGHT);
        line(graphics, "Игроки · " + state.participants(), second(), content + 5, half(), LIGHT);
        line(graphics, state.rules().mode().label + " · " + state.minutes() + " мин", second(), content + 18, half(), MUTED);
        int rows = Math.max(1, (Math.min(bottom - 3 * ROW, content + 81) - content - 20) / 12 - 1);
        rosterScroll = Math.min(rosterScroll, Math.max(0, state.roster().size() - rows));
        motion.roster(graphics, state, second() + 3, content + 32, half() - 6, rows, rosterScroll);
        if (!state.random()) {
            Team target = state.team();
            if (hoveredTeam != target) {
                hoveredTeam = target;
                preview.select(teamRole(target), target == state.team());
            }
            var role = teamRole(target);
            int modelTop = content + 46 + rows * 12;
            int modelBottom = Math.min(content + 106, bottom - 3 * ROW);
            int size = Math.min(20, (modelBottom - modelTop) / 3);
            if (role != null && size >= 9) {
                LobbyScreen.clip(graphics, second() + 2, modelTop, right - 2, modelBottom);
                String form = role.hunter ? HunterSkins.form(role, state.stats(), role.defaultForm()) : "";
                preview.dossier(graphics, role, form, right - 24, modelBottom, size, 0,
                        !state.stats().extras().selected("POSE:" + role.id()).isEmpty());
                graphics.m_280618_();
            }
        }
    }

    private int wrappedLines(List<String> messages) {
        int count = 0;
        for (String message : messages) count += f_96547_.m_92923_(label(message), Math.max(1, chatRight - chatLeft - 14)).size();
        return count;
    }

    private List<FormattedCharSequence> chatLines() {
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (String message : generalChat ? state.generalChat() : state.chat()) {
            lines.addAll(f_96547_.m_92923_(label(message), chatRight - chatLeft - 14));
        }
        return lines;
    }

    private void renderChat(GuiGraphics graphics) {
        int top = chatTop + 22;
        int end = chatBottom - ROW - 5;
        graphics.m_280509_(chatLeft, top, chatRight, end, palette().panel);
        motion.chat(generalChat ? state.generalChat() : state.chat(), generalChat, chatScroll);
        List<FormattedCharSequence> lines = chatLines();
        int maxLines = Math.max(1, (end - top - 8) / 11);
        chatScroll = Math.min(chatScroll, Math.max(0, lines.size() - maxLines));
        int last = lines.size() - chatScroll;
        if (lines.isEmpty()) {
            line(graphics, "Сообщений пока нет", chatLeft + 7, top + 6, chatRight - chatLeft - 14, MUTED);
            return;
        }
        int index = Math.max(0, last - maxLines);
        int y = end - 4 - (last - index) * 11 + (chatScroll == 0 ? motion.chatOffset() : 0);
        LobbyScreen.clip(graphics, chatLeft, top, chatRight, end);
        for (; index < last; index++) {
            graphics.m_280649_(f_96547_, lines.get(index), chatLeft + 7, y, LIGHT, false);
            y += 11;
        }
        graphics.m_280618_();
        if (chatScroll > 0 && motion.unread() > 0) {
            graphics.m_280509_(chatLeft, end - 16, chatRight, end, 0xee000000);
            line(graphics, "↓ " + motion.unread() + " новых", chatLeft + 6, end - 12, chatRight - chatLeft - 12, LIGHT);
        }
    }

    @Override
    public boolean m_6050_(double mouseX, double mouseY, double delta) {
        mouseX /= scale;
        mouseY /= scale;
        if (!chatExpanded && state.phase() != Lockdown.Phase.COUNTDOWN && releases.wheel(mouseX, mouseY, delta)) return true;
        if (!chatExpanded && pane.scroll(mouseX, mouseY, delta)) return true;
        if (!chatExpanded && page == Page.ADMIN && adminPanel.scroll(mouseX, mouseY, delta)) return true;
        if (!chatExpanded && page == Page.EXTRAS && extrasPanel.scroll(mouseX, mouseY, delta)) return true;
        if (chatInput != null && mouseX >= chatLeft && mouseX < chatRight
                && mouseY >= chatTop && mouseY < chatBottom - ROW) {
            chatScroll = Math.max(0, chatScroll + (delta > 0 ? 2 : -2));
            return true;
        }
        if (!chatExpanded && page == Page.SHOP && shopSkills.scroll(f_96547_, mouseX, mouseY, delta)) return true;
        if (!chatExpanded && page == Page.GAME && mouseX >= second() && mouseX <= right && mouseY >= content) {
            rosterScroll = Math.max(0, rosterScroll + (delta > 0 ? -1 : 1));
            return true;
        }
        return super.m_6050_(mouseX, mouseY, delta);
    }

    @Override
    public boolean m_6375_(double x, double y, int button) {
        x /= scale;
        y /= scale;
        if (state.phase() == Lockdown.Phase.COUNTDOWN) return super.m_6375_(x, y, button);
        if (rebinding == null) {
            if (!chatExpanded && pane.active()) {
                if (pane.in(x, y)) m_7522_(null);
                if (pane.click(x, y, button)) return true;
            }
            if (button == 0 && !chatExpanded && releases.click(f_96541_, this, x, y)) return true;
            if (button == 0 && !chatExpanded && page == Page.SHOP && shopSkills.click(x, y)) return true;
            if (button == 0 && !chatExpanded && (page == Page.SKINS || page == Page.SHOP) && x >= second() && x < right
                    && y >= content + 35 && y < (page == Page.SHOP ? classPreviewBottom() : bottom)) {
                rotating = true;
                return true;
            }
            if (button == 0 && colorPicker != null && colorPicker.click(x, y)) {
                m_7522_(null);
                return true;
            }
            if (button == 0 && track != null && noticeTicks == 0 && x >= left && x <= right && y >= f_96544_ - 8) {
                seeking = true;
                seek(x);
                return true;
            }
            if (button == 0 && chatInput != null && chatScroll > 0 && motion.unread() > 0
                    && x >= chatLeft && x < chatRight && y >= chatBottom - ROW - 21 && y < chatBottom - ROW - 5) {
                chatScroll = 0;
                return true;
            }
            if (super.m_6375_(x, y, button)) return true;
            if (page == Page.EXTRAS && !chatExpanded && extrasPanel.click(x, y, button)) return true;
            if (!canChat() || !LobbyClient.CHAT.m_90830_(button)) return false;
            focusChat();
            return true;
        }
        if (LobbyClient.bindMouse(rebinding, button, f_96541_)) rebinding = null;
        else conflict();
        build();
        return true;
    }

    @Override
    public boolean m_7933_(int key, int scan, int modifiers) {
        if (state.phase() == Lockdown.Phase.COUNTDOWN && key == 256) {
            cancelReady();
            return true;
        }
        if (state.phase() == Lockdown.Phase.COUNTDOWN) return super.m_7933_(key, scan, modifiers);
        if (rebinding != null) {
            if (key == 256 || LobbyClient.bind(rebinding, key, scan, f_96541_)) rebinding = null;
            else conflict();
            build();
            return true;
        }
        if (!chatExpanded && pane.key(key, scan, modifiers)) return true;
        if (page == Page.ONLINE && online.key(key, modifiers)) return true;
        if (page == Page.TIMES && (key == 257 || key == 335)
                && java.util.Arrays.stream(timeInputs).anyMatch(EditBox::m_142518_)) {
            submitTimes();
            return true;
        }
        if ((page == Page.SAVED) && (key == 257 || key == 335) && servers.submit()) return true;
        if (durationInput != null && durationInput.m_142518_() && (key == 257 || key == 335)) {
            submitDuration();
            return true;
        }
        if (chatInput != null && chatInput.m_142518_() && (key == 257 || key == 335)) {
            sendChat();
            return true;
        }
        if (chatExpanded && key == 256) {
            closeChat();
            return true;
        }
        if (canChat() && LobbyClient.CHAT.m_90832_(key, scan)
                && (colorPicker == null || !colorPicker.input().m_142518_())
                && (durationInput == null || !durationInput.m_142518_())
                && (chatInput == null || !chatInput.m_142518_())) {
            focusChat();
            return true;
        }
        return super.m_7933_(key, scan, modifiers);
    }

    @Override
    public boolean m_5534_(char value, int mods) {
        return !chatExpanded && pane.type(value, mods) || super.m_5534_(value, mods);
    }

    @Override public boolean m_7920_(int key, int scan, int mods) {
        return !chatExpanded && pane.releaseKey(key, scan, mods) || super.m_7920_(key, scan, mods);
    }

    @Override
    public boolean m_6913_() {
        return !HealthSync.lobby.locked();
    }

    @Override
    public void m_7379_() {
        if (pane.active()) {
            pane.back();
            return;
        }
        if (page == Page.ONLINE) {
            if (!online.back()) backFromOnline();
            return;
        }
        if (standalone()) {
            pendingWorldAction = null;
            if (page == Page.PUBLIC || page == Page.SAVED) navigate(Page.LOCAL);
            else if (page != Page.PLAY) backToPlay();
            return;
        }
        if (page == Page.HISTORY) {
            backToPlay();
            return;
        }
        if (page == Page.EXTRAS) {
            navigate(extrasReturn);
            return;
        }
        if (page == Page.BANS || page == Page.TIMES) navigate(Page.RULES);
        else if (page == Page.SKINS && wardrobe) navigate(Page.CLASSES);
        else if (page == Page.PROFILE || page == Page.CLASSES || page == Page.RULES || page == Page.SHOP
                || page == Page.SKINS || page == Page.SETTINGS || page == Page.REWARDS || page == Page.NEWS) navigate(Page.GAME);
        else if (!HealthSync.lobby.locked()) super.m_7379_();
    }

    private void publishLan() {
        var integrated = f_96541_.m_91092_();
        if (integrated == null || integrated.m_6992_()) return;
        int port = net.minecraft.util.HttpUtil.m_13939_();
        if (integrated.m_7386_(net.minecraft.world.level.GameType.ADVENTURE, false, port)) {
            notify("Мир открыт в локальной сети на порту " + port + ".");
        } else {
            notify("Не удалось открыть мир в локальной сети.");
        }
        build();
    }

    private void disconnect() {
        var client = f_96541_;
        if (client.f_91073_ == null) return;
        boolean local = client.m_91092_() != null;
        MatchReturn.leaving();
        client.f_91073_.m_7462_();
        if (local) client.m_91320_(new net.minecraft.client.gui.screens.GenericDirtMessageScreen(label("Сохранение мира…")));
        else client.m_91399_();
        client.m_91152_(new net.minecraft.client.gui.screens.TitleScreen());
    }

    @Override
    public boolean m_7043_() {
        return false;
    }

    private void sendChat() {
        if (chatInput == null || chatInput.m_94155_().isBlank()) return;
        HealthSync.request(Action.CHAT, generalChat ? 1 : 0, chatInput.m_94155_().strip());
        chatInput.m_94144_("");
        chatScroll = 0;
        m_264313_(chatInput);
    }

    void notify(String message) {
        notice = message;
        noticeTicks = 120;
    }

    private void conflict() {
        conflict = LobbyClient.conflict;
        conflictAt = LobbyTransition.now();
        notify("Клавиша занята · " + BindingLabel.of(conflict));
    }

    private void send(Action action, int value) {
        send(action, value, "");
    }

    void send(Action action, int value, String message) {
        if (SharedShop.active() && action == Action.BUY_CLASS) SharedShop.buy("class:" + Lockdown.Role.values()[value].id());
        else if (SharedShop.active() && action == Action.BUY_SKIN) SharedShop.buy("skin:" + value);
        else if (SharedShop.active() && action == Action.BUY_EXTRA) SharedShop.buy("extra:" + message);
        else if (SharedShop.active() && action == Action.SELECT_SKIN && (value < 0 || SharedShop.owns("skin:" + value))) {
            var role = value < 0 ? Lockdown.Role.values()[-value - 1] : HunterSkins.byId(value).role();
            SharedShop.equip("skin:" + role.id(), value < 0 ? "" : "skin:" + value);
        } else if (SharedShop.active() && action == Action.EQUIP_EXTRA) {
            var parts = message.split(" ", 2);
            if (parts.length == 1 || SharedShop.owns("extra:" + parts[1]))
                SharedShop.equip(parts[0], parts.length == 1 ? "" : "extra:" + parts[1]);
            else if (!standalone()) HealthSync.request(action, value, message);
        } else if (!standalone()) HealthSync.request(action, value, message);
        else notify("Откройте мир, чтобы применить оформление.");
    }

    private static Component label(String value) {
        return Component.m_237113_(value);
    }

    static LobbyPreferences.Theme palette() {
        return LobbyPreferences.get().theme();
    }

    Button button(int x, int y, int width, String text, boolean enabled, boolean selected, Runnable action) {
        var widget = new FlatButton(x, y, width, ROW - 1, text, selected, action);
        widget.fit = true;
        widget.owner = this;
        widget.f_93623_ = enabled;
        return m_142416_(widget);
    }

    private void line(GuiGraphics graphics, String value, int x, int y, int width, int color) {
        graphics.m_280056_(f_96547_, f_96547_.m_92834_(value, Math.max(1, width)), x, y, color, false);
    }

    static final class FlatButton extends Button {
        private LobbyScreen owner;
        private final boolean selected;
        private Lockdown.Role role;
        boolean locked;
        String price;
        private LobbyProtocol.RoomInfo room;
        private KeyMapping binding;
        private LobbyPreferences.Palette paletteChoice;
        private boolean countdownControl, profile, weekly;
        boolean fit, matchReturn;
        private long hoveredAt, pressedAt;

        FlatButton(int x, int y, int width, String text, boolean selected, Runnable action) {
            this(x, y, width, 17, text, selected, action);
        }

        FlatButton(int x, int y, int width, int height, String text, boolean selected, Runnable action) {
            super(x, y, width, height, label(text), button -> action.run(), f_252438_);
            this.selected = selected;
        }

        @Override
        protected void m_87963_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            var palette = palette();
            if (room != null) {
                ProfileCard.room(graphics, net.minecraft.client.Minecraft.m_91087_().f_91062_, room.title(),
                        room.watchable() ? "Наблюдать" : room.playing() ? "Подготовка" : room.size() >= room.capacity() ? "Заполнено" : "Войти",
                        room.theme(), m_252754_(), m_252907_(), m_5711_(), m_93696_() && f_93623_);
                return;
            }
            int x = m_252754_();
            int y = m_252907_();
            int width = m_5711_();
            if (matchReturn) {
                var font = net.minecraft.client.Minecraft.m_91087_().f_91062_;
                graphics.m_280509_(x, y, x + width, y + 20, 0xe3192126);
                ProfileCard.fit(graphics, font, MatchReturn.button(), x + 5, y + 6, width - 10, palette.accent);
                graphics.m_280509_(x, y + 22, x + width - 21, y + 39, 0xcf15191d);
                ProfileCard.fit(graphics, font, MatchReturn.details(), x + 5, y + 26, width - 31, LIGHT);
                return;
            }
            if (weekly) {
                owner.renderWeekly(graphics, this, x, y, width, m_93694_());
                return;
            }
            if (profile) {
                var font = owner.f_96547_;
                ProfileCard.of(owner.state.stats().extras()).draw(graphics, font, owner.ownName(), x, y, width, m_93694_());
                if (m_93696_()) graphics.m_280509_(x, y + m_93694_() - 1, x + width, y + m_93694_(), palette.accent);
                return;
            }
            boolean hot = f_93623_ && m_93696_();
            long time = LobbyTransition.now();
            if (!hot) hoveredAt = 0;
            else if (hoveredAt == 0) hoveredAt = time;
            float hover = hot ? LobbyTransition.ease(time - hoveredAt, 105) : 0;
            boolean nav = owner != null && x == owner.menuX;
            boolean outgoing = owner != null && owner.motion.outgoing();
            float show = owner == null ? 1 : nav ? owner.motion.buttonProgress(y, owner.navigationY)
                    : outgoing || x >= owner.left && x < owner.right ? owner.motion.opacity(y, owner.content) : 1;
            var pose = graphics.m_280168_();
            pose.m_85836_();
            pose.m_85837_(nav || outgoing ? 0 : (1 - show) * 8, nav ? (1 - show) * 14 : 0, 0);
            graphics.m_280246_(1, 1, 1, show);
            boolean collision = binding != null && (binding == owner.rebinding || binding == owner.conflict)
                    && time - owner.conflictAt < 1400;
            if (!outgoing && role != null && m_93696_() && owner.page != Page.SHOP) owner.preview.select(role, false);
            if (time - pressedAt < 140) y += Math.round(2 * (1 - LobbyTransition.ease(time - pressedAt, 140)));
            int height = m_93694_();
            int fill = countdownControl ? (hot ? 0xcf232323 : 0x99000000)
                    : ((hot ? palette.border : palette.panel) & 0x00ffffff) | (hot ? 0x98000000 : 0x65000000);
            graphics.m_280509_(x, y, x + width, y + height, fill);
            boolean marked = paletteChoice == null ? selected : LobbyPreferences.get().palette == paletteChoice;
            int outline = ((marked || hot ? palette.accent : LobbyScreen.MUTED) & 0x00ffffff)
                    | (marked || hot ? 0x65000000 : 0x26000000);
            graphics.m_280509_(x, y, x + width, y + 1, outline);
            graphics.m_280509_(x, y + height - 1, x + width, y + height, outline);
            graphics.m_280509_(x, y + 1, x + 1, y + height - 1, outline);
            graphics.m_280509_(x + width - 1, y + 1, x + width, y + height - 1, outline);
            if (hover > 0) graphics.m_280509_(x + 2, y + 4, x + 3, y + height - 4, LIGHT);
            if (collision) graphics.m_280509_(x, y + height - 2, x + width, y + height, LIGHT);
            var font = net.minecraft.client.Minecraft.m_91087_().f_91062_;
            int reserve = paletteChoice == null ? 13 : 24;
            if (price != null) {
                int px = x + width - 5 - font.m_92895_(price);
                int py = y + (height - 8) / 2;
                graphics.m_280056_(font, price, px, py, locked ? LIGHT : palette.accent, false);
                if (locked) {
                    graphics.m_280509_(px - 10, py + 3, px - 4, py + 8, LIGHT);
                    graphics.m_280509_(px - 9, py, px - 5, py + 4, LIGHT);
                    graphics.m_280509_(px - 8, py + 1, px - 6, py + 3, 0xff171717);
                }
                reserve += width - (px - x) + (locked ? 10 : 0);
            }
            String raw = m_6035_().getString();
            int available = Math.max(1, width - reserve);
            int color = !f_93623_ ? 0xff777e83 : marked ? palette.accent : LIGHT;
            int textX = x + 6 + Math.round(3 * hover);
            if (fit && font.m_92895_(raw) > available) {
                float scale = available / (float) font.m_92895_(raw);
                pose.m_85836_();
                pose.m_252880_(textX, y + (height - 8 * scale) / 2, 0);
                pose.m_85841_(scale, scale, 1);
                graphics.m_280056_(font, raw, 0, 0, color, false);
                pose.m_85849_();
            } else {
                graphics.m_280056_(font, font.m_92834_(raw, available), textX, y + (height - 8) / 2, color, false);
            }
            if (paletteChoice != null) {
                int rgb = paletteChoice == LobbyPreferences.Palette.CUSTOM
                        ? 0xff000000 | LobbyPreferences.get().customColor() : paletteChoice.theme.accent;
                graphics.m_280509_(x + width - 11, y + 5, x + width - 4, y + height - 5, rgb);
            }
            if (!outgoing && role != null && owner.page != Page.SHOP) owner.preview.stripe(graphics, role, owner.state.banned(role), x, y, width, height);
            graphics.m_280262_();
            graphics.m_280246_(1, 1, 1, 1);
            pose.m_85849_();
        }

        @Override public void m_5716_(double x, double y) {
            pressedAt = LobbyTransition.now();
            super.m_5716_(x, y);
        }
    }

    private final class VolumeSlider extends AbstractSliderButton {
        private final boolean master;

        VolumeSlider(int x, int y, int width, boolean master) {
            super(x, y, width, 16, label(""), master
                    ? f_96541_.f_91066_.m_92147_(net.minecraft.sounds.SoundSource.MASTER)
                    : LobbyPreferences.get().volume / 100.0);
            this.master = master;
            m_5695_();
        }

        @Override
        protected void m_5695_() {
            m_93666_(label((master ? "Звук игры" : "Музыка лобби") + " · " + Math.round(f_93577_ * 100) + "%"));
        }

        @Override
        protected void m_5697_() {
            int volume = (int) Math.round(f_93577_ * 100);
            if (master) {
                f_96541_.f_91066_.m_246669_(net.minecraft.sounds.SoundSource.MASTER).m_231514_(volume / 100.0);
            } else {
                LobbyPreferences.get().volume = volume;
            }
        }

        @Override
        public void m_7691_(double x, double y) {
            super.m_7691_(x, y);
            saveVolume();
        }

        @Override
        public boolean m_7933_(int key, int scan, int modifier) {
            boolean handled = super.m_7933_(key, scan, modifier);
            if (handled) saveVolume();
            return handled;
        }

        private void saveVolume() {
            if (master) f_96541_.f_91066_.m_92140_();
            else LobbyPreferences.get().save();
        }

        @Override
        public void m_87963_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = m_252754_();
            int y = m_252907_();
            int width = m_5711_();
            graphics.m_280509_(x, y, x + width, y + 16, (palette().panel & 0x00ffffff) | 0x65000000);
            graphics.m_280509_(x, y + 14, x + width, y + 16, palette().border);
            graphics.m_280509_(x, y + 14, x + (int) (width * f_93577_), y + 16, palette().accent);
            line(graphics, m_6035_().getString(), x + 5, y + 3, width - 10, LIGHT);
        }
    }
}
