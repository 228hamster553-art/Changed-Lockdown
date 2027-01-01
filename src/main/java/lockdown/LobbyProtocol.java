package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

final class LobbyProtocol {
    static final int CAPACITY = 32;
    static final int CHAT_LIMIT = 40;

    enum Action {
        CREATE, JOIN, LEAVE, TEAM, CLASS, RANDOM, DURATION, BAN, MODIFIER, START, CHAT, ABILITY, WATCH, EDIT, HUNTER_SKILL,
        CRAWL, MAP_TOOL, EXIT_TIMES, UNSTUCK, DEVICE, MODE, VENT, VENT_CONFIG, READY, MEDIC_SYRINGE, MEDIC_VEIL, MELODY_SELECT, MELODY_HIT, CLASS_SKILL, DISARM, BUY_CLASS, BUY_SKIN, SELECT_SKIN, SAVE_MODE, BUY_EXTRA, EQUIP_EXTRA, PRACTICE, EXTRAS_SYNC, FACILITY, MAP_EDITOR, INTERACTIVE_LOBBY, VISIBILITY
    }

    enum Team {
        ANY("Любая"), SURVIVOR("Выживший"), HUNTER("Охотник");

        final String label;

        Team(String label) {
            this.label = label;
        }

        boolean accepts(Lockdown.Role role) {
            return this == ANY || (this == HUNTER) == role.hunter;
        }
    }

    enum Modifier {
        EXTRA_HEALTH("Выжившим +1 ХП"), FAST_ABILITIES("Быстрая перезарядка"), KNIVES("Ножи выжившим"),
        ISOLATION("Аварийная изоляция"), SECTOR_OUTAGE("Отключение сектора"), BLACKOUT("Полный блэкаут");

        final String label;

        boolean emergency() { return ordinal() >= ISOLATION.ordinal(); }

        Modifier(String label) {
            this.label = label;
        }
    }

    record Request(Action action, int value, String message) {
        void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(action.ordinal());
            buffer.m_130130_(value);
            buffer.m_130070_(message);
        }

