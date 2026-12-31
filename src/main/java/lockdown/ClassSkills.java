package lockdown;

import java.util.List;
import static lockdown.Lockdown.Role;

final class ClassSkills {
    record Skill(Role role, int index, String name, int cooldown, int cost) {
        String icon() { return role.id() + "_" + index; }
    }

    static final List<Skill> ALL = List.of(
            new Skill(Role.ENGINEER, 0, "Байпас", 90, 0),
            new Skill(Role.GHOST, 0, "Сумрак", 45, 0),
            new Skill(Role.GHOST, 1, "Тихий шаг", 25, 0),
            new Skill(Role.GHOST, 2, "Скользящая тень", 20, 0),
            new Skill(Role.TRAPPER, 0, "Лужа", 15, 0),
            new Skill(Role.TRAPPER, 1, "Рывок охотника", 0, 1),
            new Skill(Role.TRAPPER, 2, "Разлив", 30, 0),
            new Skill(Role.LUMINAR, 0, "Световой снаряд", 8, 0),
            new Skill(Role.LUMINAR, 1, "Вспышка", 20, 0),
            new Skill(Role.LUMINAR, 2, "Засветка", 30, 0),
            new Skill(Role.HOPPER, 0, "Отскок", 20, 0),
            new Skill(Role.HOPPER, 1, "Низкий старт", 30, 0),
            new Skill(Role.HOPPER, 2, "Резкая посадка", 15, 0),
            new Skill(Role.CONDUIT, 0, "Контур", 40, 0),
            new Skill(Role.CONDUIT, 1, "Разряд", 18, 0),
            new Skill(Role.CONDUIT, 2, "Электрозахват", 25, 0),
            new Skill(Role.POSSESSED, 0, "Возврат", 12, 1),
            new Skill(Role.POSSESSED, 1, "Кровавая петля", 20, 2),
            new Skill(Role.POSSESSED, 2, "Бешенство", 35, 3));

    static List<Skill> forRole(Role role) {
        return ALL.stream().filter(skill -> skill.role == role).toList();
    }

    static Role role(String icon) {
        for (var role : Role.values()) if (role.id().equals(icon)) return role;
        return null;
    }

    private ClassSkills() {}
}
