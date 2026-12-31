package lockdown;

import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;

public final class ArenaLightVisual {
    private static final Map<String, ResourceLocation> OFF = Map.of(
            "minecraft:block/redstone_lamp_on", new ResourceLocation("minecraft", "block/redstone_lamp"),
            "changed:block/lab_light_on", new ResourceLocation("changed", "block/lab_light"),
            "changed:block/lab_light_small_on", new ResourceLocation("changed", "block/lab_light_small"));

    private static final java.util.Set<ResourceLocation> SOURCES = new java.util.HashSet<>();

    public static boolean needsVariant(ResourceLocation id) {
        if (SOURCES.isEmpty()) {
            for (var block : net.minecraftforge.registries.ForgeRegistries.BLOCKS) {
                if (block.m_49965_().m_61056_().stream().noneMatch(s -> s.m_60791_() > 0)) continue;
                var key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(block);
                if (key != null) SOURCES.add(new ResourceLocation(key.m_135827_(), "block/" + key.m_135815_()));
            }
        }
        if (OFF.containsKey(id.toString()) || id.m_135815_().endsWith("_emissive")) return false;
        if (SOURCES.contains(id)) return true;
        String path = id.m_135815_();
        int split = path.lastIndexOf('_');
        while (split > 0) {
            if (SOURCES.contains(new ResourceLocation(id.m_135827_(), path.substring(0, split)))) return true;
            split = path.lastIndexOf('_', split - 1);
        }
        return false;
    }

    public static ResourceLocation variant(ResourceLocation id) {
        return new ResourceLocation("lockdown", "unlit/" + id.m_135827_() + "/" + id.m_135815_());
    }

    static void receive(ArenaLights.Change change) {
        Minecraft client = Minecraft.m_91087_();
        if (client.f_91073_ == null) return;
        ArenaLights.apply(client.f_91073_, change);
        var min = change.area().min();
        var max = change.area().max();
        client.f_91060_.m_109494_(min.m_123341_(), min.m_123342_(), min.m_123343_(),
                max.m_123341_(), max.m_123342_(), max.m_123343_());
    }

    // Keep the original geometry, orientation, UV layout and cutouts of arbitrary map blocks.
    public static BakedQuad off(BakedQuad quad) {
        TextureAtlasSprite source = quad.m_173410_();
        String id = source.m_245424_().m_246162_().toString();
        ResourceLocation texture = OFF.get(id);
        if (texture == null && needsVariant(source.m_245424_().m_246162_()))
            texture = variant(source.m_245424_().m_246162_());
        TextureAtlasSprite sprite = texture == null ? source
                : Minecraft.m_91087_().m_91258_(TextureAtlas.f_118259_).apply(texture);
        if (sprite.m_245424_().m_246162_().m_135815_().equals("missingno")) sprite = source;
        int[] data = quad.m_111303_().clone();
        int stride = data.length / 4;
        for (int i = 0; i < data.length; i += stride) {
            data[i + 6] = 0;
            if (sprite != source) {
                float u = source.m_174727_(Float.intBitsToFloat(data[i + 4]));
                float v = source.m_174741_(Float.intBitsToFloat(data[i + 5]));
                data[i + 4] = Float.floatToRawIntBits(sprite.m_118367_(u));
                data[i + 5] = Float.floatToRawIntBits(sprite.m_118393_(v));
            } else {
                // Darken the actual sprite, including custom resource pack textures.
                int color = data[i + 3];
                int alpha = id.endsWith("_emissive") ? 0 : color & 0xff000000;
                data[i + 3] = alpha | ((color & 0x00fcfcfc) >>> 2);
            }
        }
        return new BakedQuad(data, quad.m_111305_(), quad.m_111306_(), sprite, true);
    }

    private ArenaLightVisual() {}
}
