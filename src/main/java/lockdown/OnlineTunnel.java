package lockdown;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import link.e4mc.E4mcClient;
import link.e4mc.QuiclimeSession;
import net.minecraft.server.MinecraftServer;
import net.minecraft.SharedConstants;

// e4mc starts on the integrated server's TCP listener. Keep that listener on loopback.
public final class OnlineTunnel {
    private static MinecraftServer server;
    private static QuiclimeSession session;
    private static volatile String assigned;
    private static String address, probing;
    private static CompletableFuture<Boolean> probe;
    private static long nextProbe, started;
    private static boolean failed;

    public static boolean valid(String host) {
        return host != null && host.matches("[a-z0-9-]{1,63}\\.e4mc\\.link");
    }

    public static void assigned(String domain) {
        if (valid(domain) && E4mcClient.session != null) assigned = domain;
    }

    static synchronized boolean start(MinecraftServer world) {
        if (server != null) return false;
        assigned = null;
        failed = false;
        try {
            var loopback = java.net.InetAddress.getLoopbackAddress();
            int port;
            try (var socket = new java.net.ServerSocket(0, 1, loopback)) { port = socket.getLocalPort(); }
            world.m_129919_().m_9711_(loopback, port);
            session = E4mcClient.session;
            if (session == null) return false;
            server = world;
            started = System.nanoTime();
            return true;
        } catch (IOException | LinkageError error) {
            return false;
        }
    }

    static synchronized String address(MinecraftServer world) {
        if (world != server || session == null || session != E4mcClient.session
                || session.state == QuiclimeSession.State.STOPPED || session.state == QuiclimeSession.State.UNHEALTHY) {
            failed = true;
            return null;
        }
        long now = System.nanoTime();
        if (probe != null && probe.isDone()) {
            address = probe.getNow(false) && probing.equals(assigned) ? probing : null;
            probe = null;
        }
        if (assigned != null && probe == null && now >= nextProbe) {
            String target = probing = assigned;
            probe = CompletableFuture.supplyAsync(() -> ping(target)).completeOnTimeout(false, 10, java.util.concurrent.TimeUnit.SECONDS);
            nextProbe = now + (address == null ? 3 : 25) * 1_000_000_000L;
        }
        failed = address == null && now - started > 35_000_000_000L;
        return address;
    }

    static synchronized boolean failed() { return failed; }

    static synchronized void stop(MinecraftServer world) {
        if (world != server) return;
        if (session != null) session.stop();
        server = null;
        session = null;
        assigned = address = probing = null;
        probe = null;
        nextProbe = 0;
    }

    private static boolean ping(String target) {
        try {
            var host = net.minecraft.client.multiplayer.resolver.ServerAddress.m_171864_(target);
            var resolved = net.minecraft.client.multiplayer.resolver.ServerNameResolver.f_171881_.m_171890_(host);
            if (resolved.isEmpty()) return false;
            try (var socket = new Socket()) {
                socket.connect(resolved.get().m_142641_(), 4000);
                socket.setSoTimeout(4000);
                var out = new DataOutputStream(socket.getOutputStream());
                var handshake = new java.io.ByteArrayOutputStream();
                var packet = new DataOutputStream(handshake);
                packet.writeByte(0);
                varInt(packet, SharedConstants.m_183709_().m_132495_());
                byte[] data = target.getBytes(StandardCharsets.UTF_8);
                varInt(packet, data.length);
                packet.write(data);
                packet.writeShort(host.m_171866_());
                packet.writeByte(1);
                varInt(out, handshake.size());
                handshake.writeTo(out);
                out.writeShort(0x0100);
                out.flush();
                var input = new DataInputStream(socket.getInputStream());
                int size = varInt(input);
                if (size < 3 || size > 65536 || input.readByte() != 0) return false;
                int length = varInt(input);
                if (length <= 0 || length > size) return false;
                byte[] response = input.readNBytes(length);
                if (response.length != length) return false;
                var json = com.google.gson.JsonParser.parseString(new String(response, StandardCharsets.UTF_8)).getAsJsonObject();
                return json.has("players") && json.has("version") && json.has("description");
            }
        } catch (IOException | RuntimeException error) {
            return false;
        }
    }

    private static void varInt(DataOutputStream out, int value) throws IOException {
        while (value > 127) {
            out.writeByte(value & 127 | 128);
            value >>>= 7;
        }
        out.writeByte(value);
    }

    private static int varInt(DataInputStream input) throws IOException {
        int value = 0;
        for (int shift = 0; shift < 32; shift += 7) {
            int next = input.readUnsignedByte();
            value |= (next & 127) << shift;
            if (next < 128) return value;
        }
        throw new IOException("Invalid status response");
    }

    private OnlineTunnel() {}
}
