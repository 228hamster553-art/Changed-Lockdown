import { randomBytes, createHash } from 'node:crypto';
import { shop } from './online-shop.mjs';
import { administration } from './online-admin.mjs';
import { minecraftLogin } from './online-login.mjs';

const secret = (bytes = 24) => randomBytes(bytes).toString('base64url');
const number = (value, min, max) => Number.isInteger(value) && value >= min && value <= max;
const modes = new Set(['STANDARD', 'PLUS', 'INFECTION', 'FREE']);
const validKey = key => typeof key === 'string' && /^[A-Za-z0-9._+-]{1,48}$/.test(key);
const failure = (status, error) => Object.assign(new Error(error), { status });
const uuid = value => typeof value === 'string' && /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(value);

export function service(readConfig, storage, transport, live = {}, verify) {
    const config = readConfig();
    const store = shop(storage.shop, failure, storage.saveShop);
    const { rooms = new Map(), queue = new Map(), matches = new Map(), shopTickets = new Map() } = live;
    const { pairs = new Set(), tickets = new Map(), endpoint, e4mc = false } = transport;
    const lease = e4mc ? 45_000 : 12_000;
    const range = { initial: 100, everySeconds: 15, step: 50, maximum: 600, size: 2, ...config.range };
    if (!number(range.initial, 0, 100000) || !number(range.maximum, range.initial, 100000)
        || !number(range.step, 1, 10000) || !number(range.everySeconds, 1, 3600) || !number(range.size, 2, 8))
        throw new Error('Invalid ranked range configuration');
    function offlineUuid(name) {
        const bytes = createHash('md5').update('OfflinePlayer:' + name).digest();
        bytes[6] = (bytes[6] & 15) | 48;
        bytes[8] = (bytes[8] & 63) | 128;
        const hex = bytes.toString('hex');
        return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-');
    }

    function accounts() {
        const rows = readConfig().players;
        const result = new Map();
        const names = new Set();
        const uuids = new Set();
        for (const row of rows) {
            const name = row.name?.toLowerCase();
            if (typeof name !== 'string' || typeof row.token !== 'string'
                || !/^[a-z0-9_]{3,16}$/.test(name) || !/^[A-Za-z0-9_-]{32,128}$/.test(row.token)
                || ['__proto__', 'constructor', 'prototype'].includes(name)
                || names.has(name) || result.has(row.token) || row.uuid != null && (!uuid(row.uuid) || uuids.has(row.uuid.toLowerCase())))
                throw new Error('Invalid account registry');
            names.add(name);
            const identity = row.uuid?.toLowerCase();
            if (identity) uuids.add(identity);
            const trusted = store.snapshot().verified;
            result.set(row.token, { id: name, name: row.name, uuid: identity,
                verified: Object.hasOwn(trusted, name) ? trusted[name] : row.verified === true });
        }
        return result;
    }
    const login = minecraftLogin(store, {
        enabled: () => readConfig().minecraftLogin === true,
        configured: () => [...accounts().values()],
        failure, verify, challenges: live.challenges, names: live.names,
    });
    function knownAccounts() {
        const known = new Map(Object.values(store.snapshot().minecraftAccounts).map(account => [
            account.id, { ...account, verified: store.snapshot().verified[account.id] === true },
        ]));
        for (const account of accounts().values()) known.set(account.id, account);
        return known;
    }

    accounts();
    let scores = storage.scores ?? { players: {}, completed: {} };
    scores.base ??= structuredClone(scores.players);
    scores.records ??= {};
    let ratings, lastVoids, lastRecords;
    function replay(omitted) {
        let players = structuredClone(scores.base);
        for (const [id, record] of Object.entries(scores.records)) {
            if (omitted[id]) continue;
            const updated = {};
            for (const row of record.outcomes) {
                const opponents = record.outcomes.filter(other => other.hunter !== row.hunter);
                const previous = players[row.id]?.rating ?? 1000;
                const expected = opponents.reduce((sum, other) =>
                    sum + 1 / (1 + 10 ** (((players[other.id]?.rating ?? 1000) - previous) / 400)), 0) / opponents.length;
                const rating = Math.max(0, previous + Math.round(32 * (Number(row.won) - expected)));
                updated[row.id] = { rating, change: rating - previous };
            }
            Object.assign(players, updated);
        }
        return players;
    }

    function table() {
        const voided = store.snapshot().voided;
        if (lastVoids !== voided || lastRecords !== scores.records) {
            ratings = replay(voided);
            lastVoids = voided;
            lastRecords = scores.records;
        }
        return ratings;
    }
    const rating = id => table()[id]?.rating ?? 1000;
    const accountFor = id => knownAccounts().get(id);
    const matching = (a, b) => a.mode === b.mode && a.compat === b.compat;
    const ranked = room => room.ranked && accountFor(room.owner)?.verified === true && room.mode !== 'FREE';
    const owner = account => {
        const id = readConfig().ownerUuid;
        return uuid(id) && account.uuid === id.toLowerCase();
    };
    const disabled = (kind, id, now = Date.now()) => (store.snapshot().disabled[kind + ':' + id] || 0) > now;
    const blocked = (room, now) => disabled('mode', room.mode, now) || disabled('map', room.map, now);
    const maintenance = () => store.snapshot().disabled.maintenance === true;
    const classIds = new Set(['lab_assistant', 'guard', 'conduit', 'mimic', 'medic', 'melody', 'cursed', 'engineer',
        'ghost', 'trapper', 'luminar', 'hopper', 'possessed']);
    const admin = administration(store, {
        owner, classIds, accounts: () => [...knownAccounts().values()], rated: () => scores.records,
        ratingImpact: id => {
            const before = table(), after = replay({ ...store.snapshot().voided, [id]: true });
            return [...new Set([...Object.keys(before), ...Object.keys(after)])].flatMap(player => {
                const a = before[player]?.rating ?? 1000, b = after[player]?.rating ?? 1000;
                return a === b ? [] : [{ id: player, before: a, after: b }];
            });
        },
        impacted: (kind, id) => {
            const waiting = [...queue.values()].filter(row => kind === 'all' || kind === 'mode' && row.mode === id);
            const affected = [...rooms.values()].filter(room => room.public && room.status === 'LOBBY' &&
                (kind === 'all' || kind === 'class' || room[kind] === id));
            return ['Лобби · ' + affected.length + ' · очередь · ' + waiting.length,
                ...affected.map(room => room.id), ...waiting.map(row => row.id)];
        },
        status: () => [
            { id: 'relay', state: e4mc ? 'e4mc' : 'Слушает', active: pairs.size, pending: tickets.size, maintenance: maintenance() },
            ...[...rooms.values()].map(room => ({ ...describe(room), host: room.owner, map: room.map })),
            ...[...queue.values()].map(row => ({ id: row.id, queue: row.mode, since: row.since, ranked: row.ranked }))
        ]
    }, failure, live.previews);

    function expire(now) {
        for (const room of rooms.values()) {
            if (room.expires <= now) remove(room);
            else if (e4mc) for (const name of Object.keys(room.grants)) {
                if (room.grants[name] <= now && !room.members.includes(name)) delete room.grants[name];
            }
        }
        for (const map of [shopTickets, live.challenges, live.previews]) {
            if (map) for (const [id, row] of map) if (row.until <= now) map.delete(id);
        }
        if (live.names) for (const [id, until] of live.names) if (until <= now) live.names.delete(id);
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
        return { id: room.id, name: room.name, mode: room.mode, version: room.version, compat: room.compat, storage: room.storage,
            online: room.members.length, capacity: room.capacity, status: room.status, watchable: room.watchable,
            ranked: ranked(room) };
    }

    function join(room, account, now) {
        if (!room) throw failure(410, 'Хост закрыл мир или лобби');
        if (e4mc && room.ranked && !ranked(room)) throw failure(403, 'Хост больше не подтверждён');
        const reserved = [...matches.values()].find(m => m.room === room.id);
        const member = room.members.includes(account.id);
        const inMatch = reserved?.members.includes(account.id);
        if (inMatch && reserved.accepted.size !== reserved.members.length) throw failure(409, 'Ожидание подтверждения');
        if (reserved && !inMatch && !(room.status === 'RUNNING' && room.watchable))
            throw failure(409, 'Места зарезервированы');
        const pending = e4mc ? Object.keys(room.grants).filter(name => !room.members.includes(name)).length
            : [...pairs].filter(p => p.room === room.id && !p.admitted).length;
        if (!member && !inMatch && !(e4mc && room.grants[account.id]) && (room.status !== 'LOBBY' ? !room.watchable || room.status !== 'RUNNING'
            : room.members.length + pending >= room.capacity))
            throw failure(409, 'Нет свободного места');
        if (account.id === room.owner) return { ...describe(room), local: true };
        if (e4mc) {
            room.grants[account.id] = now + 90_000;
            return { ...describe(room), address: room.address, pending: !room.admitted.includes(account.id) };
        }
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
        if (maintenance()) return;
        const waiting = [...queue.values()].filter(row => row.ranked && !row.match && now - row.seen <= lease)
            .sort((a, b) => a.since - b.since);
        const window = row => Math.min(range.maximum, range.initial + Math.floor((now - row.since) / (range.everySeconds * 1000)) * range.step);
        for (const first of waiting) {
            if (first.match) continue;
            for (const room of rooms.values()) {
                if (!room.public || !ranked(room) || blocked(room, now) || room.status !== 'LOBBY' || room.capacity < range.size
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
        const entries = Object.entries(table()).sort((a, b) => b[1].rating - a[1].rating || a[0].localeCompare(b[0]));
        return { rating: rating(account.id), rank: entries.findIndex(([id]) => id === account.id) + 1,
            change: table()[account.id]?.change ?? 0,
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
        const room = rooms.get(selected.room);
        next.records[match] = { host: account.id, mode: room?.mode, map: room?.map, date: Date.now(), outcomes };
        next.completed[match] = account.id;
        storage.saveScores(next);
        scores = next;
        cancel(selected, false);
        return {};
    }

    function dispatch(account, body, now) {
        const id = account.id;
        const room = rooms.get(body.room);
        switch (body.op) {
        case 'admin_list':
        case 'admin_preview':
        case 'admin_commit': return admin(account, body, now);
        case 'shop': return { ...store.read(account, now), adminUuid: owner(account) ? account.uuid : null,
            news: Object.values(store.snapshot().news).filter(row => row.from <= now && now < row.until)
                .sort((a, b) => b.from - a.from).slice(0, 20) };
        case 'shop_ticket': {
            if (!account.uuid || !uuid(body.session)) throw failure(403, 'У профиля нет подтверждённого UUID');
            for (const [proof, ticket] of shopTickets) if (ticket.until <= now) shopTickets.delete(proof);
            if (shopTickets.size >= 4096) throw failure(429, 'Запросите профиль позже');
            const player = body.player ?? account.uuid;
            if (player !== account.uuid && player !== offlineUuid(account.name))
                throw failure(403, 'UUID не соответствует аккаунту');
            const proof = secret(24);
            shopTickets.set(proof, { player, name: account.name, id, session: body.session, until: now + 30_000 });
            return { proof };
        }
        case 'shop_redeem': {
            const ticket = shopTickets.get(body.proof);
            if (!ticket || ticket.until <= now || ticket.session !== body.session || ticket.player !== body.player
                    || body.name != null && ticket.name !== body.name)
                throw failure(403, 'Подтверждение профиля недействительно');
            if (body.world != null) {
                if (!uuid(body.world)) throw failure(400, 'Некорректный идентификатор мира');
                store.rememberSession(account, body.world, ticket.session, ticket.id, now);
            }
            shopTickets.delete(body.proof);
            const profile = store.read({ id: ticket.id }, now);
            const { rounds, survivorWins, hunterWins, kills, deaths, tasks, points, spent, owned, counters, selected } = profile;
            return { rounds, survivorWins, hunterWins, kills, deaths, tasks, points, spent, owned, counters, selected };
        }
        case 'buy':
            store.purchase(account, body.item, now, body.price);
            return dispatch(account, { op: 'shop' }, now);
        case 'equip':
            store.equip(account, body.slot, body.item);
            return dispatch(account, { op: 'shop' }, now);
        case 'claim':
            store.claim(account, body.id, now);
            return dispatch(account, { op: 'shop' }, now);
        case 'profile_round': {
            const round = body.round;
            if (!uuid(body.world) || !round || !uuid(round.receipt) || !modes.has(round.mode) || !validKey(round.map))
                throw failure(400, 'Некорректная сводка');
            store.settleProfileRound(account, body.world, round, now);
            return {};
        }
        case 'settle':
            if (!room || room.owner !== id || room.status !== 'RUNNING' || room.storage !== 'MOD') throw failure(403, 'Раунд недоступен');
            if (room.settled && room.settled !== body.receipt) throw failure(409, 'Раунд уже учтён');
            store.settle(room, body.receipt, body.rows, now);
            room.settled = body.receipt;
            return {};
        case 'catalog': return { rooms: [...rooms.values()].filter(row => row.public && (row.status !== 'LOBBY' || !blocked(row, now))).map(describe),
            verified: account.verified, maintenance: maintenance(), ...profile(account) };
        case 'host': {
            const { local, public: visible, mode, version, compat, status, capacity, members, watchable, map = 'unknown', storage = 'MOD' } = body;
            if (!['WORLD','PLAYER','MOD'].includes(storage) || !number(local, 1, 2147483647) || !modes.has(mode) || !validKey(version) || !validKey(compat)
                || !['LOBBY', 'COUNTDOWN', 'RUNNING', 'WRAP_UP'].includes(status) || !number(capacity, 2, 20)
                || !validKey(map) || !Array.isArray(members) || !number(members.length, 1, 20) || !members.includes(id)
                || !members.every(name => typeof name === 'string' && /^[a-z0-9_]{3,16}$/.test(name)))
                throw failure(400, 'Некорректные данные лобби');
            if (e4mc && body.ranked && (!account.verified || mode === 'FREE'))
                throw failure(403, 'Хост не подтверждён или режим недоступен');
            if (e4mc && (typeof body.address !== 'string' || !/^[a-z0-9-]{1,63}\.e4mc\.link$/.test(body.address)))
                throw failure(400, 'Неверный адрес e4mc');
            let current = rooms.get(id + '.' + local);
            if (!current && [...rooms.values()].filter(row => row.owner === id).length >= 8)
                throw failure(429, 'Слишком много лобби');
            if (e4mc && !current && [...rooms.values()].some(r => r.owner === id))
                throw failure(409, 'Уже есть активное лобби');
            if (!current) current = { id: id + '.' + local, owner: id, code: secret(9), name: account.name };
            if (e4mc) {
                if (current.address !== body.address) current.grants = {};
                current.address = body.address;
                current.admitted = Array.isArray(body.admitted) ? body.admitted.filter(name => current.grants[name]) : [];
                for (const name of members) if (current.grants[name]) current.grants[name] = now + 90_000;
            }
            const reserved = [...matches.values()].find(m => m.room === current.id);
            if (reserved && (!account.verified || mode !== current.mode || compat !== current.compat || !body.ranked))
                cancel(reserved, true);
            if (status === 'LOBBY' || !current.participants || current.status === 'LOBBY') {
                current.participants = new Set(members);
                current.settled = null;
            }
            Object.assign(current, { public: visible === true, ranked: body.ranked === true, mode, map, version, compat, status, storage,
                capacity, members, watchable: watchable === true, expires: now + lease });
            rooms.set(current.id, current);
            const matchesHere = [...matches.values()].filter(m => m.room === current.id);
            const incoming = e4mc ? Object.keys(current.grants).map(player => ({ player, uuid: accountFor(player)?.uuid })) : [...pairs].filter(p => p.room === current.id && !p.host && !p.announced).map(p => {
                p.announced = true;
                return { ticket: p.hostToken, player: p.name, ...endpoint };
            });
            for (const p of pairs) if (p.room === current.id && members.includes(p.player)) p.admitted = true;
            return { code: current.code, incoming, blocked: current.public && blocked(current, now),
                disabledClasses: current.public ? [...classIds].filter(id => disabled('class', id, now)) : [],
                match: matchesHere.find(m => m.accepted.size === m.members.length)?.id,
                roster: matchesHere.find(m => m.accepted.size === m.members.length)?.members, verified: account.verified };
        }
        case 'close':
            if (room?.owner === id && (!e4mc || !body.address || room.address === body.address)) remove(room);
            return {};
        case 'admission': {
            if (!e4mc || !room?.grants?.[id]) throw failure(410, 'Комната закрыта или приглашение истекло');
            return { id: room.id, name: room.name, address: room.address, pending: !room.admitted.includes(id) };
        }
        case 'join': {
            const selected = body.code ? [...rooms.values()].find(r => !r.public && r.code === body.code) : room;
            if (!selected || !selected.public && selected.code !== body.code && !body.resume) throw failure(410, 'Лобби недоступно');
            if (!selected.public && body.resume && !selected.members.includes(id) && !selected.grants?.[id]) throw failure(403, 'Нужен код приглашения');
            if (body.compat !== selected.compat) throw failure(409, 'Версии модов различаются');
            if (!body.resume && selected.public && selected.status === 'LOBBY' && blocked(selected, now))
                throw failure(409, 'Карта или режим отключены');
            return join(selected, account, now);
        }
        case 'search':
            if (!modes.has(body.mode) || !validKey(body.compat) || body.ranked && body.mode === 'FREE') throw failure(400, 'Режим недоступен');
            if (maintenance()) return { waiting: true, maintenance: true };
            if (disabled('mode', body.mode, now)) throw failure(409, 'Режим отключён');
            if (e4mc && !body.ranked) {
                const previous = queue.get(id);
                if (previous?.ranked) throw failure(409, 'Отмените рейтинговый поиск');
                queue.set(id, { id, mode: body.mode, compat: body.compat, since: previous?.since ?? now, seen: now, ranked: false });
            }
            if (!body.ranked) {
                const current = [...rooms.values()].filter(row => row.public && !row.ranked && row.status === 'LOBBY' && !blocked(row, now)
                    && row.owner !== id && matching(row, body) && row.members.length < row.capacity)
                    .sort((a, b) => b.members.length - a.members.length).find(row =>
                        (e4mc ? Object.keys(row.grants).filter(name => !row.members.includes(name)).length
                            : [...pairs].filter(p => p.room === row.id && !p.admitted).length) + row.members.length < row.capacity);
                if (!current) return { waiting: true, since: queue.get(id)?.since };
                queue.delete(id);
                return { connect: join(current, account, now) };
            }
            if (!queue.get(id)?.ranked) queue.set(id, { id, since: now, seen: now, mode: body.mode, compat: body.compat, ranked: true });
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
                || blocked(room, now) || match.accepted.size !== match.members.length || !Array.isArray(body.roster)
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

    async function request(body, authorization, now = Date.now()) {
        expire(now);
        if (body?.op === 'auth_challenge') return login.start(body, now);
        if (body?.op === 'auth_finish') return login.finish(body, now);
        const token = (authorization || '').replace(/^Bearer /, '');
        let account = accounts().get(token);
        if (!account) {
            const session = login.authenticate(token, now);
            const known = session && accountFor(session.id);
            if (known?.uuid === session?.uuid) account = known;
        }
        if (!account) throw failure(401, 'Нет токена учётной записи');
        return dispatch(account, body, now);
    }
    return { request, expire, snapshot: () => ({ shop: store.snapshot(), scores }) };
}
