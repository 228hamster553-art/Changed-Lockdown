package lockdown;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

final class LobbyBackground {
    private static final System.Logger LOG = System.getLogger("Lockdown");
    private static final int COUNT = 6;
    private static final long INTERVAL = 60_000, FADE = 2_000;
    private static Clip current, next;
    private static long started, transition;

    private LobbyBackground() {}

    static void render(GuiGraphics graphics, int width, int height, int tint) {
        long now = System.nanoTime() / 1_000_000;
        if (current == null) {
            current = new Clip(1);
            next = new Clip(2);
        }
        if (!current.ready()) return;
        if (started == 0) started = now;
        if (transition == 0 && now - started >= INTERVAL && next.ready()) transition = now;
        if (transition != 0 && now - transition >= FADE) {
            current.close();
            current = next;
            next = new Clip(current.number % COUNT + 1);
            started = transition;
            transition = 0;
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            current.draw(graphics, width, height, now - started, 1);
            if (transition != 0) {
                float t = (now - transition) / (float) FADE;
                next.draw(graphics, width, height, now - transition, t * t * (3 - 2 * t));
            }
        } finally {
            graphics.m_280246_(1, 1, 1, 1);
            RenderSystem.disableBlend();
        }
        graphics.m_280509_(0, 0, width, height, (tint & 0x00ffffff) | 0x68000000);
    }

    static void stop() {
        if (current == null) return;
        current.close();
        next.close();
        current = next = null;
        started = transition = 0;
    }

    private record Frame(String name, byte[] jpeg) {}

    private static final class Frames {
        final List<Frame> frames = new ArrayList<>();
        final int[] ends;
        final ByteBuffer buffer;

        Frames(int number) throws IOException {
            String path = "/assets/lockdown/lobby/" + number + ".zip";
            try (var stream = LobbyBackground.class.getResourceAsStream(path)) {
                if (stream == null) throw new IOException("Missing " + path);
                try (var zip = new ZipInputStream(stream)) {
                    for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                        if (entry.getName().endsWith(".jpg")) frames.add(new Frame(entry.getName(), zip.readAllBytes()));
                    }
                }
            }
            if (frames.isEmpty()) throw new IOException("Empty " + path);
            frames.sort(Comparator.comparing(Frame::name));
            ends = new int[frames.size()];
            int total = 0, largest = 0;
            for (int i = 0; i < frames.size(); i++) {
                Frame frame = frames.get(i);
                // Each JPEG is named by its sequence number and original GIF delay in milliseconds.
                int delay = Integer.parseInt(frame.name.substring(5, 9));
                ends[i] = total += Math.max(10, delay);
                largest = Math.max(largest, frame.jpeg.length);
            }
            buffer = ByteBuffer.allocateDirect(largest);
        }

        int at(long elapsed) {
            int time = (int) (elapsed % ends[ends.length - 1]);
            int index = 0;
            while (ends[index] <= time) index++;
            return index;
        }

        NativeImage decode(int index) throws IOException {
            buffer.clear();
            buffer.put(frames.get(index).jpeg).flip();
            return NativeImage.m_85062_(buffer);
        }
    }

    private static final class Clip {
        final int number;
        final ResourceLocation id;
        final CompletableFuture<Frames> loading;
        CompletableFuture<NativeImage> pending;
        DynamicTexture texture;
        int displayed = -1, queued;

        Clip(int number) {
            this.number = number;
            id = new ResourceLocation("lockdown", "lobby/background_" + number);
            loading = CompletableFuture.supplyAsync(() -> {
                try {
                    return new Frames(number);
                } catch (IOException | RuntimeException error) {
                    LOG.log(System.Logger.Level.WARNING, "Cannot load lobby background " + number, error);
                    return null;
                }
            });
            queue(0);
        }

        private void queue(int index) {
            queued = index;
            pending = loading.thenApplyAsync(frames -> {
                if (frames == null) return null;
                try {
                    return frames.decode(index);
                } catch (IOException error) {
                    LOG.log(System.Logger.Level.WARNING, "Cannot decode lobby frame " + index, error);
                    return null;
                }
            });
        }

        boolean ready() {
            return texture != null || pending != null && pending.getNow(null) != null;
        }

        void draw(GuiGraphics graphics, int width, int height, long elapsed, float alpha) {
            Frames frames = loading.getNow(null);
            int index = frames.at(elapsed);
            if (pending != null && pending.isDone() && (texture == null || displayed != index)) {
                NativeImage image = pending.getNow(null);
                pending = null;
                if (image != null) {
                    if (texture == null) {
                        texture = new DynamicTexture(image);
                        Minecraft.m_91087_().m_91097_().m_118495_(id, texture);
                    } else {
                        texture.m_117988_(image);
                        texture.m_117985_();
                    }
                    texture.m_117960_(true, false);
                    displayed = queued;
                }
            }
            if (pending == null) queue(index == displayed ? (index + 1) % frames.frames.size() : index);
            NativeImage image = texture.m_117991_();
            int w = image.m_84982_(), h = image.m_85084_();
            double scale = Math.max(width / (double) w, height / (double) h);
            int drawWidth = (int) Math.ceil(w * scale), drawHeight = (int) Math.ceil(h * scale);
            graphics.m_280246_(1, 1, 1, alpha);
            graphics.m_280411_(id, (width - drawWidth) / 2, (height - drawHeight) / 2,
                    drawWidth, drawHeight, 0, 0, w, h, w, h);
        }

        void close() {
            if (texture != null) Minecraft.m_91087_().m_91097_().m_118513_(id);
            if (pending != null) pending.thenAccept(image -> {
                if (image != null) image.close();
            });
        }
    }
}
