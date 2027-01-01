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
[350, 500, 400, 600, 300, 550, 300, 500, 400, 700, 300, 500, 350, 650]
    .forEach((price, id) => prices.set('skin:' + id, price));

export function shop(file, failure) {
    let store = { profiles: {}, receipts: {} };
    try { store = JSON.parse(readFileSync(file, 'utf8')); }
    catch (error) { if (error.code !== 'ENOENT') throw error; }

    function save(next) {
        writeFileSync(file + '.tmp', JSON.stringify(next), { mode: 0o600 });
        renameSync(file + '.tmp', file);
        store = next;
    }

    function profile(state, id) {
        return state.profiles[id] ??= { points: 0, spent: 0, owned: [], history: [] };
    }

    function purchase(account, item) {
        const price = prices.get(item);
        if (!price) throw failure(400, 'Неизвестный товар');
        const next = structuredClone(store);
        const player = profile(next, account.id);
        if (player.owned.includes(item)) return;
        if (player.points - player.spent < price) throw failure(409, 'Недостаточно очков');
        player.owned.push(item);
        player.spent += price;
        save(next);
    }

    function settle(room, receipt, rows, now) {
        if (!/^[0-9a-f-]{36}$/.test(receipt) || !Array.isArray(rows) || rows.length < 2 || rows.length > 20
                || new Set(rows.map(row => row.id)).size !== rows.length || rows.some(row =>
                    !room.participants.has(row.id) || !Number.isSafeInteger(row.points) || row.points < 0 || row.points > 10000
                    || !Number.isInteger(row.kills) || row.kills < 0 || row.kills > 100
                    || !Number.isInteger(row.tasks) || row.tasks < 0 || row.tasks > 1000
                    || ['hunter', 'won', 'died'].some(key => typeof row[key] !== 'boolean')))
            throw failure(400, 'Некорректная сводка');
        if (Object.hasOwn(store.receipts, receipt)) return;
        const next = structuredClone(store);
        for (const row of rows) {
            const player = profile(next, row.id);
            const points = room.mode === 'FREE' ? 0 : row.points;
            player.points += points;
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
        save(next);
    }

    return { purchase, settle, read: account => ({ ...profile(store, account.id), music }) };
}
