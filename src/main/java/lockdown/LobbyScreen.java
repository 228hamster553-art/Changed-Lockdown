package lockdown;

import java.util.ArrayList;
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

final class LobbyScreen extends Screen {
    enum Page { GAME, CREATE, CLASSES, RULES, TIMES, WATCH, SHOP, SETTINGS }
    private enum Settings { MUSIC, PALETTE, KEYS, VOICE, ACOUSTICS }

    static final int LIGHT = 0xffeff2f3;
    static final int MUTED = 0xffa4adb3;
    private static final int ROW = 18;
    private static final int GAP = 4;
    private static final int CLASS_GRID_TOP = 14;
    private static final int CLASS_ROWS = 4;
    private static final int CLASS_GRID_END = CLASS_GRID_TOP + CLASS_ROWS * ROW;
    private static final int RULES_LABEL_TOP = CLASS_GRID_END + 5;
    private static final int RULES_CONTROL_TOP = RULES_LABEL_TOP + 14;
    private Page page;
    private Settings settings = Settings.MUSIC;
    private State state = State.EMPTY;
    private int menuX;
    private int menuWidth;
    private int navigationY;
    private int left;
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
    private EditBox chatInput;
    private EditBox durationInput;
    private final EditBox[] timeInputs = new EditBox[5];
    private boolean standardCreate = true;
    private String createMinutes = "25";

    static LobbyScreen voice() {
        var menu = new LobbyScreen(Page.SETTINGS);
        menu.settings = Settings.VOICE;
        return menu;
    }

    LobbyScreen() {
        this(Page.GAME);
    }

    LobbyScreen(Page page) {
        super(label("Changed: Lockdown"));
        this.page = page;
    }

    @Override
    protected void m_7856_() {
        state = HealthSync.lobby;
        if (!state.notice().isEmpty()) notify(state.notice());
        if (state.canWatch() && page == Page.GAME) page = Page.WATCH;
        build();
    }

    @Override
    public void m_86600_() {
        State incoming = HealthSync.lobby;
        if (incoming != state) {
            State previous = state;
            state = incoming;
            if (!incoming.notice().isEmpty()) notify(incoming.notice());
            if (previous.phase() == Lockdown.Phase.COUNTDOWN && incoming.phase() != Lockdown.Phase.COUNTDOWN
                    && incoming.phase() != Lockdown.Phase.LOBBY) {
                m_7379_();
                return;
            }
            if (!canOpen(page)) page = Page.GAME;
            if (!controlsEqual(previous, incoming)) build();
        }
        if (chatInput != null) chatInput.m_94120_();
        if (noticeTicks > 0) noticeTicks--;
    }

    private static boolean controlsEqual(State a, State b) {
        return (a.joined() || a.rooms().equals(b.rooms())) && a.exists() == b.exists() && a.joined() == b.joined() && a.host() == b.host()
                && a.random() == b.random() && a.editing() == b.editing() && a.phase() == b.phase()
                && a.locked() == b.locked() && a.canEdit() == b.canEdit()
                && a.minutes() == b.minutes() && a.team() == b.team()
                && a.survivorClass() == b.survivorClass() && a.hunterClass() == b.hunterClass()
                && a.rules().equals(b.rules()) && a.bans() == b.bans() && a.modifiers() == b.modifiers()
                && a.roster().size() == b.roster().size() && a.canWatch() == b.canWatch()
                && a.watchable().equals(b.watchable());
    }

    private boolean editable() {
        return state.joined() && state.phase() == Lockdown.Phase.LOBBY;
    }

    private boolean changesRules() {
        return editable() && (state.host() || state.canEdit());
    }

    private boolean canChat() {
        return state.phase() == Lockdown.Phase.LOBBY && !state.editing();
    }

    private boolean canOpen(Page target) {
        return switch (target) {
            case CREATE -> !state.joined() && state.phase() == Lockdown.Phase.LOBBY;
            case CLASSES -> editable();
            case RULES -> editable();
            case TIMES -> changesRules() && !state.rules().standard();
            case WATCH -> state.canWatch();
            default -> true;
        };
    }

    private void navigate(Page target) {
        if (target == Page.CREATE) standardCreate = true;
        page = target;
        chatExpanded = false;
        rebinding = null;
        build();
    }

