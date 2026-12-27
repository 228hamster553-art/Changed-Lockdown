package lockdown.mixin;

import de.maxhenkel.voicechat.voice.client.RenderEvents;
import lockdown.RoundHud;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = RenderEvents.class, remap = false)
abstract class VoiceHudMixin {
    private static final Set<String> lockdown$icons = Set.of("microphone", "microphone_whisper", "microphone_off",
            "speaker", "speaker_whisper", "speaker_off", "disconnected", "group");

    @ModifyVariable(method = "renderIcon", at = @At("HEAD"), argsOnly = true)
    private ResourceLocation lockdown$voiceIcon(ResourceLocation icon) {
        String path = icon.m_135815_();
        String prefix = "textures/icons/";
        if (!path.startsWith(prefix) || !path.endsWith(".png")) return icon;
        String name = path.substring(prefix.length(), path.length() - 4);
        return lockdown$icons.contains(name) ? new ResourceLocation("lockdown", "textures/voice/" + name + ".png") : icon;
    }

    @ModifyVariable(method = "renderIcon", at = @At("STORE"), index = 4)
    private int lockdown$positionMicrophone(int original) {
        var window = Minecraft.m_91087_().m_91268_();
        return RoundHud.microphonePosition(original, window.m_85445_(), window.m_85446_());
    }
}
