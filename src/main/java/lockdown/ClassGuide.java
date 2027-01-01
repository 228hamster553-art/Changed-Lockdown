package lockdown;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import static lockdown.Lockdown.Role;

final class ClassGuide {
    record Entry(String icon, String title, String detail, boolean passive) {}

    static List<Entry> entries(Role role, boolean fast, int pace) {
        return entries(role, fast, pace, true);
    }

    static List<Entry> entries(Role role, boolean fast, int pace, boolean includeBase) {
        List<Entry> list = new ArrayList<>();
        switch (role) {
            case LAB_ASSISTANT -> {
                passive(list, "supplies", "Подготовка", "Стимуляторы действуют на 25% дольше. Шанс найти карту в коробке — 1%. С " + (5 * pace) + "-й минуты он растёт на 0,5% каждые " + pace + " мин до 5%.");
                active(list, role.id(), role.abilityName(), LobbyClient.SURVIVOR_ABILITY, 150,
                        "На " + seconds(40, pace) + " с скорость +10%, усталость накапливается на 15% медленнее. Затем " + seconds(45, pace) + " с интоксикации. Расходник в это время вызывает тошноту, инверсию управления и замедление на 15% на " + seconds(25, pace) + " с.");
            }
            case GUARD -> {
                passive(list, "shield", "Стойкость", "Пять основных делений ХП и одно защитное. После попадания вы неуязвимы " + seconds(3.5, pace) + " с. Усталость не сбивает вас с ног.");
                active(list, role.id(), "Дубинка", LobbyClient.SURVIVOR_ABILITY, 180,
                        "На " + seconds(50, pace) + " с выдаёт дубинку и показывает союзников сквозь стены. Четыре удара без урона. Между ударами 0,75 с. При поломке откат 325 с. Каждое попадание блокирует удар охотника на " + seconds(1.25, pace) + " с. Первые два замедляют на 25% и 40%. Третье заставляет присесть на " + seconds(5, pace) + " с и мутит зрение. Четвёртое оглушает на " + seconds(10, pace) + " с. На " + seconds(3, pace) + " с вы получаете +15% скорости, союзники в 30 м — +5%.");
            }
            case MEDIC -> {
                passive(list, "pulse", "Обнаружение раненых", "Видите раненых союзников в 85 м. Самый раненый светится ярче.");
                passive(list, "response", "Реакция на ранение · 75 с", "Урон союзнику в 50 м даёт вам +15% скорости и +20% к восстановлению стамины и сбросу усталости на " + seconds(15, pace) + " с.");
                active(list, "Медицинский шприц", LobbyClient.MEDIC_SYRINGE, 95,
                        "Достать или убрать. ПКМ лечит вас на 1 ХП и даёт +5% скорости на " + seconds(30, pace) + " с. При полном ХП добавляет временное деление на " + seconds(30, pace) + " с. ЛКМ лечит союзника на 1 ХП и с шансом 50% даёт временное деление на " + seconds(40, pace) + " с.");
                active(list, "Белая пелена", LobbyClient.MEDIC_VEIL, 180,
                        "Скорость +30%, невидимость 85%. В движении расходуется " + seconds(1.0 / pace, 1) + "% в секунду, " + seconds(1.0 / pace, 1) + "% за каждые 5 м и " + seconds(1.0 / pace, 1) + "% в секунду за каждого охотника в 20 м. Стоя — 90% невидимости и расход " + seconds(0.5 / pace, 1) + "% в секунду.");
            }
            case MELODY -> {
                passive(list, "escape", "Ускорение после урона", "После попадания скорость +40% на " + seconds(3, pace) + " с.");
                passive(list, "pursuit", "Погоня", "Пока действует адреналин, видите число вызвавших его охотников в 32 м и расстояние до ближайшего.");
                active(list, "Выбор трека", LobbyClient.MELODY_SETUP, 0, "Выберите трек, сложность и радиус ускорения до включения бумбокса. На лёгкой сложности: скорость +10% союзникам, замедление −7,5% охотникам в 30 м, перезарядка +50% союзникам в 20 м. В 12,5 м стамина восстанавливается на 50% быстрее у союзников и на 10% медленнее у охотников.");
                active(list, role.id(), "Пение", LobbyClient.SURVIVOR_ABILITY, 5,
                        "Включить или выключить бумбокс. Нажимайте ЛКМ и ПКМ в такт. Промах сбрасывает комбо. Максимум эффекта при 20 попаданиях подряд. Средняя сложность усиливает эффект на 25%, тяжёлая — на 50% и добавляет 5 м радиуса.");
            }
            case ENGINEER -> {
                passive(list, "tuning", "Точная настройка", "Чините генераторы на 25% быстрее. Зона успешного скилчека на 30% шире.");
                passive(list, "diagnostic", "Диагностика", "Видите ловушки в 8 м. Удерживайте ПКМ рядом с ловушкой " + seconds(2, pace) + " с, чтобы обезвредить её. Если отойти, прогресс сбросится.");
                skill(list, role, 0, "Выберите генератор или начните ремонт. На " + seconds(12, pace) + " с заглушает шум ремонта и исправляет первую ошибку без потери прогресса.");
            }
            case CURSED -> {
                passive(list, "curse", "Проклятие", "Начинаете с 2 основными и 1 нестабильным делением. Потерянное деление можно восстановить лечением. Пока его нет, усталость растёт на 20% быстрее.");
                passive(list, "witness", "Последний свидетель", "Когда все остальные выжившие погибли или сбежали, третье деление становится основным и восстанавливается. Штраф к усталости исчезает.");
                passive(list, "lifeline", "Последний шанс", "После снятия проклятия один раз за раунд переживаете смертельный удар с 1 ХП. На " + seconds(3, pace) + " с получаете неуязвимость и +30% скорости.");
            }
            case GHOST -> {
                passive(list, "night_eye", "Зрение во тьме", "В темноте видите движущихся выживших в 12 м. На свету силуэты исчезают. При резком выходе из темноты в яркий свет зрение ненадолго размывается.");
                passive(list, "shadow", "Слияние с тьмой", "В темноте невидимы на 85%. Становитесь видны за " + seconds(0.5, pace) + " с до удара и на " + seconds(5, pace) + " с после него, даже при промахе.");
                skill(list, role, 0, "Светильники коротко мигают, затем гаснут во всём комплексе на " + seconds(10, pace) + " с.");
                skill(list, role, 1, "На " + seconds(6, pace) + " с заглушает шаги и прыжки и даёт 90% невидимости. Удар снимает эффект. После удара Призрак остаётся видимым " + seconds(5, pace) + " с.");
                skill(list, role, 2, "Рывок на 5 м по направлению взгляда. На свету в конце рывка замедляет на 20% на " + seconds(1, pace) + " с.");
            }
            case TRAPPER -> {
                passive(list, "harvest", "Кровавая жатва", "Срабатывание лужи даёт 1 заряд крови. Максимум 3. Удар по удерживаемой жертве даёт ещё 1.");
                skill(list, role, 0, "Ставит до трёх ловушек. Жертва стоит " + seconds(2, pace) + " с, затем замедляется на 25% на " + seconds(6, pace) + " с. Союзник может освободить её по ПКМ.");
                skill(list, role, 1, "За " + seconds(4, pace) + " с после срабатывания ловушки можно рвануть к жертве на расстояние до 6 м.");
                skill(list, role, 2, "Наведитесь на свою лужу. После предупреждающей волны её радиус удвоится на " + seconds(6, pace) + " с.");
            }
            case LUMINAR -> {
                passive(list, "trail", "Световой след", "После попадания снарядом за выжившим остаётся видимый вам след на " + seconds(5, pace) + " с.");
                skill(list, role, 0, "Стреляйте на бегу. Рука вспыхивает за " + seconds(0.5, pace) + " с до выстрела. Снаряд летит до 24 м и снимает 1 ХП.");
                skill(list, role, 1, "Рывок на 6 м. Пересеките световой след, чтобы получить повторный рывок на " + seconds(3, pace) + " с.");
                skill(list, role, 2, "На " + seconds(2, pace) + " с мутит зрение выжившим впереди в 8 м, если они смотрят на вас. Стена или поворот головы защищают от вспышки.");
            }
            case HOPPER -> {
                passive(list, "bounce", "Распрыжка", "Каждый прыжок в окне «Прыгай» добавляет 10% скорости, максимум три ступени. Окно длится " + seconds(0.25, pace) + " с. Прыжок требует " + Stamina.HOPPER_JUMP_COST + " стамины, интервал — 1 с.");
                skill(list, role, 0, "В воздухе посмотрите на стену и оттолкнитесь от неё. Промах сбрасывает серию.");
                skill(list, role, 1, "Сразу прыгните с первой ступенью ускорения. Требуется " + Stamina.HOPPER_JUMP_COST + " стамины.");
                skill(list, role, 2, "Резко опуститесь на землю, сохраняя серию прыжков.");
            }
            case CONDUIT -> {
                passive(list, "conductivity", "Проводимость", "В 10 м от подключённого генератора стамина восстанавливается на 20% быстрее.");
                skill(list, role, 0, "Наведитесь на генератор. На " + (3 * pace) + " мин вдвое замедляет ремонт и показывает ремонтников сквозь стены. Новый контур снимает предыдущий.");
                skill(list, role, 1, "Рывок на 8 м. Столкновение со стеной оглушает на " + seconds(1, pace) + " с.");
                skill(list, role, 2, "Притягивает выжившего на 3 м и блокирует бег на " + seconds(1, pace) + " с. За углом связь прерывается.");
            }
            case POSSESSED -> {
                passive(list, "thirst", "Жажда крови", "Погоня начинается, когда выживший замечает вас и получает адреналин. Первое попадание в цель и каждые " + seconds(4, pace) + " с погони дают по 1 заряду, максимум 5. Через " + seconds(5, pace) + " с после конца адреналина теряете 1 заряд каждые " + seconds(2, pace) + " с. Смена цели обнуляет запас.");
                passive(list, "blood_trail", "Кровавый след", "Пока у цели действует адреналин и вы видите её в пределах 32 м, она оставляет видимый всем след на " + seconds(8, pace) + " с. Обоняние недоступно.");
                skill(list, role, 0, "Встаньте в пределах 2 м от кровавого следа выжившего. Навык ведёт к ближайшей точке, затем назад по следу. Повторное нажатие останавливает движение.");
                skill(list, role, 1, "Уже оставленный след выжившего вспыхивает и через " + seconds(0.5, pace) + " с активируется на " + seconds(5, pace) + " с. Первый пересёкший его выживший замедляется на 35% на " + seconds(2, pace) + " с. След гаснет.");
                skill(list, role, 2, "На " + seconds(8, pace) + " с скорость +25%, прыжки без расхода стамины. Первое попадание снимает 2 ХП и завершает эффект. Без попадания — замедление на 25% на " + seconds(3, pace) + " с.");
            }
            case MIMIC -> {
                passive(list, "disguise", "Маскировка", "Появляетесь вместе с выжившими и можете пользоваться их предметами и объектами.");
                active(list, "mimic_absorb", "Поглощение", LobbyClient.SURVIVOR_ABILITY, 0,
                        "Наведитесь на лужу погибшего в 4 м, чтобы забрать вещи и восстановить 1 ХП. Нажмите ещё раз, чтобы принять или снять его облик.");
                active(list, "Бросок ошмётка", LobbyClient.MIMIC_SHARD, HunterAbility.Skill.SHARD.cooldownSeconds,
                        "Делает одно ваше деление нестабильным. Попадание оспаривает ХП жертвы, замедляет её и отключает голос на " + seconds(60, pace) + " с. Повторное попадание снимает отмеченное деление.");
            }
        }
        if (role.hunter) hunter(list, role, pace, includeBase);
        return list;
    }