    private void build() {
        if (chatInput != null) chatDraft = chatInput.m_94155_();
        boolean focused = chatInput != null && chatInput.m_142518_();
        if (!editable()) generalChat = true;
        if (!canChat()) {
            chatExpanded = false;
            chatDraft = "";
            chatScroll = 0;
        }
        chatInput = null;
        durationInput = null;
        java.util.Arrays.fill(timeInputs, null);
        m_169413_();
        m_7522_(null);
        menuX = f_96543_ >= 400 ? 22 : 12;
        menuWidth = Math.min(104, Math.max(75, f_96543_ / 4));
        left = menuX + menuWidth + 16;
        chatDocked = canChat() && f_96543_ >= 650;
        if (chatDocked) chatExpanded = false;
        right = Math.min(left + 416, f_96543_ - (chatDocked ? 195 : 12));
        bottom = f_96544_ - 43;
        int contentHeight = switch (page) {
            case WATCH -> 153;
            case GAME -> 144;
            case CREATE -> 121;
            case CLASSES -> 109;
            case RULES -> RULES_CONTROL_TOP + Math.max(3, Modifier.values().length) * ROW + 3;
            case TIMES -> 144;
            case SHOP -> 51;
            case SETTINGS -> switch (settings) {
                case MUSIC -> 150;
                case PALETTE -> 59;
                case KEYS -> 139;
                case VOICE -> 151;
                case ACOUSTICS -> 110;
            };
        };
        content = Math.max(61, bottom - contentHeight);

        List<Page> pages = new ArrayList<>();
        for (Page target : List.of(Page.GAME, Page.WATCH, Page.SHOP, Page.SETTINGS)) {
            if (canOpen(target)) pages.add(target);
        }
        int navigationStep = f_96544_ < 325 ? 18 : 23;
        navigationY = bottom - pages.size() * navigationStep + GAP;
        for (int i = 0; i < pages.size(); i++) {
            Page target = pages.get(i);
            String name = switch (target) {
                case GAME -> "Лобби";
                case WATCH -> "Наблюдать";
                case SHOP -> "Магазин";
                case SETTINGS -> "Настройки";
                default -> throw new IllegalStateException("Only top-level pages belong in navigation");
            };
            boolean lobbyPage = page == Page.CREATE || page == Page.CLASSES || page == Page.RULES || page == Page.TIMES;
            m_142416_(new FlatButton(menuX, navigationY + i * navigationStep, menuWidth,
                    navigationStep - 2, name, page == target || (target == Page.GAME && lobbyPage), () -> navigate(target)));
        }

        m_142416_(new FlatButton(menuX, bottom + 7, menuWidth, 20, "Выйти из мира", false, this::disconnect));
        if (chatDocked || chatExpanded) buildChat(focused);
        else if (canChat()) {
            button(right - 58, bottom + 7, 58, "Чат", true, false, this::focusChat);
        }
        if (chatExpanded) return;
        switch (page) {
            case GAME -> buildGame();
            case CREATE -> buildCreate();
            case CLASSES -> buildClasses(false);
            case RULES -> buildRules();
            case TIMES -> buildTimes();
            case WATCH -> buildWatch();
            case SETTINGS -> buildSettings();
            case SHOP -> {}
        }
    }

    private int half() {
        return (right - left - 12) / 2;
    }

    private int second() {
        return right - half();
    }

