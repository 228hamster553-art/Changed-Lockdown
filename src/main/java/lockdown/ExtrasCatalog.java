package lockdown;

import java.util.ArrayList;
import java.util.List;

final class ExtrasCatalog {
    enum Type {
        FRAME("Рамки"), EMBLEM("Эмблемы"), SEAL("Печати"), BACKGROUND("Фоны"), POSE("Позы"), ROOM("Темы лобби"),
        DEATH("Анимации смерти"), WIN("Анимации победы"), MUSIC("Музыка"), TROPHY("Трофеи");
        final String label;
        Type(String label) { this.label = label; }
    }

    record Item(String id, Type type, String name, int price, String condition, String counter, int goal, Lockdown.Role role) {
        String slot() { return role == null ? type.name() : "POSE:" + role.id(); }
        boolean eligible(ProfileExtras profile) { return goal == 0 || profile.count(counter) >= goal; }
    }

    record Operation(String event, String title, String detail, int goal, int reward) {}
    record Entry(String event, String title, String condition, String text) {}

    static final List<Item> ITEMS;
    static final List<Operation> OPERATIONS = List.of(
            new Operation("match", "Смена началась", "Завершить 3 раунда за любую роль", 3, 100),
            new Operation("both_roles", "Двойной допуск", "Завершить раунд за выжившего и раунд за охотника", 2, 150),
            new Operation("rare_role", "Другая должность", "Завершить 2 раунда за выбранный доступный класс, которым игрок редко пользуется", 2, 150),
            new Operation("b01", "Дежурство в B‑01", "Завершить 3 раунда на B‑01", 3, 150),
            new Operation("task_types", "На подмене", "Выполнить 3 разных типа задач за выживших", 3, 200),
            new Operation("task_generator", "На резервном питании", "Помочь запустить 3 генератора", 3, 150),
            new Operation("task_valve", "Давление в норме", "Успешно настроить 3 вентиля", 3, 150),
            new Operation("task_panel", "Вода уходит", "Дважды завершить задачу на щитке в водной зоне", 2, 150),
            new Operation("lift_escape", "Кабина готова", "Починить лифт и сбежать через него в том же раунде", 1, 200),
            new Operation("service", "Через служебный", "Сбежать через служебный лифт", 1, 150),
            new Operation("doors", "Альтернативный маршрут", "Сбежать через два разных выхода за неделю", 2, 200),
            new Operation("zone_cards", "Из рук в руки", "Подобрать и применить ключ-карты двух разных зон", 2, 150),
            new Operation("heal", "Первая помощь", "За Медика восстановить союзникам суммарно 3 основных деления ХП", 3, 200),
            new Operation("rescue", "Спасение напарника", "Дважды вытащить союзника из лужи Трапера", 2, 200),
            new Operation("task_cables", "Пустая кабина", "Дважды успешно саботировать лифт за охотника", 2, 200),
            new Operation("vent_hit", "Выход из шахты", "Дважды попасть по выжившему в течение 5 секунд после выхода из вентиляции", 2, 200),
            new Operation("three_targets", "Три цели", "За один раунд снять хотя бы по одному делению ХП у трёх разных выживших", 1, 200),
            new Operation("clean_win", "Охота завершена", "Победить за охотников без единого побега выживших", 1, 250),
            new Operation("group_escape", "Полная эвакуация", "Сбежать в раунде, в котором эвакуировались хотя бы двое выживших", 1, 0),
            new Operation("emergency_duty", "Аварийный наряд", "В одном раунде помочь запустить генератор, закончить ещё одну задачу и сбежать", 1, 0));
    static final List<Entry> ARCHIVE = List.of(
            new Entry("win_survivor", "Отчёт охраны", "Первая победа за выживших", "«К концу смены числились трое пропавших. Потом один ответил по интеркому из грузового сектора. Он стучал по двери, пока мы искали пропуск»."),
            new Entry("win_hunter", "Сводка об инциденте", "Первая победа за охотника", "«В 03:17 журнал перестал получать отметки с постов. Сервер оставался на резервном питании. Отметок больше не было»."),
            new Entry("exit_cargo", "Журнал эвакуации — грузовой лифт", "Первый побег через грузовой лифт", "«На коробках были наклейки “Хрупкое”. Мы сложили их вдоль стен кабины, чтобы освободить место для людей»."),
            new Entry("exit_emergency", "Журнал эвакуации — служебный лифт", "Первый побег через служебный лифт", "«В инструкции указан предел в четыре человека. Снаружи нас встретили пятеро. В отчёте оставил как есть»."),
            new Entry("exit_gate", "Журнал эвакуации — главные ворота", "Первый побег через главные ворота", "«Когда створки разошлись, мы впервые за ночь услышали дождь. Никто не сразу понял, откуда звук»."),
            new Entry("exit_decon", "Журнал эвакуации — шлюз дезактивации", "Первый побег через шлюз дезактивации", "«Система попросила ополоснуть обувь и подождать зелёного сигнала. Вода так и не пошла. Зелёный загорелся спустя сорок секунд»."),
            new Entry("exit_rupture", "Журнал эвакуации — разлом", "Первый побег через разлом", "«Утром нашли проход в стене. На плане здесь по-прежнему кладовая, поэтому дежурный обозначил выход карандашом»."),
            new Entry("task_generator", "Питание восстановлено", "Впервые полностью починить генератор", "«После запуска заработал телефон в пустой диспетчерской. Звонила кухня. Они спрашивали, можно ли снова включать чайник»."),
            new Entry("task_panel", "Затопленный сектор", "Впервые завершить задачу на щитке в водной зоне", "«На нижней ступеньке начертили отметку уровня воды. К утру она оказалась сухой. Вторую отметку кто-то провёл выше двери»."),
            new Entry("task_valve", "Акт по вентилю № 4", "Впервые завершить задачу с вентилем", "«Манометр запаздывает на секунду. Под стрелкой кто-то написал маркером: “Подожди”. Запись оставили при замене стекла»."),
            new Entry("task_lift", "Заявка на ремонт кабины", "Впервые успешно починить лифт", "«Двери открылись на нижнем этаже. В кабине стоял термос, оставленный утренней сменой. Утром его никто не забрал»."),
            new Entry("task_cables", "Незапланированная остановка", "Впервые успешно саботировать лифт", "«Кабина приняла вызов и осталась на месте. В журнале значилось: “Двери удерживаются вручную”. По камере кабина была пуста»."),
            new Entry("card_door", "Карта без владельца", "Впервые открыть дверь ключ-картой зоны", "«Пропуск лежал перед считывателем. Он числился за сотрудником, который сдал его два месяца назад»."),
            new Entry("vent_travel", "Обход шахты", "Впервые завершить переход через вентиляцию за охотника", "«На каждом люке мелом указан этаж. На трёх люках с разных этажей написано одно и то же: “Здесь тихо”»."),
            new Entry("match_infection", "Перекличка", "Впервые завершить матч в режиме «Инфекция»", "«На перекличке мы назвали одно имя дважды. Оба ответили. Один голос раздался из коридора»."),
            new Entry("match_plus", "Допоздна", "Впервые завершить раунд в «Игре+»", "«В журнале смены последняя запись сделана в 02:40. Следующая строка уже была заполнена тем же почерком»."),
            new Entry("heal", "Записка из медблока", "Впервые восстановить союзнику ХП за Медика", "«На нижней полке остался один шприц. Приклеила записку: если меня нет, возьми себе. Утром нашла там два»."),
            new Entry("blackout", "Проверка аварийного света", "Впервые применить «Сумрак» за Призрака", "«Погасли даже таблички выхода. После восстановления света обе горели, но одна оказалась на противоположной стене»."),
            new Entry("last_survivor", "Последняя отметка", "Впервые сбежать последним живым выжившим", "«В списке эвакуации одна подпись. Под ней кто-то оставил свободное место ещё для троих»."),
            new Entry("archive_count", "Протокол ночной смены", "Открыть 10 других записей архива", "«Копию журнала оставили у выхода. Если вернётесь за ней, отметьте время возвращения. Предыдущая строка всё ещё пустая»."));

