package lockdown;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashSet;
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

    boolean host(UUID id) { return id.equals(host); }

    RoundRules rules() { return rules; }

    List<String> participantNames() {
        return members.values().stream().filter(member -> !member.spectator)
                .map(member -> member.name.toLowerCase(java.util.Locale.ROOT)).toList();
    }

    RoomInfo info(MinecraftServer server, int id, boolean playing, boolean watchable) {
        return new RoomInfo(id, members.get(host).name, participantCount(), rules.seats(), rules.mode(), playing, watchable, WorldStats.get(server).player(host).extras().selected("ROOM"), WorldStats.get(server).mode().label);
    }
    boolean addSpectator(ServerPlayer player) {
        if (members.size() >= CAPACITY || !exists()) return false;
        Choice spectator = new Choice(player.m_36316_().getName());
        spectator.spectator = true;
        return add(player, spectator);
    }

    private boolean add(ServerPlayer player, Choice choice) {
        if (members.putIfAbsent(player.m_20148_(), choice) != null) return false;
        LobbyVoice.join(player, this);
        return true;
    }

    Set<UUID> spectators() {
        var ids = new LinkedHashSet<UUID>();
        members.forEach((id, member) -> { if (member.spectator) ids.add(id); });
        return ids;
    }

    private int participantCount() {
        return (int) members.values().stream().filter(member -> !member.spectator).count();
    }

    boolean ready(Set<UUID> participants) {
        return participants.stream().allMatch(id -> {
            Choice member = members.get(id);
            return member != null && member.ready && !member.spectator;
        });
    }

    void resetReady() {
        members.values().forEach(member -> member.ready = false);
    }

    private UUID host;
    private boolean random;
    private int minutes = 25;
    private RoundRules rules = RoundRules.FREE;

    private static final class Choice {
        final String name;
        boolean ready;
        boolean spectator;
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
        var online = Lockdown.round(player).onlineHost;
        HealthSync.lobby(player, new State(exists(), choice != null, id.equals(host), random,
                Lockdown.editing(player), Lockdown.lobbyLocked(player), Lockdown.canEdit(player), Lockdown.canManageLobby(player), phase, Lockdown.countdown(player), minutes, rules,
                choice == null ? Team.ANY : Lockdown.previewTeam(player, choice.team),
                choice == null || choice.survivor == null ? -1 : choice.survivor.ordinal(),
                choice == null || choice.hunter == null ? -1 : choice.hunter.ordinal(),
                bans, flags, host == null ? "" : members.get(host).name,
                members.values().stream().map(member -> member.name).toList(),
                members.values().stream().filter(member -> member.ready).map(member -> member.name).toList(),
                members.values().stream().filter(member -> member.spectator).map(member -> member.name).toList(),
                showChat ? List.copyOf(chat) : List.of(),
                phase == Lockdown.Phase.LOBBY ? List.copyOf(generalChat) : List.of(),
                Lockdown.canWatch(player), Lockdown.watchable(player), WorldStats.get(player.m_20194_()).player(id),
                notice.length() > NOTICE_LIMIT ? notice.substring(0, NOTICE_LIMIT) : notice, open, Lockdown.directory(player.m_20194_()),
                Lockdown.round(player).practice, cards(player.m_20194_()),
                id.equals(host) && online != null ? online.inviteCode() : "",
                online == null ? "" : online.visibility()));
    }

    private Map<String, ProfileCard> cards(MinecraftServer server) {
        var stats = WorldStats.get(server);
        var cards = new LinkedHashMap<String, ProfileCard>();
        members.forEach((id, member) -> cards.put(member.name, ProfileCard.of(stats.player(id).extras())));
        return cards;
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

    void toggleReady(ServerPlayer player) {
        var choice = members.get(player.m_20148_());
        if (choice != null) handle(player, new Request(Action.READY, choice.ready ? 0 : 1, ""));
    }

    void unready(ServerPlayer player) {
        var choice = members.get(player.m_20148_());
        if (choice != null && choice.ready) handle(player, new Request(Action.READY, 0, ""));
    }

    Lockdown.Role trainingRole(ServerPlayer player) {
        var choice = members.get(player.m_20148_());
        if (choice == null) return Lockdown.Role.LAB_ASSISTANT;
        return choice.team == Team.HUNTER
                ? choice.hunter != null ? choice.hunter : rules.infection() ? Lockdown.Role.MIMIC : Lockdown.Role.HOPPER
                : choice.survivor != null ? choice.survivor : Lockdown.Role.LAB_ASSISTANT;
    }

    void remove(ServerPlayer player) {
        UUID id = player.m_20148_();
        if (members.remove(id) == null) return;
        InteractiveLobby.leave(player);
        LobbyVoice.leave(player, this);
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
        if (action == Action.BUY_EXTRA || action == Action.EQUIP_EXTRA || action == Action.EXTRAS_SYNC) {
            if (Lockdown.phase(player) != Lockdown.Phase.LOBBY) return;
            var store = WorldStats.get(server);
            if (action == Action.EXTRAS_SYNC) {
                if (value == 1 && store.ready(id)) store.connect(player);
                store.operations(id);
                send(player, false, "");
                return;
            }
            if (!store.ready(id)) {
                send(player, false, "Дождитесь загрузки профиля.");
                return;
            }
            if (action == Action.BUY_EXTRA) {
                var item = ExtrasCatalog.find(request.message());
                if (item == null) return;
                send(player, false, store.buyExtra(id, item.id()) ? "Куплено · " + item.name() : "Покупка пока недоступна.");
                return;
            }
            String[] parts = request.message().split(" ", 2);
            String key = parts[0];
            String code = parts.length == 1 ? "" : parts[1];
            var item = ExtrasCatalog.find(code);
            if (item != null) {
                if (!store.player(id).extras().owns(code)) return;
                if (item.type() == ExtrasCatalog.Type.TROPHY) {
                    if (!key.equals("TITLE") && !key.equals("EMBLEM")) return;
                } else {
                    if (!key.equals(item.slot())) return;
                }
            } else if (!code.isEmpty() || !(key.matches("FRAME|EMBLEM|SEAL|BACKGROUND|ROOM|TITLE|DEATH|WIN")
                    || java.util.Arrays.stream(Lockdown.Role.values()).anyMatch(role -> key.equals("POSE:" + role.id())))) return;
            if (key.equals("ROOM") && exists() && !id.equals(host)) return;
            if (store.equipExtra(id, request.message())) sync(server, false);
            return;
        }
        if (action == Action.BUY_SKIN || action == Action.SELECT_SKIN) {
            if (Lockdown.phase(player) != Lockdown.Phase.LOBBY) return;
            var stats = WorldStats.get(server);
            if (!stats.ready(id)) return;
            var skin = HunterSkins.byId(value);
            if (action == Action.BUY_SKIN) {
                if (skin == null || stats.player(id).unlocked(skin)) return;
                send(player, false, stats.buySkin(id, skin) ? "Открыт скин · " + skin.label() : "Недостаточно очков адаптации.");
            } else {
                if (skin == null) {
                    if (value >= 0 || value < -Lockdown.Role.values().length || !Lockdown.Role.values()[-value - 1].hunter) return;
                } else if (!stats.player(id).unlocked(skin)) return;
                stats.select(id, value);
                send(player, false, skin == null ? "Выбрана базовая форма" : "Выбран скин · " + skin.label());
            }
            return;
        }
        if (action == Action.BUY_CLASS) {
            if (Lockdown.phase(player) != Lockdown.Phase.LOBBY || value < 0 || value >= Lockdown.Role.values().length) return;
            var role = Lockdown.Role.values()[value];
            var stats = WorldStats.get(server);
            if (stats.player(id).unlocked(role)) send(player, false, "Класс уже доступен.");
            else if (stats.buy(id, role)) send(player, false, "Открыт класс · " + role.label);
            else send(player, false, "Недостаточно очков адаптации.");
            return;
        }
        if (action == Action.MAP_EDITOR) {
            MapEditor.handle(player, value, request.message());
            return;
        }
        if (action == Action.INTERACTIVE_LOBBY) {
            InteractiveLobby.enter(player);
            return;
        }
        if (action == Action.EDIT) {
            Lockdown.editorRequest(player, value);
            return;
        }
        if (action == Action.VENT) {
            Lockdown.ventAction(player, value);
            return;
        }
        if (action == Action.VENT_CONFIG) {
            MapTools.configureVent(player, value, request.message());
            return;
        }
        if (action == Action.MAP_TOOL) {
            MapEditor.chooseLegacyTool(player);
            MapTools.select(player, value);
            return;
        }
        if (Lockdown.editing(player)) return;
        if (action == Action.FACILITY) {
            Lockdown.round(player).facility.input(player, value, request.message());
            return;
        }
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
        if (action == Action.MEDIC_SYRINGE) {
            Lockdown.toggleMedicSyringe(player);
            return;
        }
        if (action == Action.MEDIC_VEIL) {
            Lockdown.activateMedicVeil(player);
            return;
        }
        if (action == Action.MELODY_SELECT) {
            Lockdown.selectMelody(player, value, request.message());
            return;
        }
        if (action == Action.MELODY_HIT) {
            Lockdown.melodyHit(player, value, request.message());
            return;
        }
        if (action == Action.CLASS_SKILL) {
            Lockdown.useClassSkill(player, value);
            return;
        }
        if (action == Action.DISARM) {
            Lockdown.round(player).hunt.disarm(player, Lockdown.round(player), value == 1);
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
        Choice choice = members.get(id);
        var phase = Lockdown.phase(player);
        if (action == Action.READY && phase == Lockdown.Phase.COUNTDOWN && value == 0
                && choice != null && choice.ready && !choice.spectator) {
            choice.ready = false;
            Lockdown.cancelCountdown(player);
            return;
        }
        if (phase != Lockdown.Phase.LOBBY) return;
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
            if (members.size() >= CAPACITY || participantCount() >= rules.seats()) {
                send(player, false, "Лобби заполнено.");
                return;
            }
            var requestedRules = switch (request.message()) {
                case "standard" -> RoundRules.STANDARD;
                case "plus" -> RoundRules.PLUS;
                case "infection" -> RoundRules.INFECTION;
                default -> RoundRules.FREE;
            };
            int initialMinutes = requestedRules.standard() ? requestedRules.minutes() : value;
            if (action == Action.CREATE && (initialMinutes < 1 || initialMinutes > 60)) {
                send(player, false, "Укажите длительность от 1 до 60 минут.");
                return;
            }
            if (action == Action.CREATE) rules = requestedRules;
            add(player, new Choice(player.m_36316_().getName()));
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
        if (action == Action.READY) {
            if (choice.spectator && value == 1) {
                if (participantCount() >= rules.seats()) {
                    send(player, false, "Места участников заняты.");
                    return;
                }
                choice.spectator = false;
            }
            choice.ready = value == 1;
        } else if (action == Action.TEAM && !random && value >= 0 && value < Team.values().length) {
            var team = Team.values()[value];
            if (rules.standard() && team == Team.HUNTER && choice.team != team
                    && members.values().stream().filter(member -> !member.spectator && member.team == Team.HUNTER).count() >= 2) {
                send(player, false, "В этом режиме максимум два охотника.");
                return;
            }
            choice.team = team;
        } else if (action == Action.CLASS && value >= 0 && value < Lockdown.Role.values().length) {
            var role = Lockdown.Role.values()[value];
            if (!rules.allows(role) || banned.contains(role) || !WorldStats.get(server).player(id).unlocked(role)) return;
            if (role.hunter) choice.hunter = choice.hunter == role ? null : role;
            else choice.survivor = choice.survivor == role ? null : role;
        } else if (action == Action.START) {
            if (!id.equals(host)) return;
            String error = start(player);
            if (error != null) send(player, false, error);
            return;
        } else if (!id.equals(host) && !Lockdown.canManageLobby(player)) {
            return;
        } else if (action == Action.MODE && value >= 0 && value < RoundRules.Mode.values().length) {
            var next = RoundRules.Mode.values()[value].rules();
            if (next.mode() == rules.mode()) return;
            if (participantCount() > next.seats()) {
                send(player, false, "В этом режиме максимум шесть игроков.");
                return;
            }
            if (next.standard() && !random && members.values().stream().filter(member -> !member.spectator && member.team == Team.HUNTER).count() > 2) {
                send(player, false, "Сначала оставьте не больше двух охотников.");
                return;
            }
            rules = next;
            if (rules.standard()) {
                minutes = rules.minutes();
                banned.clear();
                modifiers.removeIf(modifier -> !modifier.emergency());
            }
            for (var member : members.values()) {
                if (member.hunter != null && !rules.allows(member.hunter)) member.hunter = null;
            }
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
        } else if (action == Action.BAN && value >= 0 && value < Lockdown.Role.values().length) {
            var role = Lockdown.Role.values()[value];
            if (!rules.allows(role)) return;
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
        } else if (action == Action.MODIFIER && value >= 0 && value < Modifier.values().length) {
            var modifier = Modifier.values()[value];
            if (modifier.emergency() ? !FacilitySystems.supported(rules) : rules.standard()) return;
            if (!modifiers.remove(modifier)) modifiers.add(modifier);
        } else {
            return;
        }
        if (action == Action.TEAM || action == Action.CLASS) {
            if (choice.ready) {
                choice.ready = false;
                sync(server, false);
            } else send(player, false, "");
        }
        else sync(server, false);
    }

    private List<Lockdown.Role> available(boolean hunter) {
        List<Lockdown.Role> roles = new ArrayList<>();
        for (var role : Lockdown.Role.values()) {
            if (role.hunter == hunter && rules.allows(role) && !banned.contains(role)) roles.add(role);
        }
        return roles;
    }

    private String start(ServerPlayer player) {
        int count = participantCount();
        if (count < 2) return "Для старта нужны хотя бы два игрока.";
        if (count > rules.seats()) return "В этом режиме максимум " + rules.seats() + " игроков.";
        if (members.values().stream().anyMatch(member -> !member.spectator && !member.ready))
            return "Дождитесь готовности всех участников.";
        List<UUID> hunters = new ArrayList<>();
        List<UUID> survivors = new ArrayList<>();
        List<UUID> unassigned = new ArrayList<>();
        var stats = WorldStats.get(player.m_20194_());
        var choices = new LinkedHashMap<UUID, List<Lockdown.Role>>();
        for (var entry : members.entrySet()) {
            UUID id = entry.getKey();
            Choice member = entry.getValue();
            if (member.spectator) continue;
            if (!stats.ready(id)) return "Дождитесь загрузки профиля · " + member.name;
            Team team = random ? Team.ANY : member.team;
            var published = Lockdown.round(player).onlineHost;
            var eligible = available(stats.player(id), team).stream().filter(role -> published == null || published.allows(role)).toList();
            if (eligible.isEmpty()) return "Нет доступных классов у " + member.name + ". Проверьте запреты и выбор роли.";
            choices.put(id, eligible);
            if (eligible.stream().allMatch(role -> role.hunter)) team = Team.HUNTER;
            else if (eligible.stream().noneMatch(role -> role.hunter)) team = Team.SURVIVOR;
            switch (team) {
                case HUNTER -> hunters.add(id);
                case SURVIVOR -> survivors.add(id);
                case ANY -> unassigned.add(id);
            }
        }
        Collections.shuffle(unassigned);
        int targetHunters = Math.max(1, count / 3);
        if (rules.standard() && hunters.size() > 2) return "В этом режиме максимум два охотника.";
        for (UUID id : unassigned) {
            if (hunters.size() < targetHunters && !(survivors.isEmpty() && hunters.size() == count - 1)) {
                hunters.add(id);
            } else {
                survivors.add(id);
            }
        }
        if (hunters.isEmpty() || survivors.isEmpty()) return "Выберите хотя бы одного игрока в каждую команду.";
        Map<UUID, Lockdown.Role> assignments = new LinkedHashMap<>();
        assign(assignments, hunters, true, choices);
        assign(assignments, survivors, false, choices);
        return Lockdown.startLobby(player, assignments, EnumSet.copyOf(modifiers), minutes, rules);
    }

    private List<Lockdown.Role> available(Stats stats, Team team) {
        return java.util.Arrays.stream(Lockdown.Role.values())
                .filter(role -> team.accepts(role) && rules.allows(role) && !banned.contains(role) && stats.unlocked(role))
                .toList();
    }

    private void assign(Map<UUID, Lockdown.Role> assignments, List<UUID> players, boolean hunter,
                        Map<UUID, List<Lockdown.Role>> choices) {
        for (UUID id : players) {
            var available = choices.get(id).stream().filter(role -> role.hunter == hunter).toList();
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
