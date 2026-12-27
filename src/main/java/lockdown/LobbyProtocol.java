package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

final class LobbyProtocol {
    static final int CAPACITY = 32;
    static final int CHAT_LIMIT = 40;

    enum Action {
        CREATE, JOIN, LEAVE, TEAM, CLASS, RANDOM, DURATION, BAN, MODIFIER, START, CHAT, ABILITY, WATCH, EDIT, HUNTER_SKILL,
        CRAWL, MAP_TOOL, EXIT_TIMES, UNSTUCK, DEVICE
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
        EXTRA_HEALTH("Выжившим +1 ХП"), FAST_ABILITIES("Быстрая перезарядка");

        final String label;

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

    record Stats(int rounds, int survivorWins, int hunterWins, int kills, int tasks, long points) {
        static final Stats EMPTY = new Stats(0, 0, 0, 0, 0, 0);

        private void write(FriendlyByteBuf buffer) {
            buffer.m_130130_(rounds);
            buffer.m_130130_(survivorWins);
            buffer.m_130130_(hunterWins);
            buffer.m_130130_(kills);
            buffer.m_130130_(tasks);
            buffer.writeLong(points);
        }

        private static Stats read(FriendlyByteBuf buffer) {
            return new Stats(buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(),
                    buffer.m_130242_(), buffer.m_130242_(), buffer.readLong());
        }
    }

    record RoomInfo(int id, String host, int size, int capacity, boolean standard, boolean playing) {
        String title() {
            return host + " · " + size + "/" + capacity + " · " + (standard ? "Стандарт" : "Свободный");
        }
    }

    record State(boolean exists, boolean joined, boolean host, boolean random, boolean editing, boolean locked, boolean canEdit,
                 Lockdown.Phase phase, int seconds, int minutes, RoundRules rules, Team team, int survivorClass,
                 int hunterClass, int bans, int modifiers, String hostName, List<String> roster,
                 List<String> chat, List<String> generalChat, boolean canWatch, List<String> watchable, Stats stats, String notice, boolean open, List<RoomInfo> rooms) {
        static final State EMPTY = new State(false, false, false, false, false, false, false, Lockdown.Phase.LOBBY,
                0, 25, RoundRules.FREE, Team.ANY, -1, -1, 0, 0, "", List.of(), List.of(), List.of(), false, List.of(), Stats.EMPTY, "", false, List.of());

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
            buffer.m_130130_(phase.ordinal());
            buffer.m_130130_(seconds);
            buffer.m_130130_(minutes);
            buffer.writeBoolean(rules.standard());
            buffer.m_130070_(rules.times());
            buffer.m_130130_(team.ordinal());
            buffer.m_130130_(survivorClass);
            buffer.m_130130_(hunterClass);
            buffer.m_130130_(bans);
            buffer.m_130130_(modifiers);
            buffer.m_130070_(hostName);
            writeList(buffer, roster);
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
                buffer.writeBoolean(room.standard());
                buffer.writeBoolean(room.playing());
            }
        }

        static State read(FriendlyByteBuf buffer) {
            return new State(buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                    buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                    Lockdown.Phase.values()[index(buffer, Lockdown.Phase.values().length)],
                    buffer.m_130242_(), buffer.m_130242_(), readRules(buffer), Team.values()[index(buffer, Team.values().length)],
                    buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(),
                    buffer.m_130136_(32), readList(buffer, CAPACITY, 32),
                    readList(buffer, CHAT_LIMIT, 220), readList(buffer, CHAT_LIMIT, 220),
                    buffer.readBoolean(), readList(buffer, CAPACITY, 32),
                    Stats.read(buffer), buffer.m_130136_(250), buffer.readBoolean(), readRooms(buffer));
        }
    }

    private static List<RoomInfo> readRooms(FriendlyByteBuf buffer) {
        int count = index(buffer, CAPACITY + 1);
        var rooms = new ArrayList<RoomInfo>(count);
        for (int i = 0; i < count; i++) {
            rooms.add(new RoomInfo(buffer.m_130242_(), buffer.m_130136_(32), buffer.m_130242_(),
                    buffer.m_130242_(), buffer.readBoolean(), buffer.readBoolean()));
        }
        return List.copyOf(rooms);
    }

    private static RoundRules readRules(FriendlyByteBuf buffer) {
        boolean standard = buffer.readBoolean();
        String times = buffer.m_130136_(40);
        return standard ? RoundRules.STANDARD : RoundRules.FREE.withTimes(times);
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

    private static int index(FriendlyByteBuf buffer, int limit) {
        int index = buffer.m_130242_();
        if (index < 0 || index >= limit) throw new IllegalArgumentException("Invalid lobby value");
        return index;
    }

    private LobbyProtocol() {}
}
