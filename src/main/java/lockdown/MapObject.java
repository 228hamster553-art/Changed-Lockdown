package lockdown;

import net.ltxprogrammer.changed.init.ChangedTags;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

record MapObject(Kind kind, BlockPos pos) {
    enum Kind {
        DOOR("Дверь", 1), READER("Кейпад", 1), BOX("Коробка", 2), LOOT("Лут на полу", 2),
        GENERATOR("Генератор", 3), PANEL("Щиток", 3), PUMP("Насос", 3), VENT("Люк вентиляции", 3),
        EXIT("Выход", 4), POINT("Точка", 4), MICROPHONE("Микрофон", 3), SPEAKER("Громкоговоритель", 3),
        TERMINAL("Терминал", 3), GRATE("Служебная решётка", 3), DEVICE("Объект", 3), NPC("NPC", 3);

        final String label;
        final int tab;
        Kind(String label, int tab) { this.label = label; this.tab = tab; }
    }

    static MapObject at(ServerLevel level, BlockPos pos) {
        if (pos == null) return null;
        var state = level.m_8055_(pos);
        var map = MapLayout.get(level);
        var door = AccessControl.anchor(state, pos);
        if (door != null) return new MapObject(Kind.DOOR, door);
        if (state.m_60713_(AccessControl.READER.get())) return new MapObject(Kind.READER, pos);
        if (StandardObjectives.box(state)) return new MapObject(Kind.BOX, pos);
        var generator = GeneratorObjective.center(level, pos);
        if (generator != null) return new MapObject(Kind.GENERATOR, generator);
        if (state.m_204336_(ChangedTags.Blocks.DUCT_EXIT)) return new MapObject(Kind.VENT, pos);
        var exit = MapLayout.sourceExit(level, pos);
        if (exit != null) return new MapObject(Kind.EXIT, exit.point().block());
        if (state.m_60713_(StandardObjectives.PUMP.get())) return new MapObject(Kind.PUMP, pos);
        if (state.m_60713_(StandardObjectives.PANEL.get()) || FacilityWiring.get(level).circuit(pos) != null)
            return new MapObject(Kind.PANEL, pos);
        if (state.m_60713_(Intercom.MICROPHONE.get())) return new MapObject(Kind.MICROPHONE, pos);
        if (state.m_60713_(Intercom.SPEAKER.get())) return new MapObject(Kind.SPEAKER, pos);
        var floor = FloorLootSpawns.get(level);
        if (floor.contains(pos)) return new MapObject(Kind.LOOT, pos);
        if (floor.contains(pos.m_7494_())) return new MapObject(Kind.LOOT, pos.m_7494_());
        for (var point : new BlockPos[]{pos, pos.m_7494_()}) {
            if (pointName(level, map, point) != null) return new MapObject(Kind.POINT, point);
        }
        var links = map.links.getOrDefault(pos, java.util.List.of());
        for (var link : links) {
            switch (link.kind()) {
                case "POWER", "SECTOR": return new MapObject(Kind.PANEL, pos);
                case "TERMINAL": return new MapObject(Kind.TERMINAL, pos);
                case "GRATE": return new MapObject(Kind.GRATE, pos);
                default: break;
            }
        }
        return map.interactions.containsKey(pos) || !links.isEmpty() ? new MapObject(Kind.DEVICE, pos) : null;
    }

    static String pointName(ServerLevel level, MapLayout map, BlockPos pos) {
        var setup = ArenaSetup.get(level.m_7654_());
        if (setup.hasSpawn(pos, false)) return "Выжившие";
        if (setup.hasSpawn(pos, true)) return "Охотники";
        if (map.infection.stream().anyMatch(p -> at(p, pos))) return "Инфекция";
        if (at(map.lobbyEntry, pos)) return "Вход лобби";
        if (at(map.trainingEntry, pos)) return "Вход полигона";
        if (at(map.trainingReturn, pos)) return "Возврат с полигона";
        if (at(setup.lobbyPoint(), pos)) return "Спавн лобби";
        if (at(map.dummy, pos) || map.targets.stream().anyMatch(p -> at(p, pos))) return "Манекен";
        if (map.traps.stream().anyMatch(p -> at(p, pos))) return "Ловушка";
        return null;
    }

    private static boolean at(ArenaSetup.Point point, BlockPos pos) { return point != null && point.block().equals(pos); }
}
