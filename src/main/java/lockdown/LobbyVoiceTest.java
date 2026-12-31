package lockdown;

import de.maxhenkel.voicechat.VoicechatClient;
import de.maxhenkel.voicechat.voice.client.ClientManager;
import de.maxhenkel.voicechat.voice.client.speaker.SpeakerManager;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;

final class LobbyVoiceTest {
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile boolean cancelled;

    boolean start(boolean intercom, Runnable failed) {
        var client = ClientManager.getClient();
        var mic = client == null ? null : client.getMicThread();
        var states = ClientManager.getPlayerStateManager();
        if (mic == null || mic.isClosed() || states == null || states.isMuted() || states.isDisabled()) return false;
        if (!running.compareAndSet(false, true)) return false;
        cancelled = false;
        var worker = new Thread(() -> {
            mic.setMicrophoneLocked(true);
            try (var radio = new IntercomRadio()) {
                var speaker = SpeakerManager.createSpeaker(client.getSoundManager(), UUID.randomUUID());
                try {
                    speaker.open();
                    long until = LobbyTransition.now() + 3000;
                    while (!cancelled && !mic.isClosed() && !states.isMuted() && LobbyTransition.now() < until) {
                        short[] samples = mic.pollProcessedAudio(true);
                        if (samples == null || samples.length == 0) {
                            Thread.sleep(5);
                            continue;
                        }
                        if (intercom) radio.filter(samples);
                        speaker.play(samples, VoicechatClient.CLIENT_CONFIG.voiceChatVolume.get().floatValue(), null);
                    }
                } finally {
                    speaker.close();
                }
            } catch (Exception error) {
                if (!cancelled) Minecraft.m_91087_().execute(failed);
            } finally {
                mic.setMicrophoneLocked(false);
                running.set(false);
            }
        }, "Lockdown voice test");
        worker.setDaemon(true);
        worker.start();
        return true;
    }

    void stop() { cancelled = true; }
}
