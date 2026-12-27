package lockdown;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import static lockdown.LobbyProtocol.*;

final class LobbyRoom {
    private static final int NOTICE_LIMIT = 250;

    private final Map<UUID, Choice> members = new LinkedHashMap<>();
    private final EnumSet<Lockdown.Role> banned = EnumSet.noneOf(Lockdown.Role.class);
    private final EnumSet<Modifier> modifiers = EnumSet.noneOf(Modifier.class);
    private final Deque<String> chat = new ArrayDeque<>();
    private final Deque<String> generalChat;
    private final Map<UUID, Long> nextMessage;

    LobbyRoom() {
        generalChat = new ArrayDeque<>();
        nextMessage = new LinkedHashMap<>();
    }

    LobbyRoom(LobbyRoom common) {
        generalChat = common.generalChat;
        nextMessage = common.nextMessage;
    }

    boolean contains(UUID id) { return members.containsKey(id); }

    RoomInfo info(int id, boolean playing) {
        return new RoomInfo(id, members.get(host).name, members.size(), rules.seats(), rules.standard(), playing);
    }
    private UUID host;
    private boolean random;
    private int minutes = 25;
    private RoundRules rules = RoundRules.FREE;

    private static final class Choice {
        final String name;
        Team team = Team.ANY;
        Lockdown.Role survivor;
        Lockdown.Role hunter;

        Choice(String name) {
            this.name = name;
        }
    }

    boolean exists() {
        return host != null;
    }

    void send(ServerPlayer player, boolean open, String notice) {
        UUID id = player.m_20148_();
        Choice choice = members.get(id);
        var phase = Lockdown.phase(player);
        boolean showChat = choice != null && phase == Lockdown.Phase.LOBBY;
        int bans = 0;
        for (var role : banned) bans |= 1 << role.ordinal();
        int flags = 0;
        for (var modifier : modifiers) flags |= 1 << modifier.ordinal();
        HealthSync.lobby(player, new State(exists(), choice != null, id.equals(host), random,
                Lockdown.editing(player), Lockdown.lobbyLocked(player), Lockdown.canEdit(player), phase, Lockdown.countdown(player), minutes, rules,
                choice == null ? Team.ANY : choice.team,
                choice == null || choice.survivor == null ? -1 : choice.survivor.ordinal(),
                choice == null || choice.hunter == null ? -1 : choice.hunter.ordinal(),
                bans, flags, host == null ? "" : members.get(host).name,
                members.values().stream().map(member -> member.name).toList(),
                showChat ? List.copyOf(chat) : List.of(),
                phase == Lockdown.Phase.LOBBY ? List.copyOf(generalChat) : List.of(),
                Lockdown.canWatch(player), Lockdown.watchable(player), WorldStats.get(player.m_20194_()).player(id),
                notice.length() > NOTICE_LIMIT ? notice.substring(0, NOTICE_LIMIT) : notice, open, Lockdown.directory(player.m_20194_())));
    }

    void sync(MinecraftServer server, boolean openForMembers) {
        sync(server, openForMembers, "");
    }

    void sync(MinecraftServer server, boolean openForMembers, String notice) {
        for (var player : Lockdown.online(server)) {
            boolean member = contains(player.m_20148_());
            if (!member && Lockdown.phase(player) != Lockdown.Phase.LOBBY) continue;
            boolean open = openForMembers && member && !Lockdown.editing(player);
            Lockdown.sendLobby(player, open, open ? notice : "");
        }
    }

    void remove(ServerPlayer player) {
        UUID id = player.m_20148_();
        if (members.remove(id) == null) return;
        if (id.equals(host)) host = members.keySet().stream().findFirst().orElse(null);
        if (!exists()) {
            banned.clear();
            modifiers.clear();
            chat.clear();
            minutes = 25;
            rules = RoundRules.FREE;
            random = false;
        }
        sync(player.m_20194_(), false);
    }

