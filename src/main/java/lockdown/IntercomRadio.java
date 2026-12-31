package lockdown;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoderMode;
import java.util.concurrent.ThreadLocalRandom;

/** One continuous 48 kHz mono stream per active microphone. */
final class IntercomRadio implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger("Lockdown");
    private static final int SAMPLE_RATE = 48000;
    private static final float BASS = coefficient(320);
    private static final float TREBLE = coefficient(3800);
    private OpusDecoder decoder;
    private OpusEncoder encoder;
    private float bass, lowPass, output, crackle;
    private long lastFrame;

    private static float coefficient(int hz) {
        return (float) (1 - Math.exp(-2 * Math.PI * hz / SAMPLE_RATE));
    }

    byte[] process(VoicechatApi api, byte[] input) {
        if (input.length == 0) {
            close();
            return input;
        }
        try {
            if (decoder == null) {
                decoder = api.createDecoder();
                encoder = api.createEncoder(OpusEncoderMode.VOIP);
            }
            short[] samples = decoder.decode(input);
            long now = System.nanoTime();
            if (lastFrame == 0 || now - lastFrame > 300_000_000L) crackle = 0.045f;
            lastFrame = now;
            filter(samples);
            return encoder.encode(samples);
        } catch (RuntimeException error) {
            LOG.log(System.Logger.Level.WARNING, "Intercom audio processing failed", error);
            close();
            return input;
        }
    }

    void filter(short[] samples) {
        var random = ThreadLocalRandom.current();
        for (int i = 0; i < samples.length; i++) {
            float voice = samples[i] / 32768f;
            bass += BASS * (voice - bass);
            float amplified = 2.4f * (voice - bass);
            float compressed = amplified / (1 + Math.abs(amplified));
            if (random.nextInt(18000) == 0) crackle = 0.035f;
            float staticNoise = (random.nextFloat() * 2 - 1) * (0.007f + crackle);
            crackle *= 0.998f;
            lowPass += TREBLE * (compressed + staticNoise - lowPass);
            output += TREBLE * (lowPass - output);
            samples[i] = (short) Math.round(output * 30000);
        }
    }

    @Override public void close() {
        if (decoder != null) decoder.close();
        if (encoder != null) encoder.close();
        decoder = null;
        encoder = null;
        bass = lowPass = output = crackle = 0;
        lastFrame = 0;
    }
}
