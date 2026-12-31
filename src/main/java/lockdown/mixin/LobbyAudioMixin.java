package lockdown.mixin;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import lockdown.LobbyMusic;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundBufferLibrary.class)
abstract class LobbyAudioMixin {
    @Inject(method = "m_120204_", at = @At("RETURN"), cancellable = true, remap = false)
    private void lockdown$seek(ResourceLocation file, boolean looping, CallbackInfoReturnable<CompletableFuture<AudioStream>> result) {
        if (!file.m_135827_().equals("lockdown")) return;
        double offset = LobbyMusic.streamOffset(file);
        if (offset <= 0) return;
        result.setReturnValue(result.getReturnValue().thenApplyAsync(stream -> {
            var format = stream.m_6206_();
            long bytes = (long) (offset * format.getFrameRate()) * format.getFrameSize();
            try {
                while (bytes > 0) {
                    int read = stream.m_7118_((int) Math.min(bytes, 32768)).remaining();
                    if (read == 0) break;
                    bytes -= read;
                }
                return stream;
            } catch (IOException error) {
                try { stream.close(); } catch (IOException ignored) {}
                throw new CompletionException(error);
            }
        }));
    }
}
