import { createServer as tcp } from 'node:net';
import { createServer as tls } from 'node:tls';
import { readFileSync } from 'node:fs';

export function relay(tickets, options) {
    function connect(socket) {
        socket.on('error', () => socket.destroy());
        socket.setTimeout(8000, () => socket.destroy());
        let line = Buffer.alloc(0);
        const read = chunk => {
            const end = chunk.indexOf(10);
            line = Buffer.concat([line, end < 0 ? chunk : chunk.subarray(0, end)], Math.min(129, line.length + (end < 0 ? chunk.length : end)));
            if (line.length > 128) return socket.destroy();
            if (end < 0) return;
            socket.removeListener('data', read);
            const token = line.toString('ascii');
            const entry = tickets.get(token);
            if (!entry || entry.pair.expires <= Date.now() || entry.pair[entry.side]) return socket.destroy();
            tickets.delete(token);
            const pair = entry.pair;
            socket.pause();
            if (end + 1 < chunk.length) socket.unshift(chunk.subarray(end + 1));
            pair[entry.side] = socket;
            socket.on('close', () => pair.close());
            socket.setTimeout(0);
            if (pair.host && pair.guest) {
                pair.host.write('OK\n');
                pair.guest.write('OK\n');
                pair.host.pipe(pair.guest);
                pair.guest.pipe(pair.host);
            }
        };
        socket.on('data', read);
    }

    const secure = Boolean(options.cert && options.key);
    if (Boolean(options.cert) !== Boolean(options.key) || (!secure && options.bind !== '127.0.0.1'))
        throw new Error('Public relay requires a TLS certificate and private key');
    const server = secure ? tls({ cert: readFileSync(options.cert), key: readFileSync(options.key),
        minVersion: 'TLSv1.2', handshakeTimeout: 8000 }, connect) : tcp(connect);
    server.maxConnections = 1024;
    server.listen(options.port, options.bind);
    return secure;
}
