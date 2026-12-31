package lockdown;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import static lockdown.LobbyProtocol.Stats;

// A replayable change, rather than a replacement of the player's cross-world profile.
record ProgressChange(Kind kind, int value, int wins, int kills, int tasks, String detail) {
    enum Kind { POINTS, ROUND, CLASS, SKIN, SELECT, EXTRA, EQUIP, ROTATE, EVENT }

    ProgressChange(Kind kind, int value) { this(kind, value, 0, 0, 0, ""); }

    ProgressChange(Kind kind, int value, int wins, int kills, int tasks) { this(kind, value, wins, kills, tasks, ""); }

    Stats apply(Stats old) {
        int rounds = old.rounds(), survivorWins = old.survivorWins(), hunterWins = old.hunterWins();
        int deaths = old.deaths();
        int totalKills = old.kills(), totalTasks = old.tasks(), spent = old.spent(), owned = old.owned();
        long points = old.points(), skins = old.skins(), selected = old.selected();
        var extras = old.extras();
        switch (kind) {
            case POINTS -> points += value;
            case ROUND -> {
                rounds++;
                if (wins == 1) survivorWins++;
                if (wins == 2) hunterWins++;
                totalKills += kills;
                deaths += value;
                totalTasks += tasks;
            }
            case CLASS -> {
                var role = Lockdown.Role.values()[value];
                if (old.unlocked(role) || old.balance() < role.price()) return old;
                spent += role.price();
                owned |= role.purchaseBit();
            }
            case SKIN -> {
                var skin = HunterSkins.byId(value);
                if (skin == null || old.unlocked(skin) || old.balance() < skin.price()) return old;
                spent += skin.price();
                skins |= skin.bit();
            }
            case SELECT -> {
                var skin = HunterSkins.byId(value);
                var role = skin == null ? Lockdown.Role.values()[-value - 1] : skin.role();
                if (skin != null && !old.unlocked(skin)) return old;
                selected &= ~HunterSkins.mask(role);
                if (skin != null) selected |= skin.bit();
            }
            case EXTRA -> {
                var item = ExtrasCatalog.find(detail);
                if (item == null || item.price() <= 0 || !item.eligible(extras) || extras.owns(detail) || old.balance() < item.price()) return old;
                spent += item.price();
                extras = extras.buy(item);
            }
            case EQUIP -> {
                String[] parts = detail.split(" ", 2);
                String id = parts.length == 1 ? "" : parts[1];
                if (!id.isEmpty() && !extras.owns(id)) return old;
                extras = extras.equip(parts[0], id);
            }
            case ROTATE -> extras = extras.rotate(value, detail);
            case EVENT -> {
                String[] parts = detail.split(" ", 2);
                var result = extras.event(value, wins, parts[0], parts.length == 2 ? parts[1] : "");
                extras = result.profile();
                points += result.reward();
            }
        }
        return new Stats(rounds, survivorWins, hunterWins, totalKills, deaths, totalTasks, points, spent, owned, skins, selected, extras);
    }

    void write(FriendlyByteBuf buffer) {
        buffer.m_130130_(kind.ordinal());
        buffer.m_130130_(value);
        buffer.m_130130_(wins);
        buffer.m_130130_(kills);
        buffer.m_130130_(tasks);
        buffer.m_130070_(detail);
    }

    static ProgressChange read(FriendlyByteBuf buffer) {
        return new ProgressChange(Kind.values()[buffer.m_130242_()], buffer.m_130242_(),
                buffer.m_130242_(), buffer.m_130242_(), buffer.m_130242_(), buffer.m_130136_(180));
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        tag.m_128359_("Kind", kind.name());
        tag.m_128405_("Value", value);
        if (kind == Kind.CLASS || kind == Kind.SELECT && value < 0) {
            tag.m_128359_("Class", Lockdown.Role.values()[kind == Kind.CLASS ? value : -value - 1].name());
        }
        tag.m_128405_("Wins", wins);
        tag.m_128405_("Kills", kills);
        tag.m_128405_("Tasks", tasks);
        tag.m_128359_("Detail", detail);
        return tag;
    }

    static ProgressChange load(CompoundTag tag) {
        var kind = Kind.valueOf(tag.m_128461_("Kind"));
        int value = tag.m_128451_("Value");
        if (tag.m_128441_("Class")) {
            int role = Lockdown.Role.valueOf(tag.m_128461_("Class")).ordinal();
            value = kind == Kind.SELECT ? -role - 1 : role;
        }
        return new ProgressChange(kind, value,
                tag.m_128451_("Wins"), tag.m_128451_("Kills"), tag.m_128451_("Tasks"), tag.m_128461_("Detail"));
    }
}
