package lockdown;

import java.util.List;
import net.ltxprogrammer.changed.entity.variant.TransfurVariant;
import net.ltxprogrammer.changed.init.ChangedRegistry;
import net.minecraft.resources.ResourceLocation;
import static lockdown.Lockdown.Role;

public final class HunterSkins {
    record Skin(int id, Role role, String label, int price, String form) {
        long bit() { return 1L << id; }
    }

    // IDs are persistent purchase keys. New forms get new keys.
    static final List<Skin> ALL = List.of(
            new Skin(0, Role.TRAPPER, "Медуза", 350, "changed:form_latex_medusa_cat"),
            new Skin(1, Role.TRAPPER, "Гипнокот", 500, "changed:form_latex_hypno_cat"),
            new Skin(2, Role.CONDUIT, "Тигровая акула", 400, "changed:form_latex_tiger_shark"),
            new Skin(3, Role.CONDUIT, "Электрический угорь", 600, "changed:form_latex_eel"),
            new Skin(4, Role.LUMINAR, "Люминара", 300, "changed_addon:form_luminara_crystal_being/female"),
            new Skin(5, Role.LUMINAR, "Кристальный волк", 550, "changed:form_crystal_wolf_horned"),
            new Skin(6, Role.GHOST, "Снежная барсиха", 300, "changed:form_latex_snow_leopard/female"),
            new Skin(7, Role.GHOST, "Белый барс", 500, "changed_addon:form_latex_white_snow_leopard/male"),
            new Skin(8, Role.POSSESSED, "Тёмный волк", 400, "changed:form_dark_latex_wolf/male"),
            new Skin(9, Role.POSSESSED, "Кровавый волк", 700, "changed:form_latex_mutant_bloodcell_wolf"),
            new Skin(10, Role.HOPPER, "Кристальная кошка", 300, "changed_addon:form_himalayan_crystal_gas_cat/female"),
            new Skin(11, Role.HOPPER, "Ветряной кот", 500, "changed_addon:form_latex_wind_cat/male"),
            new Skin(12, Role.MIMIC, "Затуманенный", 350, "changed_addon:form_dazed_latex"),
            new Skin(13, Role.MIMIC, "Пуро", 650, "changed_addon:form_puro_kind/male"));

    static Skin byId(int id) {
        return id >= 0 && id < ALL.size() ? ALL.get(id) : null;
    }

    static List<Skin> forRole(Role role) {
        return ALL.stream().filter(s -> s.role == role).toList();
    }

    static long mask(Role role) {
        long result = 0;
        for (Skin skin : ALL) if (skin.role == role) result |= skin.bit();
        return result;
    }

    static String form(Role role, LobbyProtocol.Stats stats, String base) {
        for (Skin skin : ALL) {
            if (skin.role == role && stats.selected(skin)) return skin.form;
        }
        return base;
    }

    public static TransfurVariant<?> base(String role, TransfurVariant<?> current) {
        if (role == null || role.isEmpty()) return null;
        for (Skin skin : ALL) {
            if (skin.role.id().equals(role) && skin.form.equals(current.getFormId().toString()))
                return ChangedRegistry.TRANSFUR_VARIANT.getValue(new ResourceLocation(skin.role.defaultForm()));
        }
        return null;
    }

    private HunterSkins() {}
}
