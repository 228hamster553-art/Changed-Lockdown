package lockdown.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import lockdown.ArenaLightVisual;

@Mixin(value = SpriteLoader.class, remap = false)
abstract class ArenaSpriteMixin {
    @Shadow @Final private ResourceLocation f_244500_;

    @Mixin(value = SpriteContents.class, remap = false)
    interface Images {
        @Accessor("f_243731_") NativeImage[] lockdown$images();
    }

    @ModifyVariable(method = "m_261295_", at = @At("HEAD"), argsOnly = true)
    private List<SpriteContents> lockdown$unlitSprites(List<SpriteContents> sprites) {
        if (!TextureAtlas.f_118259_.equals(f_244500_)) return sprites;
        var result = new ArrayList<>(sprites);
        for (SpriteContents sprite : sprites) {
            var id = sprite.m_246162_();
            if (!ArenaLightVisual.needsVariant(id)) continue;
            int width = sprite.m_246492_(), height = sprite.m_245330_();
            var source = ((Images) (Object) sprite).lockdown$images()[0];
            var pixels = new NativeImage(width, height, false);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int color = source.m_84985_(x, y);
                    pixels.m_84988_(x, y, (color & 0xff000000) | ((color & 0x00fcfcfc) >>> 2));
                }
            }
            result.add(new SpriteContents(ArenaLightVisual.variant(id), new FrameSize(width, height),
                    pixels, AnimationMetadataSection.f_119012_));
        }
        return result;
    }
}