        static Request read(FriendlyByteBuf buffer) {
            return new Request(Action.values()[index(buffer, Action.values().length)],
                    buffer.m_130242_(), buffer.m_130136_(180));
        }
    }

    record Stats(int rounds, int survivorWins, int hunterWins, int kills, int deaths, int tasks, long points, int spent, int owned, long skins, long selected, ProfileExtras extras) {
        static final Stats EMPTY = new Stats(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, ProfileExtras.EMPTY);

        int wins() { return survivorWins + hunterWins; }
        int losses() { return Math.max(0, rounds - wins()); }
        int winRate() { return rounds == 0 ? 0 : (int) Math.round(100.0 * wins() / (wins() + losses())); }

        long balance() { return Math.max(0, points - spent); }

        boolean unlocked(Lockdown.Role role) {
            return role.price() == 0 || (owned & role.purchaseBit()) != 0;
        }

        boolean unlocked(HunterSkins.Skin skin) { return (skins & skin.bit()) != 0; }
        boolean selected(HunterSkins.Skin skin) { return (selected & skin.bit()) != 0 && unlocked(skin); }

        void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(rounds);
            buffer.m_130130_(survivorWins);
            buffer.m_130130_(hunterWins);
            buffer.m_130130_(kills);
            buffer.m_130130_(deaths);
            buffer.m_130130_(tasks);
            buffer.writeLong(points);
            buffer.m_130130_(spent);
            buffer.m_130130_(owned);
            buffer.writeLong(skins);
            buffer.writeLong(selected);
            buffer.m_130079_(extras.write());
        }

        static Stats read(FriendlyByteBuf buffer) {
            return new Stats(buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(),
                    buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(), buffer.readLong(),
                    buffer.m_130242_(), buffer.m_130242_(), buffer.readLong(), buffer.readLong(),
                    ProfileExtras.read(buffer.m_130260_()));
        }
    }

    record RoomInfo(int id, String host, int size, int capacity, RoundRules.Mode mode, boolean playing, boolean watchable, String theme, String storage) {
        String title() {
            return host + " · " + size + "/" + capacity + " · " + mode.label + " · " + storage;
        }
    }

    record State(boolean exists, boolean joined, boolean host, boolean random, boolean editing, boolean locked, boolean canEdit, boolean operator,
                 Lockdown.Phase phase, int seconds, int minutes, RoundRules rules, Team team, int survivorClass,
                 int hunterClass, int bans, int modifiers, String hostName, List<String> roster, List<String> ready, List<String> spectators,
                 List<String> chat, List<String> generalChat, boolean canWatch, List<String> watchable, Stats stats, String notice, boolean open, List<RoomInfo> rooms, boolean practice, java.util.Map<String, ProfileCard> cards, String inviteCode, String visibility) {
        static final State EMPTY = new State(false, false, false, false, false, false, false, false, Lockdown.Phase.LOBBY,
                0, 25, RoundRules.FREE, Team.ANY, -1, -1, 0, 0, "", List.of(), List.of(), List.of(), List.of(), List.of(), false, List.of(), Stats.EMPTY, "", false, List.of(), false, java.util.Map.of(), "", "");

        int participants() {
            return roster.size() - spectators.size();
        }

        State withStats(Stats value) {
            return new State(exists, joined, host, random, editing, locked, canEdit, operator, phase, seconds,
                    minutes, rules, team, survivorClass, hunterClass, bans, modifiers, hostName, roster, ready,
                    spectators, chat, generalChat, canWatch, watchable, value, notice, open, rooms, practice, cards, inviteCode, visibility);
        }

        boolean banned(Lockdown.Role role) {
            return (bans & (1 << role.ordinal())) != 0;
        }

        boolean enabled(Modifier modifier) {
            return (modifiers & (1 << modifier.ordinal())) != 0;
        }

        void write(FriendlyByteBuf buffer) {
            buffer.writeBoolean(exists);
            buffer.writeBoolean(joined);
            buffer.writeBoolean(host);
            buffer.writeBoolean(random);
            buffer.writeBoolean(editing);
            buffer.writeBoolean(locked);
            buffer.writeBoolean(canEdit);
            buffer.writeBoolean(operator);
            buffer.m_130130_(phase.ordinal());
            buffer.m_130130_(seconds);
            buffer.m_130130_(minutes);
            buffer.m_130130_(rules.mode().ordinal());
            buffer.m_130070_(rules.times());
            buffer.m_130130_(team.ordinal());
            buffer.m_130130_(survivorClass);
            buffer.m_130130_(hunterClass);
            buffer.m_130130_(bans);
            buffer.m_130130_(modifiers);
            buffer.m_130070_(hostName);
            writeList(buffer, roster);
            writeList(buffer, ready);
            writeList(buffer, spectators);
            writeList(buffer, chat);
            writeList(buffer, generalChat);
            buffer.writeBoolean(canWatch);
            writeList(buffer, watchable);
            stats.write(buffer);
            buffer.m_130070_(notice);
            buffer.writeBoolean(open);
            buffer.m_130130_(rooms.size());
            for (var room : rooms) {
                buffer.m_130130_(room.id());
                buffer.m_130070_(room.host());
                buffer.m_130130_(room.size());
                buffer.m_130130_(room.capacity());
                buffer.m_130130_(room.mode().ordinal());
                buffer.writeBoolean(room.playing());
                buffer.writeBoolean(room.watchable());
                buffer.m_130070_(room.theme());
                buffer.m_130070_(room.storage());
            }
            buffer.writeBoolean(practice);
            buffer.m_236831_(cards, (out, name) -> out.m_130070_(name), (out, card) -> card.write(out));
            buffer.m_130070_(inviteCode);
            buffer.m_130070_(visibility);
        }

        static State read(FriendlyByteBuf buffer) {
            return new State(buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                    buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                    Lockdown.Phase.values()[index(buffer, Lockdown.Phase.values().length)],
                    buffer.m_130242_(), buffer.m_130242_(), readRules(buffer), Team.values()[index(buffer, Team.values().length)],
                    buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(),
                    buffer.m_130136_(32), readList(buffer, CAPACITY, 32), readList(buffer, CAPACITY, 32), readList(buffer, CAPACITY, 32),
                    readList(buffer, CHAT_LIMIT, 220), readList(buffer, CHAT_LIMIT, 220),
                    buffer.readBoolean(), readList(buffer, CAPACITY, 32),
                    Stats.read(buffer), buffer.m_130136_(250), buffer.readBoolean(), readRooms(buffer), buffer.readBoolean(), buffer.m_236847_(in -> in.m_130136_(32), ProfileCard::read), buffer.m_130136_(32), buffer.m_130136_(12));
        }
    }

    private static List<RoomInfo> readRooms(FriendlyByteBuf buffer) {
        int count = index(buffer, CAPACITY + 1);
        var rooms = new ArrayList<RoomInfo>(count);
        for (int i = 0; i < count; i++) {
            rooms.add(new RoomInfo(buffer.m_130242_(), buffer.m_130136_(32), buffer.m_130242_(),
                    buffer.m_130242_(), readMode(buffer), buffer.readBoolean(), buffer.readBoolean(), buffer.m_130136_(40), buffer.m_130136_(40)));
        }
        return List.copyOf(rooms);
    }

    private static RoundRules readRules(FriendlyByteBuf buffer) {
        var mode = readMode(buffer);
        String times = buffer.m_130136_(40);
        return mode.rules().withTimes(times);
    }

    private static RoundRules.Mode readMode(FriendlyByteBuf buffer) {
        var modes = RoundRules.Mode.values();
        return modes[index(buffer, modes.length)];
    }

    private static void writeList(FriendlyByteBuf buffer, List<String> lines) {
        buffer.m_130130_(lines.size());
        for (String line : lines) buffer.m_130070_(line);
    }

    private static List<String> readList(FriendlyByteBuf buffer, int maxCount, int maxLength) {
        int count = index(buffer, maxCount + 1);
        List<String> lines = new ArrayList<>(count);
        for (int i = 0; i < count; i++) lines.add(buffer.m_130136_(maxLength));
        return List.copyOf(lines);
    }

    static int index(FriendlyByteBuf buffer, int limit) {
        int index = buffer.m_130242_();
        if (index < 0 || index >= limit) throw new IllegalArgumentException("Invalid lobby value");
        return index;
    }

    private LobbyProtocol() {}
}