    private static void passive(List<Entry> list, String icon, String title, String detail) {
        list.add(new Entry("passive/" + icon, title, detail, true));
    }

    private static void active(List<Entry> list, String title, KeyMapping key, int cooldown, String detail) {
        String icon = key.m_90860_().substring("key.lockdown.".length());
        active(list, switch (icon) {
            case "grab", "strike", "scent", "passage", "soften", "shard" -> "hunter_" + icon;
            case "medic_syringe" -> "medic";
            case "melody_setup" -> "melody_setup";
            default -> icon;
        }, title, key, cooldown, detail);
    }

    private static void active(List<Entry> list, String icon, String title, KeyMapping key, int cooldown, String detail) {
        list.add(new Entry(icon, title + " · " + BindingLabel.of(key) + (cooldown > 0 ? " · " + cooldown + " с" : ""),
                detail, false));
    }

    private static void skill(List<Entry> list, Role role, int index, String detail) {
        var skill = ClassSkills.forRole(role).get(index);
        String cost = skill.cost() == 0 ? "" : " · Кровь " + skill.cost();
        active(list, skill.icon(), skill.name() + cost, LobbyClient.ability(skill.index()), skill.cooldown(), detail);
    }

    private static void hunter(List<Entry> list, Role role, int pace, boolean includeBase) {
        String strike = switch (role) {
            case GHOST -> "Тихий удар";
            case HOPPER -> "Удар с разбега";
            case MIMIC -> "Удар в спину";
            default -> "Удар";
        };
        String effect = switch (role) {
            case GHOST -> "Выпад на 1 м вместо 2 м. Оспаривает одно деление ХП вместо прямого урона.";
            case HOPPER -> "Оспаривает одно деление ХП. При трёх ускорениях выпад на 3 м вместо 2 м. Сбрасывает серию.";
            case LUMINAR -> "Оспаривает ХП. По раненой цели со световым следом снимает 1 ХП и гасит след.";
            case MIMIC -> "Выпад на 2 м. Снимает 2 ХП.";
            default -> "Выпад на 2 м. Снимает 1 ХП.";
        };
        if (includeBase || role == Role.GHOST || role == Role.HOPPER || role == Role.MIMIC || role == Role.LUMINAR)
            active(list, strike, LobbyClient.HUNTER_STRIKE, role == Role.GHOST ? 4 : role == Role.HOPPER ? 5 : 10,
                effect + (role == Role.GHOST || role == Role.HOPPER || role == Role.LUMINAR
                        ? " Повторное оспаривание снимает отмеченное деление." : "") + " Промах замедляет на " + seconds(1, pace) + " с.");
        if (!includeBase) return;
        active(list, "Граб", LobbyClient.HUNTER_GRAB, HunterAbility.Skill.GRAB.cooldownSeconds,
                "Выпад на 1 м. Захваченная жертва теряет 1 ХП каждые " + seconds(5, pace) + " с. Нажмите ещё раз, чтобы отпустить. Промах замедляет на " + seconds(1, pace) + " с.");
        if (role != Role.POSSESSED)
            active(list, "Обоняние", LobbyClient.HUNTER_SCENT, HunterAbility.Skill.SCENT.cooldownSeconds,
                    "На " + seconds(15, pace) + " с подсвечивает выживших и показывает расстояние до ближайшего.");
        active(list, "Проникновение", LobbyClient.HUNTER_PASSAGE, HunterAbility.Skill.PASSAGE.cooldownSeconds,
                "Наведитесь на закрытую дверь в 3 м. Оставайтесь рядом " + seconds(3, pace) + " с, чтобы пройти сквозь неё.");
        active(list, "Смягчение", LobbyClient.HUNTER_SOFTEN, 0,
                "Позволяет пролезать в вентиляцию. Повторное нажатие внутри открывает выбор люка, снаружи выключает смягчение. Колесо — выбор, ПКМ — переход. Откат перехода 60 с.");
    }

    private static String seconds(double base, int pace) {
        double seconds = base * pace;
        return seconds == (int) seconds ? Integer.toString((int) seconds) : Double.toString(seconds).replace('.', ',');
    }

    private ClassGuide() {}
}
