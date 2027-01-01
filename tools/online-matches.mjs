import { randomBytes } from 'node:crypto';
import { readFileSync, renameSync, writeFileSync } from 'node:fs';
import { relay } from './online-relay.mjs';
import { shop } from './online-shop.mjs';

const secret = (bytes = 24) => randomBytes(bytes).toString('base64url');
const number = (value, min, max) => Number.isInteger(value) && value >= min && value <= max;
const modes = new Set(['STANDARD', 'PLUS', 'INFECTION', 'FREE']);
const validKey = key => typeof key === 'string' && /^[A-Za-z0-9._+-]{1,48}$/.test(key);
const failure = (status, error) => Object.assign(new Error(error), { status });
const lease = 12_000;

export function onlineMatches(file, httpServer) {
    const readConfig = () => file ? JSON.parse(readFileSync(file, 'utf8'))
        : JSON.parse(process.env.LOCKDOWN_ONLINE_CONFIG);
    const config = readConfig();
    const store = shop(config.shopState || config.state + '.shop', failure);
    const range = { initial: 100, everySeconds: 15, step: 50, maximum: 600, size: 2, ...config.range };
    if (!number(range.initial, 0, 100000) || !number(range.maximum, range.initial, 100000)
        || !number(range.step, 1, 10000) || !number(range.everySeconds, 1, 3600) || !number(range.size, 2, 8))
        throw new Error('Invalid ranked range configuration');
    const relayOptions = { bind: '127.0.0.1', port: 8788, host: '127.0.0.1', ...config.relay };
    if (!number(relayOptions.port, 1, 65535) || !relayOptions.host || typeof config.state !== 'string')
        throw new Error('Missing relay or rating state configuration');
    if (!relayOptions.cert && relayOptions.host !== '127.0.0.1') throw new Error('Plain relay is loopback-only');
    function accounts() {
        const rows = readConfig().players;
        const result = new Map();
        const names = new Set();
        for (const row of rows) {
            const name = row.name?.toLowerCase();
            if (typeof name !== 'string' || typeof row.token !== 'string'
                || !/^[a-z0-9_]{3,16}$/.test(name) || !/^[A-Za-z0-9_-]{32,128}$/.test(row.token)
                || names.has(name) || result.has(row.token)) throw new Error('Invalid account registry');
            names.add(name);
            result.set(row.token, { id: name, name: row.name, verified: row.verified === true });
        }
        return result;
    }
    accounts();
    let scores = { players: {}, completed: {} };
    try { scores = JSON.parse(readFileSync(config.state, 'utf8')); }
    catch (error) { if (error.code !== 'ENOENT') throw error; }
    const rooms = new Map(), queue = new Map(), matches = new Map(), tickets = new Map(), pairs = new Set();
    const secure = relay(tickets, relayOptions, httpServer);
    const endpoint = { relay: relayOptions.host, port: relayOptions.port, tls: secure, websocket: relayOptions.websocket === true };
    const rating = id => Object.hasOwn(scores.players, id) ? scores.players[id].rating : 1000;
    const accountFor = id => [...accounts().values()].find(row => row.id === id);
    const matching = (a, b) => a.mode === b.mode && a.compat === b.compat;
    const ranked = room => room.ranked && accountFor(room.owner)?.verified === true && room.mode !== 'FREE';

    function expire(now) {
        for (const room of rooms.values()) if (room.expires <= now) remove(room);
        for (const pair of pairs) if ((!pair.host || !pair.guest) && pair.expires <= now) pair.close();
        for (const match of matches.values()) {
            if (match.deadline <= now) cancel(match, true);
        }
        for (const [id, row] of queue) if (now - row.seen > lease && !row.match) queue.delete(id);
    }

    function cancel(match, requeue) {
        matches.delete(match.id);
        for (const id of match.members) {
            const row = queue.get(id);
            if (!row || row.match !== match.id) continue;
            if (requeue && !match.running && match.accepted.has(id)) row.match = null;
            else queue.delete(id);
        }
    }

    function remove(room) {
        rooms.delete(room.id);
        for (const pair of pairs) if (pair.room === room.id) pair.close();
        for (const match of matches.values()) if (match.room === room.id) cancel(match, true);
    }

    function describe(room) {
        return { id: room.id, name: room.name, mode: room.mode, version: room.version, compat: room.compat,
            online: room.members.length, capacity: room.capacity, status: room.status, watchable: room.watchable,
            ranked: ranked(room) };
    }

    function join(room, account, now) {
        if (!room) throw failure(410, 'Хост закрыл мир или лобби');
        const reserved = [...matches.values()].find(m => m.room === room.id);
        const member = room.members.includes(account.id);
        const inMatch = reserved?.members.includes(account.id);
        if (inMatch && reserved.accepted.size !== reserved.members.length) throw failure(409, 'Ожидание подтверждения');
        if (reserved && !inMatch && !(room.status === 'RUNNING' && room.watchable))
            throw failure(409, 'Места зарезервированы');
        if (!member && !inMatch && (room.status !== 'LOBBY' ? !room.watchable || room.status !== 'RUNNING'
            : room.members.length + [...pairs].filter(p => p.room === room.id && !p.admitted).length >= room.capacity))
            throw failure(409, 'Нет свободного места');
        if (account.id === room.owner) return { ...describe(room), local: true };
        for (const old of pairs) if (old.room === room.id && old.player === account.id) old.close();
        const pair = { room: room.id, player: account.id, name: account.name, id: secret(12), expires: now + 30_000,
            hostToken: secret(), guestToken: secret(), announced: false, admitted: false,
            close() {
                if (!pairs.delete(this)) return;
                tickets.delete(this.hostToken);
                tickets.delete(this.guestToken);
                this.host?.destroy();
                this.guest?.destroy();
            } };
        pairs.add(pair);
        tickets.set(pair.hostToken, { pair, side: 'host' });
        tickets.set(pair.guestToken, { pair, side: 'guest' });
        return { ...describe(room), ticket: pair.guestToken, ...endpoint };
    }

    function assemble(now) {
        const waiting = [...queue.values()].filter(row => row.ranked && !row.match && now - row.seen <= lease)
            .sort((a, b) => a.since - b.since);
        const window = row => Math.min(range.maximum, range.initial + Math.floor((now - row.since) / (range.everySeconds * 1000)) * range.step);
        for (const first of waiting) {
            if (first.match) continue;
            for (const room of rooms.values()) {
                if (!room.public || !ranked(room) || room.status !== 'LOBBY' || room.capacity < range.size
                    || room.members.length !== 1 || !matching(first, room)
                    || [...matches.values()].some(match => match.room === room.id)) continue;
                const host = queue.get(room.owner);
                if (!host?.ranked || host.match || now - host.seen > lease || !matching(host, first)) continue;
                const nearby = (a, b) => Math.abs(rating(a.id) - rating(b.id)) <= Math.min(window(a), window(b));
                if (!nearby(first, host)) continue;
                const group = first === host ? [host] : [first, host];
                for (const row of waiting) {
                    if (group.length >= range.size) break;
                    if (!row.match && !group.includes(row) && matching(first, row) && group.every(other => nearby(row, other))) group.push(row);
                }
                if (group.length !== range.size) continue;
                const match = { id: secret(), room: room.id, owner: room.owner, members: group.map(row => row.id),
                    accepted: new Set(), deadline: now + 20_000, running: false };
                matches.set(match.id, match);
                for (const row of group) row.match = match.id;
                break;
            }
        }
    }

    function profile(account) {
        const entries = Object.entries(scores.players).sort((a, b) => b[1].rating - a[1].rating || a[0].localeCompare(b[0]));
        return { rating: rating(account.id), rank: entries.findIndex(([id]) => id === account.id) + 1,
            change: Object.hasOwn(scores.players, account.id) ? scores.players[account.id].change : 0,
            leaders: entries.slice(0, 10).map(([name, value]) => ({ name, rating: value.rating })) };
    }

    function result(match, account, outcomes) {
        if (!account.verified) throw failure(403, 'Хост не подтверждён');
        if (Object.hasOwn(scores.completed, match)) {
            if (scores.completed[match] !== account.id) throw failure(403, 'Другой хост');
            return {};
        }
        const selected = matches.get(match);
        if (!selected?.running || selected.owner !== account.id || !Array.isArray(outcomes)
            || outcomes.length !== selected.members.length) throw failure(409, 'Матч не зарегистрирован');
        const players = new Map(outcomes.map(row => [row.id, row]));
        if (players.size !== selected.members.length || !selected.members.every(id => {
            const row = players.get(id);
            return row && typeof row.hunter === 'boolean' && typeof row.won === 'boolean';
        }) || !outcomes.some(row => row.hunter) || !outcomes.some(row => !row.hunter)
            || new Set(outcomes.filter(row => row.won).map(row => row.hunter)).size > 1)
            throw failure(400, 'Некорректный состав или исход');
        const next = structuredClone(scores);
        for (const row of outcomes) {
            const opponents = outcomes.filter(other => other.hunter !== row.hunter);
            const expected = opponents.reduce((sum, other) => sum + 1 / (1 + 10 ** ((rating(other.id) - rating(row.id)) / 400)), 0) / opponents.length;
            const updated = Math.max(0, rating(row.id) + Math.round(32 * (Number(row.won) - expected)));
            next.players[row.id] = { rating: updated, change: updated - rating(row.id) };
        }
        next.completed[match] = account.id;
        writeFileSync(config.state + '.tmp', JSON.stringify(next), { mode: 0o600 });
        renameSync(config.state + '.tmp', config.state);
        scores = next;
        cancel(selected, false);
        return {};
    }

    function dispatch(account, body, now) {
        const id = account.id;
        const room = rooms.get(body.room);
        switch (body.op) {
        case 'shop': return store.read(account);
        case 'buy':
            store.purchase(account, body.item);
            return store.read(account);
        case 'settle':
            if (!room || room.owner !== id || room.status !== 'RUNNING') throw failure(403, 'Раунд недоступен');
            if (room.settled && room.settled !== body.receipt) throw failure(409, 'Раунд уже учтён');
            store.settle(room, body.receipt, body.rows, now);
            room.settled = body.receipt;
            return {};
        case 'catalog': return { rooms: [...rooms.values()].filter(row => row.public).map(describe), ...profile(account) };
        case 'host': {
            const { local, public: visible, mode, version, compat, status, capacity, members, watchable } = body;
            if (!number(local, 1, 2147483647) || !modes.has(mode) || !validKey(version) || !validKey(compat)
                || !['LOBBY', 'COUNTDOWN', 'RUNNING', 'WRAP_UP'].includes(status) || !number(capacity, 2, 20)
                || !Array.isArray(members) || !number(members.length, 1, 20) || !members.includes(id)
                || !members.every(name => typeof name === 'string' && /^[a-z0-9_]{3,16}$/.test(name)))
                throw failure(400, 'Некорректные данные лобби');
            let current = rooms.get(id + '.' + local);
            if (!current && [...rooms.values()].filter(row => row.owner === id).length >= 8)
                throw failure(429, 'Слишком много лобби');
            if (!current) current = { id: id + '.' + local, owner: id, code: secret(9), name: account.name };
            const reserved = [...matches.values()].find(m => m.room === current.id);
            if (reserved && (!account.verified || mode !== current.mode || compat !== current.compat)) cancel(reserved, true);
            if (status === 'LOBBY' || !current.participants || current.status === 'LOBBY') {
                current.participants = new Set(members);
                current.settled = null;
            }
            Object.assign(current, { public: visible === true, ranked: body.ranked === true, mode, version, compat, status,
                capacity, members, watchable: watchable === true, expires: now + lease });
            rooms.set(current.id, current);
            const matchesHere = [...matches.values()].filter(m => m.room === current.id);
            const incoming = [...pairs].filter(p => p.room === current.id && !p.host && !p.announced).map(p => {
                p.announced = true;
                return { ticket: p.hostToken, player: p.name, ...endpoint };
            });
            for (const p of pairs) if (p.room === current.id && members.includes(p.player)) p.admitted = true;
            return { code: current.code, incoming, match: matchesHere.find(m => m.accepted.size === m.members.length)?.id,
                roster: matchesHere.find(m => m.accepted.size === m.members.length)?.members, verified: account.verified };
        }
        case 'close':
            if (room?.owner === id) remove(room);
            return {};
        case 'join': {
            const selected = body.code ? [...rooms.values()].find(r => !r.public && r.code === body.code) : room;
            if (!selected || !selected.public && selected.code !== body.code && !body.resume) throw failure(410, 'Лобби недоступно');
            if (!selected.public && body.resume && !selected.members.includes(id)) throw failure(403, 'Нужен код приглашения');
            if (body.compat !== selected.compat) throw failure(409, 'Версии модов различаются');
            return join(selected, account, now);
        }
        case 'search':
            if (!modes.has(body.mode) || !validKey(body.compat) || body.ranked && body.mode === 'FREE') throw failure(400, 'Режим недоступен');
            if (!body.ranked) {
                const current = [...rooms.values()].filter(row => row.public && !row.ranked && row.status === 'LOBBY'
                    && row.owner !== id && matching(row, body) && row.members.length < row.capacity)
                    .sort((a, b) => b.members.length - a.members.length).find(row =>
                        [...pairs].filter(p => p.room === row.id && !p.admitted).length + row.members.length < row.capacity);
                return current ? { connect: join(current, account, now) } : { waiting: true };
            }
            if (!queue.has(id)) queue.set(id, { id, since: now, seen: now, mode: body.mode, compat: body.compat, ranked: true });
            queue.get(id).seen = now;
            assemble(now);
            return status(account, now);
        case 'status':
            if (queue.has(id)) queue.get(id).seen = now;
            assemble(now);
            return status(account, now);
        case 'accept': {
            const match = matches.get(queue.get(id)?.match);
            if (!match || match.id !== body.match) throw failure(409, 'Бронирование истекло');
            match.accepted.add(id);
            if (match.accepted.size === match.members.length) match.deadline = now + 150_000;
            return status(account, now);
        }
        case 'connect': {
            const match = matches.get(queue.get(id)?.match);
            if (!match || match.id !== body.match) throw failure(409, 'Бронирование истекло');
            return { connect: join(rooms.get(match.room), account, now) };
        }
        case 'cancel': {
            const match = matches.get(queue.get(id)?.match);
            if (match?.running) return status(account, now);
            queue.delete(id);
            if (match) cancel(match, true);
            return {};
        }
        case 'start': {
            const match = matches.get(body.match);
            if (!account.verified || match?.owner !== id || !room || !ranked(room) || room.id !== match.room
                || match.accepted.size !== match.members.length || !Array.isArray(body.roster)
                || body.roster.length !== match.members.length || !match.members.every(p => body.roster.includes(p)))
                throw failure(403, 'Рейтинговый состав не подтверждён');
            if (!match.running) {
                match.running = true;
                match.deadline = now + 65 * 60_000;
                for (const p of match.members) queue.delete(p);
            }
            return {};
        }
        case 'abort': {
            const match = matches.get(body.match);
            if (match && match.owner !== account.id) throw failure(403, 'Другой хост');
            if (match) cancel(match, true);
            return {};
        }
        case 'result': return result(body.match, account, body.outcomes);
        default: throw failure(404, 'Неизвестная операция');
        }
    }

    function status(account, now) {
        const row = queue.get(account.id);
        const match = matches.get(row?.match);
        return { waiting: Boolean(row), since: row?.since, match: match?.id, deadline: match?.deadline,
            confirmed: match?.accepted.has(account.id),
            ready: Boolean(match && match.accepted.size === match.members.length), ...profile(account) };
    }

    setInterval(() => expire(Date.now()), 1000).unref();
    return async (req, res, json) => {
        try {
            const account = accounts().get((req.headers.authorization || '').replace(/^Bearer /, ''));
            if (!account) return json(res, 401, { error: 'Нет токена учётной записи' });
            const chunks = [];
            let size = 0;
            for await (const chunk of req) {
                size += chunk.length;
                if (size > 8192) return json(res, 413, {});
                chunks.push(chunk);
            }
            const now = Date.now();
            expire(now);
            return json(res, 200, dispatch(account, JSON.parse(Buffer.concat(chunks).toString('utf8')), now));
        } catch (error) {
            return json(res, error.status || (error instanceof SyntaxError ? 400 : 500),
                { error: error.status ? error.message : 'Ошибка сервиса' });
        }
    };
}