    private void buildGame() {
        if (state.canEdit()) {
            button(second(), bottom - ROW, half(), "Строительство", true, false, () -> send(Action.EDIT, 0));
        }
        var integrated = f_96541_.m_91092_();
        if (state.phase() == Lockdown.Phase.LOBBY && integrated != null && !integrated.m_6992_()) {
            button(second(), bottom - 2 * ROW, half(), "Открыть по LAN", true, false, this::publishLan);
        }
        if (state.phase() != Lockdown.Phase.LOBBY) {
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
            button(left, content + 23, half(), "Создать лобби", true, true, () -> navigate(Page.CREATE));
            int pages = Math.max(1, (state.rooms().size() + 4) / 5);
            roomPage = Math.min(roomPage, pages - 1);
            for (int i = 0; i < 5 && roomPage * 5 + i < state.rooms().size(); i++) {
                var room = state.rooms().get(roomPage * 5 + i);
                String status = room.playing() ? " · Игра идёт" : room.size() >= room.capacity() ? " · Полная" : "";
                button(second(), content + 20 + i * ROW, half(), room.title() + status,
                        !room.playing() && room.size() < room.capacity(), false, () -> send(Action.JOIN, room.id()));
            }
            if (pages > 1) {
                button(left, content + 47, 28, "‹", roomPage > 0, false, () -> { roomPage--; build(); });
                button(left + 34, content + 47, 28, "›", roomPage + 1 < pages, false, () -> { roomPage++; build(); });
            }
            return;
        }
        int x = left;
        int teamWidth = (half() - GAP * 2) / 3;
        for (Team team : Team.values()) {
            button(x, content + 22, teamWidth, team.label, !state.random(), state.team() == team && !state.random(),
                    () -> send(Action.TEAM, team.ordinal()));
            x += teamWidth + GAP;
        }
        button(left, content + 42, half(), "Выбрать класс", true, false, () -> navigate(Page.CLASSES));
        button(left, content + 61, half(), "Правила раунда", true, false, () -> navigate(Page.RULES));
        int leaveY = content + 80;
        if (changesRules()) {
            button(left, leaveY, half(), state.random() ? "Роли: случайно" : "Роли: вручную",
                    true, state.random(), () -> send(Action.RANDOM, state.random() ? 0 : 1));
            leaveY += 19;
        }
        if (state.host() || state.canEdit()) {
            button(left, leaveY, half(), "Начать раунд", true, true, () -> send(Action.START, 0));
            leaveY += 19;
        }
        button(left, leaveY, half(), "Выйти из лобби", true, false, () -> send(Action.LEAVE, 0));
    }

    private void buildCreate() {
        int col = Math.max(68, (right - left - 6) / 2);
        button(left, content + 20, col, "Стандарт", true, standardCreate, () -> setCreateMode(true));
        button(left + col + 6, content + 20, col, "Свободный", true, !standardCreate, () -> setCreateMode(false));
        if (!standardCreate) {
            durationInput = minutesField(left, content + 59, Math.min(60, half()), createMinutes);
            durationInput.m_94151_(value -> createMinutes = value);
        }
        button(left, content + 82, half(), "Создать игру", true, true, () -> {
            if (standardCreate) HealthSync.request(Action.CREATE, 25, "standard");
            else submitDuration();
        });
    }

    private void setCreateMode(boolean standard) {
        standardCreate = standard;
        build();
    }

    private void buildClasses(boolean bans) {
        int base = content + CLASS_GRID_TOP;
        int col = 0;
        for (Lockdown.Role role : Lockdown.Role.values()) {
            int x = role.hunter ? second() : left;
            int y = base + (col++ % CLASS_ROWS) * ROW;
            boolean banned = state.banned(role);
            boolean selected = role.ordinal() == (role.hunter ? state.hunterClass() : state.survivorClass());
            String title = bans ? (banned ? "× " : "✓ ") + role.label : role.label;
            var widget = button(x, y, half(), title, bans ? changesRules() && !state.rules().standard() : !banned, bans ? banned : selected,
                    () -> send(bans ? Action.BAN : Action.CLASS, role.ordinal()));
            String hint = bans ? (banned ? "Запрещён" : "Разрешён") : role.label + " · " + role.abilityName() + " · " + role.ability;
            widget.m_257544_(Tooltip.m_257550_(label(hint)));
        }
    }

