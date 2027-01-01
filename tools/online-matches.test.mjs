import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { mkdtemp, writeFile } from 'node:fs/promises';
import { createConnection, createServer } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { once } from 'node:events';
import { setTimeout as delay } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';
import test from 'node:test';

async function port() {
    const socket = createServer().listen(0, '127.0.0.1');
    await once(socket, 'listening');
    const value = socket.address().port;
    await new Promise(resolve => socket.close(resolve));
    return value;
}

function openRelay(relayPort, token) {
    const socket = createConnection(relayPort, '127.0.0.1', () => socket.write(token + '\n'));
    socket.setTimeout(5000, () => socket.destroy(new Error('relay timeout')));
    const ready = once(socket, 'data').then(([data]) => assert.equal(data.toString(), 'OK\n'));
    return { socket, ready };
}

test('relay, invitation, expanding rating search and authoritative results', { timeout: 20000 }, async t => {
    const dir = await mkdtemp(join(tmpdir(), 'lockdown-online-'));
    const apiPort = await port(), relayPort = await port();
    const setup = join(dir, 'config.json'), state = join(dir, 'rating.json');
    const names = ['Host', 'Guest', 'Other'];
    const tokens = names.map(name => name.repeat(12));
    const config = { state, relay: { port: relayPort }, players: names.map((name, i) =>
        ({ name, token: tokens[i], verified: i === 0 })),
    range: { initial: 1, everySeconds: 1, step: 200, maximum: 200 } };
    await writeFile(setup, JSON.stringify(config));
    await writeFile(state, JSON.stringify({ players: { guest: { rating: 1150, change: 0 } }, completed: {} }));
    const child = spawn(process.execPath, [fileURLToPath(new URL('server-directory.mjs', import.meta.url))],
        { env: { ...process.env, LOCKDOWN_REGISTRY: '', LOCKDOWN_ONLINE: setup, PORT: String(apiPort) }, stdio: 'inherit' });
    t.after(() => child.kill());
    const request = async (who, body) => fetch('http://127.0.0.1:' + apiPort + '/v2/online', {
        method: 'POST', headers: { authorization: 'Bearer ' + tokens[who], 'content-type': 'application/json' },
        body: JSON.stringify(body),
    });
    const ok = async (who, body) => {
        const response = await request(who, body);
        const data = await response.json();
        assert.equal(response.status, 200, JSON.stringify(data));
        return data;
    };
    for (let tries = 0; ; tries++) {
        try { await ok(0, { op: 'catalog' }); break; }
        catch (error) { if (tries === 30) throw error; await delay(50); }
    }
    const heartbeat = { op: 'host', local: 1, public: false, ranked: false, mode: 'STANDARD',
        compat: 'test', version: 'test', status: 'LOBBY', capacity: 6, members: ['host'], watchable: true };
    const { code } = await ok(0, heartbeat);
    const shop = await ok(0, { op: 'shop' });
    assert.equal(shop.music.length, 13);
    assert.equal((await request(0, { op: 'buy', item: 'music:friday' })).status, 409);
    assert.equal((await ok(1, { op: 'catalog' })).rooms.length, 0);
    const first = await ok(1, { op: 'join', code, compat: 'test' });
    const control = await ok(0, heartbeat);
    const guest = openRelay(relayPort, first.ticket);
    const host = openRelay(relayPort, control.incoming[0].ticket);
    await Promise.all([guest.ready, host.ready]);
    host.socket.write('game traffic');
    assert.equal((await once(guest.socket, 'data'))[0].toString(), 'game traffic');
    guest.socket.destroy();
    await once(host.socket, 'close');
    await ok(0, { ...heartbeat, status: 'RUNNING', members: ['host', 'guest'] });
    const settlement = { op: 'settle', room: first.id, receipt: 'ab84aadd-1388-4193-88dc-2787f1316f35',
        rows: ['host', 'guest'].map((id, i) => ({ id, hunter: i === 0, won: i === 0,
            points: 200, kills: i === 0 ? 1 : 0, tasks: 0, died: i !== 0 })) };
    assert.equal((await request(1, settlement)).status, 403);
    await ok(0, settlement);
    await ok(0, settlement);
    const purchase = { op: 'buy', item: 'music:friday' };
    await ok(0, purchase);
    const owned = await ok(0, purchase);
    assert.equal(owned.points, 200);
    assert.equal(owned.spent, 150);
    assert.deepEqual(owned.owned, ['music:friday']);
    assert.equal(owned.history.length, 1);
    assert.equal((await ok(1, { op: 'shop' })).owned.length, 0);
    const again = await ok(1, { op: 'join', room: first.id, resume: true, compat: 'test' });
    assert.notEqual(again.ticket, first.ticket);
    await ok(0, { op: 'close', room: first.id });
    assert.equal((await request(1, { op: 'join', room: first.id, resume: true, compat: 'test' })).status, 410);

    await ok(0, { ...heartbeat, public: true, ranked: true });
    const search = { op: 'search', ranked: true, mode: 'STANDARD', compat: 'test' };
    await ok(0, search);
    const elapsed = await ok(1, search);
    assert.equal(elapsed.match, undefined);
    await delay(1100);
    const found = await ok(1, { op: 'status' });
    assert.ok(found.match);
    assert.equal(found.since, elapsed.since);
    assert.equal((await ok(1, { op: 'accept', match: found.match })).ready, false);
    await ok(0, { op: 'cancel' });
    const returned = await ok(1, { op: 'status' });
    assert.equal(returned.since, elapsed.since);
    assert.equal(returned.match, undefined);
    await ok(0, search);
    await delay(1100);
    const retry = await ok(1, { op: 'status' });
    assert.ok(retry.match && retry.match !== found.match);
    await ok(1, { op: 'accept', match: retry.match });
    assert.equal((await ok(0, { op: 'accept', match: retry.match })).ready, true);
    const assigned = await ok(0, { ...heartbeat, public: true, ranked: true });
    assert.equal(assigned.match, retry.match);
    await ok(0, { op: 'start', room: 'host.1', match: retry.match, roster: ['host', 'guest'] });
    const outcome = { op: 'result', match: retry.match,
        outcomes: [{ id: 'host', hunter: true, won: true }, { id: 'guest', hunter: false, won: false }] };
    assert.equal((await request(2, outcome)).status, 403);
    config.players[0].verified = false;
    await writeFile(setup, JSON.stringify(config));
    assert.equal((await request(0, outcome)).status, 403);
    config.players[0].verified = true;
    await writeFile(setup, JSON.stringify(config));
    await ok(0, outcome);
    const score = await ok(0, { op: 'catalog' });
    assert.ok(score.rating > 1000);
    await ok(0, outcome);
    assert.equal((await ok(0, { op: 'catalog' })).rating, score.rating);
});
