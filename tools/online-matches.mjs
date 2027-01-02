import { readFileSync, renameSync, writeFileSync } from 'node:fs';
import { relay } from './online-relay.mjs';
import { service } from './online-service.mjs';

export function onlineMatches(file, httpServer) {
    const readConfig = () => file ? JSON.parse(readFileSync(file, 'utf8'))
        : JSON.parse(process.env.LOCKDOWN_ONLINE_CONFIG);
    const config = readConfig();
    const relayOptions = { bind: '127.0.0.1', port: 8788, host: '127.0.0.1', ...config.relay };
    if (!Number.isInteger(relayOptions.port) || relayOptions.port < 1 || relayOptions.port > 65535 || !relayOptions.host || typeof config.state !== 'string')
        throw new Error('Missing relay or rating state configuration');
    if (!relayOptions.cert && relayOptions.host !== '127.0.0.1') throw new Error('Plain relay is loopback-only');
    const pairs = new Set(), tickets = new Map();
    const secure = relay(tickets, relayOptions, httpServer);
    const endpoint = { relay: relayOptions.host, port: relayOptions.port, tls: secure, websocket: relayOptions.websocket === true };
    const load = path => {
        try { return JSON.parse(readFileSync(path, 'utf8')); }
        catch (error) { if (error.code !== 'ENOENT') throw error; }
    };
    const persist = path => next => {
        writeFileSync(path + '.tmp', JSON.stringify(next), { mode: 0o600 });
        renameSync(path + '.tmp', path);
    };
    const shopPath = config.shopState || config.state + '.shop';
    const api = service(readConfig, {
        shop: load(shopPath), scores: load(config.state),
        saveShop: persist(shopPath), saveScores: persist(config.state),
    }, { pairs, tickets, endpoint });
    setInterval(() => api.expire(Date.now()), 1000).unref();
    return async (req, res, json) => {
        try {
            const chunks = [];
            let size = 0;
            for await (const chunk of req) {
                size += chunk.length;
                if (size > 65536) return json(res, 413, {});
                chunks.push(chunk);
            }
            const now = Date.now();
            const body = JSON.parse(Buffer.concat(chunks).toString('utf8'));
            return json(res, 200, await api.request(body, req.headers.authorization, now));
        } catch (error) {
            return json(res, error.status || (error instanceof SyntaxError ? 400 : 500),
                { error: error.status ? error.message : 'Ошибка сервиса' });
        }
    };
}