    private void buildRules() {
        buildClasses(true);
        int y = content + RULES_CONTROL_TOP;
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
        for (Modifier modifier : Modifier.values()) {
            button(second(), y + modifier.ordinal() * ROW, half(),
                    (state.enabled(modifier) ? "✓ " : "") + modifier.label, changesRules() && !state.rules().standard(), state.enabled(modifier),
                    () -> send(Action.MODIFIER, modifier.ordinal()));
        }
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
        send(page == Page.RULES ? Action.DURATION : Action.CREATE, minutes);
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
        chatTop = Math.max(60, f_96544_ - 200);
        chatBottom = f_96544_ - 24;
        int sendWidth = 72;
        chatInput = new EditBox(f_96547_, chatLeft + 1, chatBottom - ROW + 1, chatRight - chatLeft - sendWidth - 7,
                ROW, label("Сообщение"));
        chatInput.m_94199_(180);
        chatInput.m_94144_(chatDraft);
        chatInput.m_94167_("Сообщение…");
        m_142416_(chatInput);
        button(chatRight - sendWidth, chatBottom - ROW, sendWidth, "Отправить", true, true, this::sendChat);
        button(chatLeft, chatTop, 60, "Общий", true, generalChat, () -> selectChat(true));
        if (editable()) button(chatLeft + 64, chatTop, 58, "Лобби", true, !generalChat, () -> selectChat(false));
        if (chatExpanded) button(chatRight - 18, chatTop - 1, 18, "×", true, false, this::closeChat);
        if (focused) m_264313_(chatInput);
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
        button(left, bottom - ROW, half(), "Свободная камера", true, false, () -> watch(""));
        if (maxPage > 0) {
            button(second(), bottom - ROW, 30, "‹", watchPage > 0, false, () -> { watchPage--; build(); });
            button(second() + 34, bottom - ROW, 30, "›", watchPage < maxPage, false, () -> { watchPage++; build(); });
        }
    }

    private void watch(String name) {
        HealthSync.request(Action.WATCH, 0, name);
        if (!name.isEmpty()) f_96541_.f_91066_.m_92157_(net.minecraft.client.CameraType.FIRST_PERSON);
        m_7379_();
    }

