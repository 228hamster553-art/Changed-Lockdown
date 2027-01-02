import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { resolve } from 'node:path';
import { onlineMatches } from './online-matches.mjs';

const registryFile = process.env.LOCKDOWN_REGISTRY;
const releaseFile = process.env.LOCKDOWN_RELEASES || new URL('../src/main/resources/assets/lockdown/releases.json', import.meta.url);

const registrations = registryFile ? JSON.parse(await readFile(resolve(registryFile), 'utf8')) : [];
const allowed = new Map();
const addresses = new Set();
for (const { token, address, name } of registrations) {
    if (typeof token !== 'string' || !/^[0-9A-Za-z_-]{32,128}$/.test(token) || allowed.has(token)
            || typeof address !== 'string' || !/^(?:[a-z0-9.-]+|\[[0-9a-f:]+\])(?::\d{1,5})?$/i.test(address)
            || address.length > 255 || addresses.has(address.toLowerCase()) ||
            typeof name !== 'string' || !name.trim() || name.length > 64 || /[\u0000-\u001f]/.test(name)) {
        throw new Error('Invalid or duplicate server registration');
    }
    allowed.set(token, { address, name: name.trim() });
    addresses.add(address.toLowerCase());
}
if (allowed.size > 500) throw new Error('Maximum 500 registered servers');

const live = new Map();
const interval = 100_000;
const phases = new Set(['Ожидание', 'Лобби', 'Подготовка', 'Идёт раунд']);
const modes = new Set(['—', 'Стандартная игра', 'Игра+', 'Инфекция', 'Свободная игра']);

function json(res, code, body) {
    res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
    res.end(JSON.stringify(body));
}

function integer(value, low, high) {
    return Number.isInteger(value) && value >= low && value <= high;
}

async function heartbeat(req, res) {
    const token = (req.headers.authorization || '').replace(/^Bearer /, '');
    const registered = allowed.get(token);
    if (!registered) return json(res, 401, {});
    try {
        let bytes = 0;
        const chunks = [];
        for await (const chunk of req) {
            bytes += chunk.length;
            if (bytes > 2048) return json(res, 413, {});
            chunks.push(chunk);
        }
        const { online, capacity, mode, status, version, protocol, watchRoom, changed = "", addon = "" } = JSON.parse(Buffer.concat(chunks).toString('utf8'));
        if (!integer(capacity, 1, 100000) || !integer(online, 0, 100000)
                || !modes.has(mode) || !phases.has(status)
                || typeof version !== 'string' || !/^[0-9][0-9A-Za-z.-]{0,39}$/.test(version)
                || typeof protocol !== 'string' || !/^[0-9]{1,10}$/.test(protocol)
                || ![changed, addon].every(value => typeof value === "string" && /^[0-9A-Za-z.+-]{0,40}$/.test(value))
                || !integer(watchRoom, -1, 0x7fffffff) || (watchRoom >= 0 && status !== 'Идёт раунд')) return json(res, 400, {});
        live.set(registered.address, {
            expires: Date.now() + interval,
            entry: { ...registered, online, capacity, mode, status, version, protocol, watchRoom, changed, addon },
        });
        return json(res, 200, {});
    } catch {
        if (!res.headersSent) return json(res, 400, {});
    }
}

const server = createServer({
    headersTimeout: 5000,
    requestTimeout: 10000,
    // Java HttpClient advertises h2c on plain HTTP. Serve that request as HTTP/1.1.
    shouldUpgradeCallback: req => req.url === '/v2/relay' && req.headers.upgrade?.toLowerCase() === 'websocket',
}, async (req, res) => {
    const path = req.url.split('?', 1)[0];
    if (online && req.method === 'POST' && path === '/v2/online') return online(req, res, json);
    if (req.method === 'POST' && path === '/v1/heartbeat') return heartbeat(req, res);
    if (req.method === 'GET' && path === '/v1/servers') {
        const now = Date.now();
        for (const [address, server] of live) if (server.expires <= now) live.delete(address);
        const snapshot = Array.from(live.values(), server => server.entry);
        snapshot.sort((a, b) => b.online - a.online || a.name.localeCompare(b.name));
        return json(res, 200, snapshot);
    }
    if (req.method === 'GET' && path === '/v1/releases') {
        try {
            return json(res, 200, JSON.parse(await readFile(releaseFile, 'utf8')));
        } catch {
            return json(res, 503, {});
        }
    }
    return json(res, 404, {});
});
const online = process.env.LOCKDOWN_ONLINE || process.env.LOCKDOWN_ONLINE_CONFIG
    ? onlineMatches(process.env.LOCKDOWN_ONLINE, server) : null;
if (!registryFile && !online) throw new Error('Set LOCKDOWN_REGISTRY or LOCKDOWN_ONLINE');
server.listen(Number(process.env.PORT || 8787), process.env.HOST || '127.0.0.1');
