package lockdown;

import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

final class OnlineRelay implements java.io.Closeable, WebSocket.Listener {
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private final CompletableFuture<Void> ready = new CompletableFuture<>();
    private final CompletableFuture<Socket> game = new CompletableFuture<>();
    private Socket tcp;
    private WebSocket websocket;
    static final ExecutorService IO = Executors.newCachedThreadPool(task -> {
        var thread = new Thread(task, "Lockdown relay");
        thread.setDaemon(true);
        return thread;
    });

    static OnlineRelay connect(OnlineDirectory.Ticket ticket) throws IOException {
        var relay = new OnlineRelay();
        if (ticket.websocket()) {
            relay.openWebSocket(ticket);
        } else {
            relay.tcp = connectTcp(ticket);
        }
        return relay;
    }

    private void openWebSocket(OnlineDirectory.Ticket ticket) throws IOException {
        var url = DirectoryHttp.endpoint(ServerDirectory.url(), "/v2/relay");
        if (!"https".equals(url.getScheme())) throw new IOException("HTTPS required for relay");
        try {
            websocket = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8))
                    .buildAsync(URI.create("wss" + url.toString().substring(5)), this).get(10, TimeUnit.SECONDS);
            websocket.sendBinary(StandardCharsets.US_ASCII.encode(ticket.ticket() + "\n"), true).join();
            ready.get(32, TimeUnit.SECONDS);
        } catch (Exception error) {
            close();
            throw new IOException("WebSocket relay unavailable", error);
        }
    }

    @Override public java.util.concurrent.CompletionStage<?> onBinary(WebSocket socket, ByteBuffer bytes, boolean last) {
        if (!ready.isDone()) {
            if (!bytes.equals(StandardCharsets.US_ASCII.encode("OK\n"))) {
                close();
                return null;
            }
            ready.complete(null);
            socket.request(1);
            return null;
        }
        return game.thenAcceptAsync(local -> {
            try {
                byte[] data = new byte[bytes.remaining()];
                bytes.get(data);
                local.getOutputStream().write(data);
                socket.request(1);
            } catch (IOException error) { close(); }
        }, IO);
    }

    @Override public void onError(WebSocket socket, Throwable error) { close(); }

    @Override public java.util.concurrent.CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
        close();
        return null;
    }

    @Override public void close() {
        close(tcp);
        if (websocket != null) websocket.abort();
        ready.completeExceptionally(new EOFException());
        if (!game.completeExceptionally(new EOFException())) game.thenAccept(OnlineRelay::close);
    }

    private static Socket connectTcp(OnlineDirectory.Ticket ticket) throws IOException {
        if (ticket.ticket() == null || !ticket.ticket().matches("[A-Za-z0-9_-]{32}") || ticket.port() < 1
                || ticket.port() > 65535 || ticket.relay() == null || ticket.relay().isBlank())
            throw new IOException("Invalid relay ticket");
        if (!ticket.tls() && (!"127.0.0.1".equals(ticket.relay())
                || !ServerDirectory.url().matches("http://(127\\.0\\.0\\.1|localhost)(:[0-9]+)?/?")))
            throw new IOException("TLS required for remote relay");
        Socket raw = new Socket();
        try {
            raw.connect(new InetSocketAddress(ticket.relay(), ticket.port()), 5000);
            raw.setSoTimeout(32000);
            raw.setTcpNoDelay(true);
            Socket socket = raw;
            if (ticket.tls()) {
                var factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
                var tls = (SSLSocket) factory.createSocket(raw, ticket.relay(), ticket.port(), true);
                var parameters = tls.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                tls.setSSLParameters(parameters);
                tls.startHandshake();
                socket = tls;
            }
            socket.getOutputStream().write((ticket.ticket() + "\n").getBytes(StandardCharsets.US_ASCII));
            var input = socket.getInputStream();
            if (input.read() != 'O' || input.read() != 'K' || input.read() != '\n') throw new EOFException("Relay unavailable");
            socket.setSoTimeout(0);
            return socket;
        } catch (IOException | RuntimeException error) {
            close(raw);
            throw error;
        }
    }

    static void bridge(Socket first, OnlineRelay second, Runnable done) {
        if (second.tcp == null) {
            if (!second.game.complete(first)) {
                close(first);
                done.run();
                return;
            }
            IO.execute(() -> {
                try {
                    var input = first.getInputStream();
                    var buffer = new byte[16384];
                    int count;
                    while ((count = input.read(buffer)) != -1)
                        second.websocket.sendBinary(ByteBuffer.wrap(buffer, 0, count), true).join();
                } catch (IOException | java.util.concurrent.CompletionException ignored) {
                } finally {
                    second.close();
                    done.run();
                }
            });
            return;
        }
        var closed = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable finish = () -> {
            if (closed.compareAndSet(false, true)) {
                close(first);
                close(second);
                done.run();
            }
        };
        IO.execute(() -> copy(first, second.tcp, finish));
        IO.execute(() -> copy(second.tcp, first, finish));
    }

    private static void copy(Socket from, Socket to, Runnable finish) {
        try { from.getInputStream().transferTo(to.getOutputStream()); }
        catch (IOException ignored) {}
        finally { finish.run(); }
    }

    static void close(java.io.Closeable socket) {
        if (socket != null) try { socket.close(); } catch (IOException ignored) {}
    }

    private OnlineRelay() {}
}
