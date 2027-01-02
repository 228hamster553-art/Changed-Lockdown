import { readFileSync, renameSync, writeFileSync } from 'node:fs';

const music = JSON.parse(readFileSync(new URL('./music.json', import.meta.url), 'utf8'));
const prices = new Map(music.map(track => ['music:' + track.id, track.price]));
const extras = {
    frame_steel: 100, frame_signal: 225, emblem_iris: 150, emblem_wave: 250,
    bg_terminal: 150, bg_shift: 300, room_night: 250, room_quarantine: 350,
    death_rebound: 250, death_lines: 400, win_diagonal: 350, win_lines: 500,
    frame_pass: 100, frame_glass: 150, frame_hazard: 150, frame_frost: 200,
    frame_crack: 250, frame_power: 300, bg_corridor: 100, bg_cryo: 150,
    bg_cargo: 150, bg_water: 200, bg_chamber: 250, bg_last: 300,
    emblem_keys: 100, emblem_battery: 100, emblem_drop: 150, emblem_vent: 150,
    emblem_eye: 200, emblem_paw: 250, seal_duty: 100, seal_access: 100,
    seal_guard: 150, seal_sample: 150, seal_signal: 200, seal_alive: 250,
    room_shift: 200, room_freight: 250, room_medical: 250, room_lower: 300,
    room_radio: 350, room_blind: 450, pose_lab_assistant: 150, pose_guard: 250,
    pose_medic: 200, pose_melody: 250, pose_cursed: 300, pose_engineer: 200,
    pose_trapper: 250, pose_conduit: 200, pose_luminar: 300, pose_ghost: 350,
    pose_possessed: 350, pose_hopper: 150, pose_mimic: 300,
};
for (const [id, price] of Object.entries(extras)) prices.set('extra:' + id, price);
const classes = { guard: 750, conduit: 1250, medic: 1000, melody: 1250, cursed: 500, engineer: 1500,
    ghost: 1500, trapper: 750, luminar: 1000, possessed: 1500 };
for (const [id, price] of Object.entries(classes)) prices.set('class:' + id, price);
[350, 500, 400, 600, 300, 550, 300, 500, 400, 700, 300, 500]
    .forEach((price, id) => prices.set('skin:' + id, price));
const conditions = new Map();
for (const [id, price, event, goal] of [
    ["trophy_0",100,"thin",1],
    ["trophy_1",150,"perfect_gen",5],
    ["trophy_2",150,"dry_panel",5],
    ["trophy_3",150,"doors",3],
    ["trophy_4",200,"last_second",1],
    ["trophy_5",300,"last_survivor",5],
    ["trophy_6",100,"lab_card",5],
    ["trophy_7",150,"heal",10],
    ["trophy_8",200,"rhythm",5],
    ["trophy_9",150,"disarm",15],
    ["trophy_10",250,"knockout",5],
    ["trophy_11",250,"chance_escape",1],
    ["trophy_12",150,"first_kill",10],
    ["trophy_13",150,"vent_hit",5],
    ["trophy_14",150,"task_cables",10],
    ["trophy_15",250,"clean_win",5],
    ["trophy_16",200,"grab_two",1],
    ["trophy_17",300,"hunter_wins",6],
    ["trophy_18",150,"blackout_hit",10],
    ["trophy_19",150,"trap_hit",5],
    ["trophy_20",200,"light_hit",5],
    ["trophy_21",200,"hop_hit",10],
    ["trophy_22",250,"circuit_pull",5],
    ["trophy_23",250,"rewind_hit",5],
]) {
    prices.set('extra:' + id, price);
    conditions.set('extra:' + id, { event, goal });
}
for (const id of ['seal_evac', 'seal_shift']) prices.set('extra:' + id, 0);