    static {
        var items = new ArrayList<Item>();
        items.add(item("frame_steel", Type.FRAME, "Стальной контур", 100));
        items.add(item("frame_signal", Type.FRAME, "Красная маркировка", 225));
        items.add(item("emblem_iris", Type.EMBLEM, "Диафрагма", 150));
        items.add(item("emblem_wave", Type.EMBLEM, "Радиоволна", 250));
        items.add(item("bg_terminal", Type.BACKGROUND, "Терминал", 150));
        items.add(item("bg_shift", Type.BACKGROUND, "Ночная смена", 300));
        items.add(item("room_night", Type.ROOM, "Ночная смена", 250));
        items.add(item("room_quarantine", Type.ROOM, "Карантин", 350));
        items.add(item("death_rebound", Type.DEATH, "Отскок", 250));
        items.add(item("death_lines", Type.DEATH, "Ночной отчёт", 400));
        items.add(item("win_diagonal", Type.WIN, "Диагональ", 350));
        items.add(item("win_lines", Type.WIN, "Протокол", 500));
        items.add(item("seal_evac", Type.SEAL, "Эвакуация подтверждена", 0));
        items.add(item("seal_shift", Type.SEAL, "Смена закрыта", 0));
        items.add(item("frame_pass", Type.FRAME, "Пропуск B‑01", 100));
        items.add(item("frame_glass", Type.FRAME, "Смотровое стекло", 150));
        items.add(item("frame_hazard", Type.FRAME, "Аварийный контур", 150));
        items.add(item("frame_frost", Type.FRAME, "Холодный отсек", 200));
        items.add(item("frame_crack", Type.FRAME, "Разгерметизация", 250));
        items.add(item("frame_power", Type.FRAME, "Резервное питание", 300));

        items.add(item("bg_corridor", Type.BACKGROUND, "Ночная смена", 100));
        items.add(item("bg_cryo", Type.BACKGROUND, "Криозал", 150));
        items.add(item("bg_cargo", Type.BACKGROUND, "Грузовой сектор", 150));
        items.add(item("bg_water", Type.BACKGROUND, "Под водой", 200));
        items.add(item("bg_chamber", Type.BACKGROUND, "Камера образца", 250));
        items.add(item("bg_last", Type.BACKGROUND, "Последний свет", 300));

        items.add(item("emblem_keys", Type.EMBLEM, "Дежурный", 100));
        items.add(item("emblem_battery", Type.EMBLEM, "Резерв", 100));
        items.add(item("emblem_drop", Type.EMBLEM, "Глубина", 150));
        items.add(item("emblem_vent", Type.EMBLEM, "Тихий ход", 150));
        items.add(item("emblem_eye", Type.EMBLEM, "Наблюдатель", 200));
        items.add(item("emblem_paw", Type.EMBLEM, "Нарушитель", 250));

        items.add(item("seal_duty", Type.SEAL, "Смена принята", 100));
        items.add(item("seal_access", Type.SEAL, "Доступ ограничен", 100));
        items.add(item("seal_guard", Type.SEAL, "Проверено охраной", 150));
        items.add(item("seal_sample", Type.SEAL, "Образец изъят", 150));
        items.add(item("seal_signal", Type.SEAL, "Связь потеряна", 200));
        items.add(item("seal_alive", Type.SEAL, "Вернулся живым", 250));

        items.add(item("room_shift", Type.ROOM, "Пересменка", 200));
        items.add(item("room_freight", Type.ROOM, "Грузовой рейс", 250));
        items.add(item("room_medical", Type.ROOM, "Медблок", 250));
        items.add(item("room_lower", Type.ROOM, "Нижний ярус", 300));
        items.add(item("room_radio", Type.ROOM, "Аварийная связь", 350));
        items.add(item("room_blind", Type.ROOM, "Слепая зона", 450));

        pose(items, Lockdown.Role.LAB_ASSISTANT, "Пробирка", 150);
        pose(items, Lockdown.Role.GUARD, "Опора на дубинку", 250);
        pose(items, Lockdown.Role.MEDIC, "Дежурный осмотр", 200);
        pose(items, Lockdown.Role.MELODY, "Проверка ритма", 250);
        pose(items, Lockdown.Role.CURSED, "Последняя отметка", 300);
        pose(items, Lockdown.Role.ENGINEER, "Проверка приборов", 200);
        pose(items, Lockdown.Role.TRAPPER, "У края лужи", 250);
        pose(items, Lockdown.Role.CONDUIT, "На проводе", 200);
        pose(items, Lockdown.Role.LUMINAR, "Световой импульс", 300);
        pose(items, Lockdown.Role.GHOST, "Замирание", 350);
        pose(items, Lockdown.Role.POSSESSED, "Прислушивание", 350);
        pose(items, Lockdown.Role.HOPPER, "Перед прыжком", 150);
        pose(items, Lockdown.Role.MIMIC, "Имитатор", 300);
        items.add(new Item("trophy_0", Type.TROPHY, "На волоске", 100, "Сбежать с 1 ХП и без защиты", "thin", 1, null));
        items.add(new Item("trophy_1", Type.TROPHY, "Без единой ошибки", 150, "5 раз полностью починить генератор без проваленных скиллчеков", "perfect_gen", 5, null));
        items.add(new Item("trophy_2", Type.TROPHY, "Сухие ноги", 150, "5 раз завершить задачу на щитке в водной зоне без перегрузки сети", "dry_panel", 5, null));
        items.add(new Item("trophy_3", Type.TROPHY, "Запасной выход", 150, "Сбежать через 3 разных выхода", "doors", 3, null));
        items.add(new Item("trophy_4", Type.TROPHY, "В последний момент", 200, "Сбежать за последние 10 секунд раунда", "last_second", 1, null));
        items.add(new Item("trophy_5", Type.TROPHY, "Последний свидетель", 300, "5 раз сбежать, оставшись последним живым выжившим в комплексе", "last_survivor", 5, null));
        items.add(new Item("trophy_6", Type.TROPHY, "Находка", 100, "Найти 5 ключ-карт благодаря пассивке лаборанта", "lab_card", 5, null));
        items.add(new Item("trophy_7", Type.TROPHY, "Пульс", 150, "10 раз восстановить союзнику основное деление ХП", "heal", 10, null));
        items.add(new Item("trophy_8", Type.TROPHY, "В ритме", 200, "5 раз набрать комбо 20 на тяжёлой сложности", "rhythm", 5, null));
        items.add(new Item("trophy_9", Type.TROPHY, "Чистый проход", 150, "Обезвредить 15 ловушек", "disarm", 15, null));
        items.add(new Item("trophy_10", Type.TROPHY, "Полный разряд", 250, "5 раз отправить охотника в нокаут четвёртым ударом дубинки", "knockout", 5, null));
        items.add(new Item("trophy_11", Type.TROPHY, "Второй шанс", 250, "Сбежать после срабатывания «Последнего шанса»", "chance_escape", 1, null));
        items.add(new Item("trophy_12", Type.TROPHY, "Первый след", 150, "10 раз совершить первое убийство в раунде", "first_kill", 10, null));
        items.add(new Item("trophy_13", Type.TROPHY, "Из-под пола", 150, "5 раз попасть по выжившему в течение 5 секунд после выхода из вентиляции", "vent_hit", 5, null));
        items.add(new Item("trophy_14", Type.TROPHY, "Обрыв связи", 150, "10 раз успешно саботировать лифт", "task_cables", 10, null));
        items.add(new Item("trophy_15", Type.TROPHY, "Никто не вышел", 250, "5 раз победить без единого побега выживших", "clean_win", 5, null));
        items.add(new Item("trophy_16", Type.TROPHY, "По горячим следам", 200, "За один непрерывный захват снять у выжившего 2 ХП", "grab_two", 1, null));
        items.add(new Item("trophy_17", Type.TROPHY, "Охотничья коллекция", 300, "Победить за каждый из шести классов охотников стандартного режима", "hunter_wins", 6, null));
        items.add(new Item("trophy_18", Type.TROPHY, "Полное затмение", 150, "10 раз попасть «Тихим ударом» во время «Сумрака»", "blackout_hit", 10, null));
        items.add(new Item("trophy_19", Type.TROPHY, "Вязкий след", 150, "5 раз ударить выжившего, пока тот обездвижен лужей", "trap_hit", 5, null));
        items.add(new Item("trophy_20", Type.TROPHY, "По пятам", 200, "5 раз попасть ближним ударом после второго рывка по световому следу", "light_hit", 5, null));
        items.add(new Item("trophy_21", Type.TROPHY, "Тройной шаг", 200, "10 раз попасть ударом с разбега при трёх ускорениях", "hop_hit", 10, null));
        items.add(new Item("trophy_22", Type.TROPHY, "Короткое замыкание", 250, "5 раз прервать электрозахватом ремонт генератора под «Контуром»", "circuit_pull", 5, null));
        items.add(new Item("trophy_23", Type.TROPHY, "Обратный путь", 250, "5 раз попасть по выжившему в течение 3 секунд после «Возврата»", "rewind_hit", 5, null));
        ITEMS = List.copyOf(items);
    }

    private static void pose(List<Item> items, Lockdown.Role role, String name, int price) {
        items.add(new Item("pose_" + role.id(), Type.POSE, name, price, "", "", 0, role));
    }

    static Item item(String id, Type type, String name, int price) {
        return new Item(id, type, name, price, "", "", 0, null);
    }

    static Item find(String id) { return ITEMS.stream().filter(item -> item.id.equals(id)).findFirst().orElse(null); }

    private ExtrasCatalog() {}
}
