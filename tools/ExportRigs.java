import com.google.gson.GsonBuilder;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.geom.builders.UVPair;
import org.joml.Vector3f;

class ExportRigs {
    private static final String CHANGED = "net.ltxprogrammer.changed.client.renderer.model.";
    private static final String ADDON = "net.foxyas.changedaddon.client.model.";
    private record Rig(String file, String variant, String model, String texture) {}
    private static final List<Rig> RIGS = List.of(
            new Rig("trapper-base", "changed:form_latex_stiger", CHANGED + "LatexStigerModel", "latex_stiger.png"),
            new Rig("trapper-medusa", "changed:form_latex_medusa_cat", CHANGED + "LatexMedusaCatModel", "latex_medusa_cat.png"),
            new Rig("trapper-hypno", "changed:form_latex_hypno_cat", CHANGED + "LatexHypnoCatModel", "latex_hypno_cat.png"),
            new Rig("conduit-base", "changed:form_latex_shark", CHANGED + "LatexSharkModel", "latex_shark.png"),
            new Rig("conduit-tiger", "changed:form_latex_tiger_shark", CHANGED + "LatexTigerSharkModel", "latex_tiger_shark.png"),
            new Rig("conduit-eel", "changed:form_latex_eel", CHANGED + "LatexEelModel", "latex_eel.png"),
            new Rig("luminar-base", "changed_addon:form_luminara_crystal_being/male", ADDON + "MaleLuminaraCrystalBeingModel", "luminara_crystal_being_male/base.png"),
            new Rig("luminar-female", "changed_addon:form_luminara_crystal_being/female", ADDON + "FemaleLuminaraCrystalBeingModel", "luminara_crystal_being_female/base.png"),
            new Rig("luminar-wolf", "changed:form_crystal_wolf_horned", CHANGED + "LatexCrystalWolfHornedModel", "crystal_wolf_horned.png"),
            new Rig("ghost-base", "changed:form_latex_snow_leopard/male", CHANGED + "LatexSnowLeopardMaleModel", "latex_snow_leopard_male.png"),
            new Rig("ghost-female", "changed:form_latex_snow_leopard/female", CHANGED + "LatexSnowLeopardFemaleModel", "latex_snow_leopard_female.png"),
            new Rig("ghost-white", "changed_addon:form_latex_white_snow_leopard/male", ADDON + "simple.LatexWhiteSnowLeopardMaleModel", "latex_white_snow_leopard_male.png"),
            new Rig("possessed-base", "changed_addon:form_void_fox", ADDON + "VoidFoxModel", "void_fox_new.png"),
            new Rig("possessed-wolf", "changed:form_dark_latex_wolf/male", CHANGED + "DarkLatexWolfMaleModel", "dark_latex_wolf_male.png"),
            new Rig("possessed-bloodcell", "changed:form_latex_mutant_bloodcell_wolf", CHANGED + "LatexMutantBloodcellWolfModel", "latex_mutant_bloodcell_wolf.png"),
            new Rig("hopper-base", "changed_addon:form_himalayan_crystal_gas_cat/male", ADDON + "HimalayanCrystalGasCatMaleModel", "himalayan_crystal_cat_male.png"),
            new Rig("hopper-female", "changed_addon:form_himalayan_crystal_gas_cat/female", ADDON + "HimalayanCrystalGasCatFemaleModel", "himalayan_crystal_cat_female.png"),
            new Rig("hopper-wind", "changed_addon:form_latex_wind_cat/male", ADDON + "LatexWindCatMaleModel", "latex_wind_cat_male.png"),
            new Rig("mimic-base", "changed:form_latex_human", CHANGED + "LatexHumanModel", ""));

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        Files.createDirectories(output);
        List<String> index = new ArrayList<>();
        index.add("Файл\tФорма\tТекстура\tКоличество костей");
        try (ZipFile changed = new ZipFile(args[1]); ZipFile addon = new ZipFile(args[2])) {
            for (Rig rig : RIGS) {
                try {
                    Class<?> type = Class.forName(rig.model());
                    LayerDefinition definition = layer(type);
                    var root = ((MeshDefinition) field(definition, "f_171559_")).m_171576_();
                    Object material = field(definition, "f_171560_");
                    int width = (Integer) field(material, "f_171569_"), height = (Integer) field(material, "f_171570_");
                    var bones = new ArrayList<Map<String, Object>>();
                    walk(root, "rig", "", "", new Vector3f(), bones);
                    var description = Map.of("identifier", "geometry.lockdown." + rig.file().replace('-', '_'),
                            "texture_width", width, "texture_height", height);
                    var geometry = Map.of("format_version", "1.12.0",
                            "minecraft:geometry", List.of(Map.of("description", description, "bones", bones)));
                    var json = new GsonBuilder().setPrettyPrinting().create().toJson(geometry);
                    Files.writeString(output.resolve(rig.file() + ".geo.json"), json);
                    String png = texture(output, rig, rig.model().startsWith(ADDON) ? addon : changed);
                    index.add(rig.file() + ".geo.json\t" + rig.variant() + "\t" + png + "\t" + bones.size());
                    System.out.println(rig.file() + " " + bones.size());
                } catch (Exception | LinkageError error) {
                    var cause = error.getCause() != null ? error.getCause() : error;
                    index.add(rig.file() + "\t" + rig.variant() + "\tОшибка: " + cause);
                    System.err.println(rig.file() + ": " + cause);
                }
            }
        }
        Files.write(output.resolve("index.tsv"), index);
    }

    private static LayerDefinition layer(Class<?> type) throws ReflectiveOperationException {
        for (Method method : type.getDeclaredMethods()) {
            if (!java.lang.reflect.Modifier.isStatic(method.getModifiers()) || method.getReturnType() != LayerDefinition.class
                    || !method.getName().equals("createBodyLayer")) continue;
            if (method.getParameterCount() == 0) return (LayerDefinition) method.invoke(null);
            if (List.of(method.getParameterTypes()).equals(List.of(boolean.class))) return (LayerDefinition) method.invoke(null, false);
        }
        throw new NoSuchMethodException(type.getName() + ".createBodyLayer");
    }

    private static String texture(Path output, Rig rig, ZipFile jar) throws Exception {
        if (rig.texture().isEmpty()) return "Скин игрока";
        var entry = jar.stream().filter(file -> file.getName().startsWith("assets/") &&
                file.getName().endsWith("/" + rig.texture())).findFirst().orElse(null);
        if (entry == null) return "—";
        String texture = rig.file() + ".png";
        try (var stream = jar.getInputStream(entry)) {
            Files.copy(stream, output.resolve(texture), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        return texture;
    }

    @SuppressWarnings("unchecked")
    private static void walk(PartDefinition part, String name, String parent, String path, Vector3f offset,
                             List<Map<String, Object>> bones) throws ReflectiveOperationException {
        var bone = new LinkedHashMap<String, Object>();
        PartPose pose = (PartPose) field(part, "f_171578_");
        Vector3f pivot = new Vector3f(offset).add(pose.f_171405_, pose.f_171406_, pose.f_171407_);
        bone.put("name", name);
        if (!parent.isEmpty()) bone.put("parent", parent);
        // The entity renderer flips X and Y. Bedrock import flips X again on
        // entry to Blockbench, so store the Java X coordinate in the file.
        bone.put("pivot", List.of(pivot.x, 24 - pivot.y, pivot.z));
        if (pose.f_171408_ != 0 || pose.f_171409_ != 0 || pose.f_171410_ != 0)
            bone.put("rotation", List.of(Math.toDegrees(pose.f_171408_), Math.toDegrees(pose.f_171409_),
                    Math.toDegrees(pose.f_171410_)));
        var cubes = new ArrayList<Map<String, Object>>();
        for (Object box : (List<?>) field(part, "f_171577_")) {
            var origin = new Vector3f((Vector3f) field(box, "f_171435_")).add(pivot);
            var size = (Vector3f) field(box, "f_171436_");
            var uv = (UVPair) field(box, "f_171439_");
            Map<String, Object> cube = new LinkedHashMap<>();
            cube.put("origin", List.of(origin.x, 24 - origin.y - size.y, origin.z));
            cube.put("size", List.of(size.x, size.y, size.z));
            cube.put("uv", List.of(uv.m_171612_(), uv.m_171613_()));
            Object expansion = field(box, "f_171437_");
            float inflate = (Float) field(expansion, "f_171459_");
            if (inflate != 0) cube.put("inflate", inflate);
            if ((Boolean) field(box, "f_171438_")) cube.put("mirror", true);
            cubes.add(cube);
        }
        if (!cubes.isEmpty()) bone.put("cubes", cubes);
        bones.add(bone);
        var children = (Map<String, PartDefinition>) field(part, "f_171579_");
        for (var entry : new java.util.TreeMap<>(children).entrySet()) {
            String qualified = path.isEmpty() ? entry.getKey() : path + "__" + entry.getKey();
            walk(entry.getValue(), qualified, name, qualified, pivot, bones);
        }
    }

    private static Object field(Object value, String name) throws ReflectiveOperationException {
        Field field = value.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(value);
    }
}