    private void buildVoice(int y) {
        var config = de.maxhenkel.voicechat.VoicechatClient.CLIENT_CONFIG;
        var state = de.maxhenkel.voicechat.voice.client.ClientManager.getPlayerStateManager();
        if (config == null || state == null) return;
        boolean setup = de.maxhenkel.voicechat.gui.onboarding.OnboardingManager.isOnboarding();
        button(left, y, half(), setup ? "Включить голосовой чат" : state.isDisabled() ? "Чат выключен" : "Чат включён",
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
        button(left, y + ROW, half(), push ? "Передача · по кнопке" : "Передача · по голосу", true, push, () -> {
            config.microphoneActivationType.set(push ? de.maxhenkel.voicechat.voice.client.MicrophoneActivationType.VOICE : mode).save();
            reloadVoice();
            build();
        });
        var key = de.maxhenkel.voicechat.voice.client.KeyEvents.KEY_PTT;
        if (key != null) {
            button(second(), y + ROW, half(), "Говорить · " + (rebinding == key ? "Нажмите кнопку" : key.m_90863_().getString()),
                    true, rebinding == key, () -> { rebinding = key; build(); });
        }
        deviceButton(left, y + ROW * 2, "Микрофон", config.microphone, true);
        deviceButton(left, y + ROW * 3, "Вывод", config.speaker, false);
        m_142416_(new AudioSlider(left, y + ROW * 4, "Громкость", 0, 3, config.voiceChatVolume.get(), value ->
                config.voiceChatVolume.set(value).save(), true));
        m_142416_(new AudioSlider(second(), y + ROW * 4, "Усиление", -40, 24, config.microphoneGain.get(), value ->
                config.microphoneGain.set(value).save(), false));
        if (!push) {
            m_142416_(new AudioSlider(left, y + ROW * 5, "Порог", -127, 0, config.voiceActivationThreshold.get(),
                    value -> config.voiceActivationThreshold.set(value).save(), false));
        }
        button(second(), y + ROW * 5, half(), "Акустика", true, false, () -> {
            settings = Settings.ACOUSTICS;
            build();
        });
    }

    private void deviceButton(int x, int y, String name,
            de.maxhenkel.voicechat.configbuilder.entry.ConfigEntry<String> entry, boolean microphone) {
        String current = entry.get();
        String label = current.isEmpty() ? "По умолчанию" : current;
        var widget = button(x, y, right - left, name + " · " + label, true, false, () -> {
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

    private static void reloadVoice() {
        var voice = de.maxhenkel.voicechat.voice.client.ClientManager.getClient();
        if (voice != null) voice.reloadAudio();
    }

    private void buildAcoustics(int y) {
        var config = com.sonicether.soundphysics.SoundPhysicsMod.CONFIG;
        if (config == null) return;
        acousticToggle(left, y, "Обработка звука", config.enabled);
        acousticToggle(second(), y, "Обработка голосов", config.simpleVoiceChatIntegration);
        acousticToggle(left, y + ROW, "Направление звука", config.soundDirectionEvaluation);
        acousticToggle(second(), y + ROW, "Слышать своё эхо", config.hearSelf);
        m_142416_(new AudioSlider(left, y + ROW * 2, "Эхо", 0.1, 2, config.reverbGain.get(), value -> {
            config.reverbGain.set(value.floatValue()).save();
            config.reloadClient();
        }, true));
        m_142416_(new AudioSlider(second(), y + ROW * 2, "Стены", 0, 3, config.defaultBlockOcclusionFactor.get(),
                value -> config.defaultBlockOcclusionFactor.set(value.floatValue()).save(), true));
        m_142416_(new AudioSlider(left, y + ROW * 3, "Затухание", 0.1, 1, config.attenuationFactor.get(),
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
        int tabWidth = (right - left - 4 * GAP) / 5;
        for (Settings tab : Settings.values()) {
            String name = switch (tab) {
                case MUSIC -> "Музыка";
                case PALETTE -> "Палитра";
                case KEYS -> "Бинды";
                case VOICE -> "Голос";
                case ACOUSTICS -> "Акустика";
            };
            button(left + tab.ordinal() * (tabWidth + GAP), content, tabWidth, name, true, settings == tab,
                    () -> { settings = tab; rebinding = null; build(); });
        }
        int y = content + 21;
        if (settings == Settings.MUSIC) {
            m_142416_(new VolumeSlider(left, y, half(), false));
            m_142416_(new VolumeSlider(second(), y, half(), true));
            button(left, y + ROW, half(), "Следующий трек", true, false, () -> LobbyMusic.skip(f_96541_));
            int trackY = y + 2 * ROW + 2;
            for (LobbyMusic.Track track : LobbyMusic.Track.values()) {
                var widget = button(left, trackY, right - left, (track.enabled() ? "✓ " : "× ") + track.title,
                        true, track.enabled(), () -> { LobbyMusic.toggle(track); build(); });
                widget.m_257544_(Tooltip.m_257550_(label(track.enabled() ? "Убрать из плейлиста" : "Вернуть в плейлист")));
                trackY += ROW;
            }
        } else if (settings == Settings.VOICE) {
            buildVoice(y);
        } else if (settings == Settings.ACOUSTICS) {
            buildAcoustics(y);
        } else if (settings == Settings.PALETTE) {
            for (var palette : LobbyPreferences.Palette.values()) {
                button(left + palette.ordinal() * (tabWidth + GAP), y, tabWidth, palette.label,
                        true, palette == palette(), () -> {
                            LobbyPreferences.get().palette = palette;
                            LobbyPreferences.get().save();
                            build();
                        });
            }
        } else {
            KeyMapping[] keys = LobbyClient.keys();
            String[] names = {"Меню", "Чат лобби", "Навык класса", "Наблюдение",
                    "Граб", "Удар", "Обоняние", "Проникновение", "Колесо охотника", "Навык из колеса", "Ползание"};
            for (int i = 0; i < keys.length; i++) {
                KeyMapping key = keys[i];
                int x = i % 2 == 0 ? left : second();
                var widget = button(x, y + i / 2 * 20, half(), names[i] + " · "
                                + (rebinding == key ? "Нажмите кнопку" : key.m_90863_().getString()),
                        true, rebinding == key, () -> { rebinding = key; build(); });
                widget.m_257544_(Tooltip.m_257550_(label(names[i] + " · " + key.m_90863_().getString())));
            }
        }
    }

    @Override
    public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var palette = palette();
        graphics.m_280509_(0, 0, f_96543_, f_96544_, palette.background);
        graphics.m_280509_(0, 0, f_96543_, 2, palette.accent);
        graphics.m_280509_(left - 8, content, left - 7, bottom, palette.border);
        int statsRow = Math.max(9, Math.min(22, f_96544_ / 23));
        int statsHeading = f_96544_ < 300 ? 12 : 20;
        int statsY = navigationY - statsHeading - statsRow * 5 - (f_96544_ < 300 ? 14 : 22);
        var pose = graphics.m_280168_();
        pose.m_85836_();
        String title = m_96636_().getString();
        int titleWidth = f_96547_.m_92895_(title);
        int titleBottom = Math.min(statsY, content) - 9;
        int titleTop = Math.max(6, Math.min(f_96544_ / 6, titleBottom - 34));
        float titleScale = Math.min((right - menuX) / (float) titleWidth, Math.max(9, titleBottom - titleTop) / 9F);
        int titleY = titleTop + Math.max(0, (titleBottom - titleTop - (int) Math.ceil(titleScale * 9)) / 2);
        pose.m_252880_(menuX, titleY, 0);
        pose.m_85841_(titleScale, titleScale, 1);
        line(graphics, title, 0, 0, titleWidth, LIGHT);
        pose.m_85849_();
        renderStats(graphics, statsY, statsRow, statsHeading);
        if (!chatExpanded) renderContent(graphics);
        if (chatInput != null) renderChat(graphics);
        super.m_88315_(graphics, mouseX, mouseY, partialTick);

        String footer = noticeTicks > 0 ? notice : state.locked() ? "" : "Esc · Закрыть меню";
        if (noticeTicks == 0 && LobbyMusic.current() != null) {
            footer = "♪ " + LobbyMusic.current().title;
        }
        line(graphics, footer, left, f_96544_ - 11, right - left,
                noticeTicks > 0 ? palette.accent : MUTED);
    }

    private void renderStats(GuiGraphics graphics, int y, int row, int heading) {
        var stats = state.stats();
        int width = menuWidth;
        String rate = stats.rounds() == 0 ? "—"
                : Math.round(100.0 * (stats.survivorWins() + (long) stats.hunterWins()) / stats.rounds()) + "%";
        int x = menuX;
        int right = menuX + width;
        line(graphics, "Статистика", x, y, width, palette().accent);
        y += heading;
        statLine(graphics, "За выжившего", Integer.toString(stats.survivorWins()), x, right, y);
        statLine(graphics, "За охотника", Integer.toString(stats.hunterWins()), x, right, y + row);
        statLine(graphics, "Убийства", Integer.toString(stats.kills()), x, right, y + row * 2);
        statLine(graphics, "Задачи", Integer.toString(stats.tasks()), x, right, y + row * 3);
        statLine(graphics, "Винрейт", rate, x, right, y + row * 4);
        String balance = RoundPoints.format(stats.points());
        String label = "Очки адаптации";
        if (f_96547_.m_92895_(label) + f_96547_.m_92895_(balance) + 4 > width) label = "Баланс";
        statLine(graphics, label, balance, x, right, y + row * 5);
    }

    private void statLine(GuiGraphics graphics, String label, String value, int x, int right, int y) {
        int valueWidth = f_96547_.m_92895_(value);
        line(graphics, label, x, y, right - x - valueWidth - 4, MUTED);
        line(graphics, value, right - valueWidth, y, valueWidth, LIGHT);
    }

    private void renderContent(GuiGraphics graphics) {
        switch (page) {
            case GAME -> renderGame(graphics);
            case CREATE -> {
                line(graphics, "Новое лобби", left, content + 5, right - left, LIGHT);
                String summary = standardCreate ? "6 игроков · до 2 охотников · 25 мин" : "До 20 игроков · длительность 1–60 мин";
                line(graphics, summary, left, content + 43, right - left, MUTED);
            }
            case TIMES -> {
                line(graphics, "Время от начала раунда", left, content + 3, right - left, LIGHT);
                for (int i = 0; i < TIME_LABELS.length; i++) {
                    line(graphics, TIME_LABELS[i], left, content + 22 + i * ROW, 113, MUTED);
                }
            }
            case CLASSES, RULES -> {
                line(graphics, page == Page.RULES ? "Классы выживших" : "Класс выжившего", left, content, half(), MUTED);
                line(graphics, page == Page.RULES ? "Классы охотников" : "Класс охотника", second(), content, half(), MUTED);
                if (page == Page.CLASSES) {
                    line(graphics, "Выбор виден только вам. Без выбора класс назначается случайно.",
                            left, content + CLASS_GRID_END + 4, right - left, MUTED);
                } else {
                    line(graphics, "Длительность · " + state.minutes() + " мин", left, content + RULES_LABEL_TOP, half(), MUTED);
                    line(graphics, "Модификаторы", second(), content + RULES_LABEL_TOP, half(), MUTED);
                    if (state.rules().standard()) {
                        line(graphics, "Стандарт · задержка 30 с", left, content + RULES_CONTROL_TOP + 2, half(), MUTED);
                    } else if (!changesRules()) {
                        line(graphics, "Меняет ведущий", left, content + RULES_CONTROL_TOP + 2, half(), MUTED);
                        line(graphics, state.random() ? "Роли случайные" : "Роли вручную", left, content + RULES_CONTROL_TOP + ROW + 2, half(), MUTED);
                    }
                }
            }
            case WATCH -> line(graphics, state.watchable().isEmpty() ? "Активных игроков нет" : "Выберите игрока",
                    left, content, right - left, MUTED);
            case SHOP -> {
                line(graphics, "Магазин", left, content + 4, right - left, LIGHT);
                line(graphics, "Очки адаптации · " + RoundPoints.format(state.stats().points()),
                        left, content + 21, right - left, palette().accent);
                line(graphics, "Ассортимент появится в одном из следующих обновлений.",
                        left, content + 37, right - left, MUTED);
            }
            case SETTINGS -> {
                if (settings == Settings.VOICE) {
                    var connection = de.maxhenkel.voicechat.voice.client.ClientManager.getPlayerStateManager();
                    String status = connection == null || connection.isDisconnected() ? "Голосовой сервер не подключён"
                            : connection.isDisabled() ? "Голосовой чат выключен" : "Голосовой сервер подключён";
                    line(graphics, status, left, content + 135, right - left, MUTED);
                } else if (settings == Settings.KEYS) {
                    line(graphics, "Клавиатура или мышь. Backspace очищает, Esc отменяет.",
                            left, content + 126, right - left, MUTED);
                }
            }
        }
    }

    private void renderGame(GuiGraphics graphics) {
        var integrated = f_96541_.m_91092_();
        if (state.phase() == Lockdown.Phase.LOBBY && integrated != null && integrated.m_6992_()) {
            line(graphics, "LAN · " + integrated.m_7010_(), second(), bottom - 2 * ROW + 4, half(), MUTED);
        }
        if (state.phase() == Lockdown.Phase.COUNTDOWN) {
            line(graphics, "Начало раунда через " + state.seconds() + " сек.", left, content + 5, right - left, LIGHT);
            return;
        }
        if (state.phase() != Lockdown.Phase.LOBBY) {
            line(graphics, state.phase() == Lockdown.Phase.WRAP_UP ? "Раунд завершён" : "Раунд идёт",
                    left, content + 5, right - left, LIGHT);
            return;
        }
        if (!state.joined()) {
            line(graphics, "Лобби", left, content + 5, half(), LIGHT);
            line(graphics, state.rooms().isEmpty() ? "Нет комнат" : "Присоединиться · " + state.rooms().size(),
                    second(), content + 5, half(), MUTED);
            return;
        }
        line(graphics, state.random() ? "Роли распределяются случайно" : "Ваша роль в раунде",
                left, content + 5, half(), LIGHT);
        line(graphics, "Игроки · " + state.roster().size(), second(), content + 5, half(), LIGHT);
        line(graphics, (state.rules().standard() ? "Стандарт" : "Свободный") + " · " + state.minutes() + " мин", second(), content + 18, half(), MUTED);
        int rows = Math.max(1, (Math.min(bottom - 2 * ROW, content + 81) - content - 20) / 12 - 1);
        rosterScroll = Math.min(rosterScroll, Math.max(0, state.roster().size() - rows));
        for (int i = 0; i < rows && i + rosterScroll < state.roster().size(); i++) {
            String name = state.roster().get(i + rosterScroll);
            boolean host = name.equals(state.hostName());
            line(graphics, name + (host ? "  ·  ведущий" : ""), second() + 3, content + 32 + i * 12,
                    half() - 6, host ? palette().accent : MUTED);
        }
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
        List<FormattedCharSequence> lines = chatLines();
        int maxLines = Math.max(1, (end - top - 8) / 11);
        chatScroll = Math.min(chatScroll, Math.max(0, lines.size() - maxLines));
        int last = lines.size() - chatScroll;
        if (lines.isEmpty()) {
            line(graphics, "Сообщений пока нет", chatLeft + 7, top + 6, chatRight - chatLeft - 14, MUTED);
            return;
        }
        int index = Math.max(0, last - maxLines);
        int y = end - 4 - (last - index) * 11;
        for (; index < last; index++) {
            graphics.m_280649_(f_96547_, lines.get(index), chatLeft + 7, y, LIGHT, false);
            y += 11;
        }
    }

    @Override
    public boolean m_6050_(double mouseX, double mouseY, double delta) {
        if (chatInput != null && mouseX >= chatLeft && mouseX < chatRight
                && mouseY >= chatTop && mouseY < chatBottom - ROW) {
            chatScroll = Math.max(0, chatScroll + (delta > 0 ? 2 : -2));
            return true;
        }
        if (!chatExpanded && page == Page.GAME && mouseX >= second() && mouseX <= right && mouseY >= content) {
            rosterScroll = Math.max(0, rosterScroll + (delta > 0 ? -1 : 1));
            return true;
        }
        return super.m_6050_(mouseX, mouseY, delta);
    }

    @Override
    public boolean m_6375_(double x, double y, int button) {
        if (rebinding == null) {
            if (super.m_6375_(x, y, button)) return true;
            if (!canChat() || !LobbyClient.CHAT.m_90830_(button)) return false;
            focusChat();
            return true;
        }
        if (LobbyClient.bindMouse(rebinding, button, f_96541_)) rebinding = null;
        else notify("Эта кнопка уже занята.");
        build();
        return true;
    }

    @Override
    public boolean m_7933_(int key, int scan, int modifiers) {
        if (rebinding != null) {
            if (key == 256 || LobbyClient.bind(rebinding, key, scan, f_96541_)) rebinding = null;
            else notify("Эта клавиша уже занята.");
            build();
            return true;
        }
        if (page == Page.TIMES && (key == 257 || key == 335)
                && java.util.Arrays.stream(timeInputs).anyMatch(EditBox::m_142518_)) {
            submitTimes();
            return true;
        }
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
                && (durationInput == null || !durationInput.m_142518_())
                && (chatInput == null || !chatInput.m_142518_())) {
            focusChat();
            return true;
        }
        return super.m_7933_(key, scan, modifiers);
    }

    @Override
    public boolean m_6913_() {
        return !HealthSync.lobby.locked();
    }

    @Override
    public void m_7379_() {
        if (!HealthSync.lobby.locked()) super.m_7379_();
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

    private void notify(String message) {
        notice = message;
        noticeTicks = 120;
    }

    private static void send(Action action, int value) {
        HealthSync.request(action, value, "");
    }

    private static Component label(String value) {
        return Component.m_237113_(value);
    }

    static LobbyPreferences.Palette palette() {
        return LobbyPreferences.get().palette;
    }

    private Button button(int x, int y, int width, String text, boolean enabled, boolean selected, Runnable action) {
        var widget = new FlatButton(x, y, width, text, selected, action);
        widget.f_93623_ = enabled;
        return m_142416_(widget);
    }

    private void line(GuiGraphics graphics, String value, int x, int y, int width, int color) {
        graphics.m_280056_(f_96547_, f_96547_.m_92834_(value, Math.max(1, width)), x, y, color, false);
    }

    static final class FlatButton extends Button {
        private final boolean selected;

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
            int x = m_252754_();
            int y = m_252907_();
            int width = m_5711_();
            boolean hot = f_93623_ && m_93696_();
            int height = m_93694_();
            int fill = ((hot ? palette.border : palette.panel) & 0x00ffffff) | (hot ? 0x98000000 : 0x65000000);
            graphics.m_280509_(x, y, x + width, y + height, fill);
            int outline = ((selected || hot ? palette.accent : LobbyScreen.MUTED) & 0x00ffffff)
                    | (selected || hot ? 0x65000000 : 0x26000000);
            graphics.m_280509_(x, y, x + width, y + 1, outline);
            graphics.m_280509_(x, y + height - 1, x + width, y + height, outline);
            graphics.m_280509_(x, y + 1, x + 1, y + height - 1, outline);
            graphics.m_280509_(x + width - 1, y + 1, x + width, y + height - 1, outline);
            var font = net.minecraft.client.Minecraft.m_91087_().f_91062_;
            String text = font.m_92834_(m_6035_().getString(), Math.max(1, width - 10));
            graphics.m_280056_(font, text, x + 6, y + (height - 8) / 2,
                    !f_93623_ ? 0xff777e83 : selected ? palette.accent : LIGHT, false);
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