export function shop(file, failure) {
    let store = { profiles: {}, receipts: {} };
    try { store = JSON.parse(readFileSync(file, 'utf8')); }
    catch (error) { if (error.code !== 'ENOENT') throw error; }
    for (const key of ['catalog', 'verified', 'disabled', 'gifts', 'events', 'news', 'voided', 'audit', 'rounds', 'profileSessions', 'minecraftAccounts', 'minecraftSessions'])
        store[key] ??= {};

    function save(next) {
        writeFileSync(file + '.tmp', JSON.stringify(next), { mode: 0o600 });
        renameSync(file + '.tmp', file);
        store = next;
    }

    function profile(state, id) {
        if (!Object.hasOwn(state.profiles, id)) state.profiles[id] = { points: 0, spent: 0, owned: [], history: [] };
        const row = state.profiles[id];
        row.adjustment ??= 0;
        row.selected ??= {};
        row.claimed ??= {};
        row.counters ??= {};
        return row;
    }

    function offer(item, now) {
        const base = prices.get(item);
        const rule = Object.hasOwn(store.catalog, item) ? store.catalog[item] : {};
        const price = rule.price ?? base ?? 0;
        return { price: rule.discount && rule.from <= now && now < rule.until ? Math.max(1, Math.ceil(price * (100 - rule.discount) / 100)) : price, hidden: rule.hidden === true };
    }

    function balance(player) { return player.points + player.adjustment - player.spent; }

    function purchase(account, item, now, expected) {
        const { price, hidden } = offer(item, now);
        if (!prices.has(item)) throw failure(400, 'Неизвестный товар');
        const next = structuredClone(store);
        const player = profile(next, account.id);
        if (player.owned.includes(item)) return;
        if (expected != null && (!/^\d+$/.test(expected) || Number(expected) !== price))
            throw failure(409, 'Цена изменилась. Обновите каталог');
        if (hidden || price === 0) throw failure(409, 'Товар скрыт');
        const condition = conditions.get(item);
        if (condition && (player.counters[condition.event] || 0) < condition.goal)
            throw failure(409, 'Условие трофея не выполнено');
        if (balance(player) < price) throw failure(409, 'Недостаточно очков');
        player.owned.push(item);
        player.spent += price;
        save(next);
    }

    function equip(account, slot, item) {
        if (typeof slot !== 'string' || !/^(?:skin:[a-z_]+|FRAME|BACKGROUND|EMBLEM|SEAL|TITLE|ROOM|DEATH|WIN|POSE:[a-z_]+)$/.test(slot))
            throw failure(400, 'Неизвестный слот');
        const next = structuredClone(store);
        const player = profile(next, account.id);
        if (item) {
            if (!player.owned.includes(item)) throw failure(403, 'Предмет не куплен');
            const skin = /^skin:(\d+)$/.exec(item);
            const roles = ['trapper','conduit','luminar','ghost','possessed','hopper'];
            const name = item.slice(6);
            const category = name.split('_', 1)[0].toUpperCase();
            const allowed = skin ? slot === 'skin:' + roles[Math.floor(Number(skin[1]) / 2)]
                : item.startsWith('extra:') && (category === 'TROPHY' ? ['TITLE','EMBLEM'].includes(slot)
                    : category === 'POSE' ? slot === 'POSE:' + name.slice(5)
                    : slot === (category === 'BG' ? 'BACKGROUND' : category));
            if (!allowed) throw failure(400, 'Предмет не подходит для слота');
        }
        player.selected[slot] = item || '';
        save(next);
    }

    function claim(account, id, now) {
        if (!Object.hasOwn(store.gifts, id)) throw failure(404, 'Подарок не найден');
        const gift = store.gifts[id];
        const next = structuredClone(store);
        const player = profile(next, account.id);
        if (Object.hasOwn(player.claimed, id)) return;
        if (gift.until <= now || gift.player !== '*' && gift.player !== account.id)
            throw failure(403, 'Подарок недоступен');
        player.claimed[id] = true;
        player.points += gift.points;
        if (gift.item && !player.owned.includes(gift.item)) player.owned.push(gift.item);
        save(next);
    }

    function rememberSession(account, world, session, player, now) {
        const next = structuredClone(store);
        for (const [key, row] of Object.entries(next.profileSessions)) {
            if (row.until <= now) delete next.profileSessions[key];
        }
        next.profileSessions[session] = { host: account.id, world, player, until: now + 30 * 24 * 60 * 60 * 1000 };
        save(next);
    }

    function settleProfileRound(account, world, round, now) {
        const { receipt, mode, map, rows } = round;
        const prior = Object.hasOwn(store.receipts, receipt) ? store.receipts[receipt] : null;
        if (prior === account.id) return;
        if (prior || !Array.isArray(rows) || rows.length < 2 || rows.length > 20)
            throw failure(400, 'Некорректный состав');
        if (rows.some(row => {
            const grant = row && Object.hasOwn(store.profileSessions, row.session)
                ? store.profileSessions[row.session] : null;
            return !grant || grant.until <= now || grant.host !== account.id || grant.world !== world || grant.player !== row.id;
        })) throw failure(403, 'Участники не подтвердили модовые профили в этом мире');
        const results = rows.map(({ session, ...result }) => result);
        settle({ owner: account.id, map, mode, participants: new Set(results.map(row => row.id)) }, receipt, results, now);
    }

    function settle(room, receipt, rows, now) {
        if (!/^[0-9a-f-]{36}$/.test(receipt) || !Array.isArray(rows) || rows.length < 2 || rows.length > 20
                || new Set(rows.map(row => row.id)).size !== rows.length || rows.some(row =>
                    !room.participants.has(row.id) || !Number.isSafeInteger(row.points) || row.points < 0 || row.points > 10000
                    || !Number.isInteger(row.kills) || row.kills < 0 || row.kills > 100
                    || !Number.isInteger(row.tasks) || row.tasks < 0 || row.tasks > 1000
                    || row.events != null && (!Array.isArray(row.events) || row.events.length > 80
                        || row.events.some(key => typeof key !== 'string' || !/^[a-z0-9_:.-]{1,70}$/.test(key)))
                    || ['hunter', 'won', 'died'].some(key => typeof row[key] !== 'boolean')))
            throw failure(400, 'Некорректная сводка');
        if (Object.hasOwn(store.receipts, receipt)) return;
        const next = structuredClone(store);
        for (const row of rows) {
            const player = profile(next, row.id);
            const points = room.mode === 'FREE' ? 0 : row.points;
            player.points += points;
            if (room.mode !== 'FREE') {
                for (const event of row.events || []) {
                    if (event.startsWith('doors:') || event.startsWith('hunter_wins:')) {
                        if (!Object.hasOwn(player.counters, event)) {
                            player.counters[event] = 1;
                            const key = event.split(':', 1)[0];
                            player.counters[key] = (player.counters[key] || 0) + 1;
                        }
                    } else if (event !== '__proto__' && event !== 'constructor') {
                        player.counters[event] = (player.counters[event] || 0) + 1;
                    }
                }
                for (const [id, event] of Object.entries(next.events)) {
                    if (event.from > now || now >= event.until || (event.mode && event.mode !== room.mode)) continue;
                    const count = event.event === 'match' ? 1 : (row.events || []).filter(key => key === event.event).length;
                    const key = 'operation:' + id;
                    const before = player.counters[key] || 0;
                    player.counters[key] = before + count;
                    if (before < event.goal && player.counters[key] >= event.goal) player.points += event.points;
                }
            }
            player.history.unshift({ ...row, points, mode: room.mode, date: now });
            player.history.length = Math.min(50, player.history.length);
            player.rounds = (player.rounds || 0) + 1;
            if (row.won) {
                const key = row.hunter ? 'hunterWins' : 'survivorWins';
                player[key] = (player[key] || 0) + 1;
            }
            player.kills = (player.kills || 0) + row.kills;
            player.deaths = (player.deaths || 0) + Number(row.died);
            player.tasks = (player.tasks || 0) + row.tasks;
        }
        next.receipts[receipt] = room.owner;
        next.rounds[receipt] = { date: now, mode: room.mode, map: room.map, host: room.owner, rows };
        save(next);
    }

    function read(account, now) {
        const player = profile(store, account.id);
        return { ...player, balance: balance(player), offers: Object.fromEntries([...prices.keys()].map(id => [id, offer(id, now)])),
            music: music.filter(row => !offer('music:' + row.id, now).hidden || player.owned.includes('music:' + row.id))
                .map(row => ({ ...row, price: offer('music:' + row.id, now).price })),
            gifts: Object.entries(store.gifts).filter(([id, row]) => row.until > now &&
                (row.player === '*' || row.player === account.id) && !Object.hasOwn(player.claimed, id))
                .map(([id, row]) => ({ id, ...row })),
            events: Object.entries(store.events).filter(([, row]) => row.from <= now && now < row.until)
                .map(([id, row]) => ({ id, ...row, progress: player.counters['operation:' + id] || 0 })) };
    }

    return { purchase, settle, settleProfileRound, rememberSession, read, equip, claim, balance, profile, offer, prices, snapshot: () => store, save };
}