    void handle(ServerPlayer player, Request request) {
        MinecraftServer server = player.m_20194_();
        UUID id = player.m_20148_();
        Action action = request.action();
        int value = request.value();
        if (action == Action.EDIT) {
            Lockdown.editorRequest(player, value);
            return;
        }
        if (action == Action.MAP_TOOL) {
            MapTools.select(player, value);
            return;
        }
        if (Lockdown.editing(player)) return;
        if (action == Action.DEVICE) {
            Lockdown.deviceInput(player, request.message(), value);
            return;
        }
        if (action == Action.UNSTUCK) {
            Lockdown.unstuck(player);
            return;
        }
        if (action == Action.CRAWL) {
            Lockdown.toggleCrawl(player);
            return;
        }
        if (action == Action.ABILITY) {
            Lockdown.ability(player.m_20203_());
            return;
        }
        if (action == Action.HUNTER_SKILL) {
            var skills = HunterAbility.Skill.values();
            if (value >= 0 && value < skills.length) Lockdown.hunterSkill(player, skills[value]);
            return;
        }
        if (action == Action.WATCH) {
            Lockdown.watch(player, request.message());
            return;
        }
        if (action == Action.CHAT) {
            if (value == 0 || value == 1) message(player, request.message(), value == 1);
            return;
        }
        if (Lockdown.phase(player) != Lockdown.Phase.LOBBY) return;
        Choice choice = members.get(id);
        if (action == Action.CREATE || action == Action.JOIN) {
            if (choice != null) return;
            if (action == Action.CREATE && exists()) {
                send(player, false, "Лобби уже создано. К нему можно присоединиться.");
                return;
            }
            if (action == Action.JOIN && !exists()) {
                send(player, false, "Это лобби уже закрыто.");
                return;
            }
            if (members.size() >= rules.seats()) {
                send(player, false, "Лобби заполнено.");
                return;
            }
            boolean standard = request.message().equals("standard");
            int initialMinutes = standard ? 25 : value;
            if (action == Action.CREATE && (initialMinutes < 1 || initialMinutes > 60)) {
                send(player, false, "Укажите длительность от 1 до 60 минут.");
                return;
            }
            if (action == Action.CREATE) rules = standard ? RoundRules.STANDARD : RoundRules.FREE;
            members.put(id, new Choice(player.m_36316_().getName()));
            if (action == Action.CREATE) {
                host = id;
                minutes = initialMinutes;
            }
            sync(server, false);
            return;
        }
        if (choice == null) return;
        if (action == Action.LEAVE) {
            remove(player);
            return;
        }
        if (action == Action.TEAM && !random && value >= 0 && value < Team.values().length) {
            var team = Team.values()[value];
            if (rules.standard() && team == Team.HUNTER && choice.team != team
                    && members.values().stream().filter(member -> member.team == Team.HUNTER).count() >= 2) {
                send(player, false, "В стандарте максимум два охотника.");
                return;
            }
            choice.team = team;
        } else if (action == Action.CLASS && value >= 0 && value < Lockdown.Role.values().length) {
            var role = Lockdown.Role.values()[value];
            if (banned.contains(role)) return;
            if (role.hunter) choice.hunter = choice.hunter == role ? null : role;
            else choice.survivor = choice.survivor == role ? null : role;
        } else if (action == Action.START) {
            if (!id.equals(host) && !Lockdown.canEdit(player)) return;
            String error = start(player);
            if (error != null) send(player, false, error);
            return;
        } else if (!id.equals(host) && !Lockdown.canEdit(player)) {
            return;
        } else if (action == Action.RANDOM) {
            random = value == 1;
        } else if (action == Action.DURATION && !rules.standard() && value >= 1 && value <= 60) {
            minutes = value;
        } else if (action == Action.EXIT_TIMES && !rules.standard()) {
            try {
                rules = rules.withTimes(request.message());
            } catch (IllegalArgumentException ex) {
                send(player, false, "Задержка охотника 0–600 с, время выходов 0–60 мин.");
                return;
            }
        } else if (action == Action.BAN && !rules.standard() && value >= 0 && value < Lockdown.Role.values().length) {
            var role = Lockdown.Role.values()[value];
            if (!banned.remove(role)) {
                if (available(role.hunter).size() == 1) {
                    send(player, false, "В каждой команде должен остаться хотя бы один доступный класс.");
                    return;
                }
                banned.add(role);
                for (var member : members.values()) {
                    if (member.survivor == role) member.survivor = null;
                    if (member.hunter == role) member.hunter = null;
                }
            }
        } else if (action == Action.MODIFIER && !rules.standard() && value >= 0 && value < Modifier.values().length) {
            var modifier = Modifier.values()[value];
            if (!modifiers.remove(modifier)) modifiers.add(modifier);
        } else {
            return;
        }
        if (action == Action.TEAM || action == Action.CLASS) send(player, false, "");
        else sync(server, false);
    }

