package lockdown;

import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

final class OnlineRelay {
    static final ExecutorService IO = Executors.newCachedThreadPool(task -> {
        var thread = new Thread(task, "Lockdown relay");
        thread.setDaemon(true);
        return thread;
    });

    static Socket connect(OnlineDirectory.Ticket ticket) throws IOException {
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

    static void bridge(Socket first, Socket second, Runnable done) {
        var closed = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable finish = () -> {
            if (closed.compareAndSet(false, true)) {
                close(first);
                close(second);
                done.run();
            }
        };
        IO.execute(() -> copy(first, second, finish));
        IO.execute(() -> copy(second, first, finish));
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