    private List<Lockdown.Role> available(boolean hunter) {
        List<Lockdown.Role> roles = new ArrayList<>();
        for (var role : Lockdown.Role.values()) {
            if (role.hunter == hunter && !banned.contains(role)) roles.add(role);
        }
        return roles;
    }

    private String start(ServerPlayer player) {
        if (members.size() < 2) return "Для старта нужны хотя бы два игрока.";
        List<UUID> hunters = new ArrayList<>();
        List<UUID> survivors = new ArrayList<>();
        List<UUID> unassigned = new ArrayList<>();
        members.forEach((id, member) -> {
            Team team = random ? Team.ANY : member.team;
            switch (team) {
                case HUNTER -> hunters.add(id);
                case SURVIVOR -> survivors.add(id);
                case ANY -> unassigned.add(id);
            }
        });
        Collections.shuffle(unassigned);
        int targetHunters = Math.max(1, members.size() / 3);
        if (rules.standard() && hunters.size() > 2) return "В стандарте максимум два охотника.";
        for (UUID id : unassigned) {
            if (hunters.size() < targetHunters && !(survivors.isEmpty() && hunters.size() == members.size() - 1)) {
                hunters.add(id);
            } else {
                survivors.add(id);
            }
        }
        if (hunters.isEmpty() || survivors.isEmpty()) return "Выберите хотя бы одного игрока в каждую команду.";
        Map<UUID, Lockdown.Role> assignments = new LinkedHashMap<>();
        assign(assignments, hunters, true);
        assign(assignments, survivors, false);
        return Lockdown.startLobby(player, assignments, EnumSet.copyOf(modifiers), minutes, rules);
    }

    private void assign(Map<UUID, Lockdown.Role> assignments, List<UUID> players, boolean hunter) {
        var available = available(hunter);
        for (UUID id : players) {
            Choice choice = members.get(id);
            Lockdown.Role preferred = hunter ? choice.hunter : choice.survivor;
            assignments.put(id, available.contains(preferred) ? preferred
                    : available.get(ThreadLocalRandom.current().nextInt(available.size())));
        }
    }

    void forgetChatRate(ServerPlayer player) {
        nextMessage.remove(player.m_20148_());
    }

    void message(ServerPlayer player, String raw, boolean general) {
        UUID id = player.m_20148_();
        if ((!general && !members.containsKey(id)) || Lockdown.phase(player) != Lockdown.Phase.LOBBY) return;
        String cleaned = raw.replaceAll("[\\p{Cc}\\p{Cf}§]", "").strip();
        if (cleaned.isEmpty()) return;
        long now = player.m_9236_().m_46467_();
        if (now < nextMessage.getOrDefault(id, 0L)) return;
        nextMessage.put(id, now + 10);
        String line = player.m_36316_().getName() + " › " + cleaned.substring(0, Math.min(180, cleaned.length()));
        var channel = general ? generalChat : chat;
        channel.addLast(line);
        if (channel.size() > CHAT_LIMIT) channel.removeFirst();
        for (var recipient : Lockdown.online(player.m_20194_())) {
            if ((general || contains(recipient.m_20148_())) && Lockdown.phase(recipient) == Lockdown.Phase.LOBBY) {
                Lockdown.sendLobby(recipient, false, "");
            }
        }
    }
}
