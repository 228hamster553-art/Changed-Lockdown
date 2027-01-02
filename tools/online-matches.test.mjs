import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { request as httpRequest } from 'node:http';
import { WebSocket, createWebSocketStream } from 'ws';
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
    const ownerUuid = '08d1e2d8-d269-4f6e-b156-38f995879ca4';
    const playerUuids = [randomUUID(), randomUUID(), ownerUuid];
    const config = { state, ownerUuid, relay: { port: relayPort }, players: names.map((name, i) =>
        ({ name, token: tokens[i], verified: i === 0, uuid: playerUuids[i] })),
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
    for (const id of [12, 13]) {
        assert.equal(shop.offers['skin:' + id], undefined);
        assert.equal((await request(0, { op: 'buy', item: 'skin:' + id })).status, 400);
    }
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
    const list = { op: 'admin_list', tab: 'players', query: 'guest' };
    assert.equal((await request(0, { ...list, uuid: ownerUuid })).status, 403);
    assert.equal((await request(1, list)).status, 403);
    assert.equal((await ok(2, list)).entries[0].balance, 200);
    assert.equal((await ok(2, { op: 'shop' })).adminUuid, ownerUuid);
    assert.equal((await ok(0, { op: 'shop' })).adminUuid, null);

    const change = async (type, target, value) => {
        const plan = await ok(2, { op: 'admin_preview', action: { type, target, value, reason: 'integration test' } });
        const commit = { op: 'admin_commit', id: plan.id };
        assert.equal((await request(0, commit)).status, 403);
        assert.equal((await request(1, commit)).status, 403);
        await ok(2, commit);
        await ok(2, commit);
        return plan;
    };
    const credit = await change('balance', 'guest', { points: 400 });
    assert.match(credit.details[0], /200 → 600/);
    assert.equal((await ok(1, { op: 'shop' })).balance, 600);
    await change('undo', credit.id, {});
    assert.equal((await ok(1, { op: 'shop' })).balance, 200);

    const hidden = await change('catalog', 'music:friday', { price: 180, hidden: true });
    assert.ok((await ok(0, { op: 'shop' })).music.find(song => song.id === 'friday'));
    assert.equal((await request(1, { op: 'buy', item: 'music:friday' })).status, 409);
    await change('undo', hidden.id, {});
    assert.equal((await request(1, { op: 'buy', item: 'music:friday', price: '151' })).status, 409);
    await ok(1, { op: 'buy', item: 'music:friday', price: '150' });
    assert.equal((await ok(1, { op: 'shop' })).balance, 50);

    await change('gift', 'launch', { player: '*', until: Date.now() + 60_000, points: 12, title: 'Launch' });
    await ok(1, { op: 'claim', id: 'launch' });
    assert.equal((await ok(1, { op: 'claim', id: 'launch' })).balance, 62);

    const correction = await change('void', retry.match, {});
    assert.ok(correction.details.some(line => line.includes('host') && line.includes('→')));
    assert.equal((await ok(0, { op: 'catalog' })).rating, 1000);
    await change('undo', correction.id, {});
    assert.equal((await ok(0, { op: 'catalog' })).rating, score.rating);
    const session = '9f063d9b-0f38-47fc-9e2d-72b5c8827811';
    const { proof } = await ok(2, { op: 'shop_ticket', session });
    assert.equal((await request(2, {op: 'shop_ticket', session, player: session})).status, 403);
    assert.equal((await request(0, {op: 'shop_redeem', proof, session, player: ownerUuid, name:'Guest'})).status, 403);
    const redeem = { op: 'shop_redeem', session, proof, player: ownerUuid };
    assert.equal((await request(0, { ...redeem, player: session })).status, 403);
    assert.equal((await request(0, { ...redeem, session: ownerUuid })).status, 403);
    assert.equal((await ok(0, redeem)).points, 0);
    assert.equal((await request(0, redeem)).status, 403);
    const freeRoom = { ...heartbeat, local: 2, mode: 'FREE', public: true, map: 'b01' };
    await ok(0, freeRoom);
    await ok(1, { op: 'join', room: 'host.2', compat: 'test' });
    const inAnotherLobby = await ok(1, { op: 'shop' });
    assert.ok(inAnotherLobby.owned.includes('music:friday'));
    await ok(0, { ...freeRoom, status: 'RUNNING', members: ['host', 'guest'] });
    await ok(0, { ...settlement, room: 'host.2', receipt: 'ab84aadd-1388-4193-88dc-2787f1316f36',
        rows: settlement.rows.map(row => ({ ...row, events: ['kill'] })) });
    const afterFree = await ok(1, { op: 'shop' });
    assert.equal(afterFree.balance, 62);
    assert.deepEqual(afterFree.counters, inAnotherLobby.counters);
    await ok(0, { op: 'close', room: 'host.2' });
    await change('disable', 'FREE', { kind: 'mode', until: Date.now() + 60_000 });
    assert.equal((await ok(0, freeRoom)).blocked, true);
    assert.equal((await request(1, { op: 'join', room: 'host.2', compat: 'test' })).status, 409);

    const world = randomUUID();
    const localRows = await Promise.all(settlement.rows.map(async (row, player) => {
        const session = randomUUID();
        const { proof } = await ok(player, { op: 'shop_ticket', session });
        await ok(0, { op: 'shop_redeem', session, proof, player: playerUuids[player], world });
        return { ...row, session };
    }));
    const local = { op: 'profile_round', world, round: { receipt: randomUUID(), mode: 'STANDARD', map: 'b01', rows: localRows } };
    assert.equal((await request(1, local)).status, 403);
    assert.equal((await request(0, { ...local, world: randomUUID() })).status, 403);
    assert.equal((await request(0, { ...local, round: { ...local.round,
        rows: [localRows[0], { ...localRows[1], session: localRows[0].session }] } })).status, 403);
    await ok(0, local);
    await ok(0, local);
    const settledLocal = await ok(1, { op: 'shop' });
    assert.equal(settledLocal.balance, 262);
    assert.equal(settledLocal.rounds, afterFree.rounds + 1);
    assert.ok(settledLocal.owned.includes('music:friday'));
    assert.equal((await ok(0, { op: 'catalog' })).rating, score.rating);
    await change('maintenance', 'service', { enabled: true });
    assert.equal((await ok(1, search)).maintenance, true);

});

test('WebSocket relay keeps serving plain HTTP requests with an h2c upgrade header', { timeout: 10000 }, async t => {
    const dir = await mkdtemp(join(tmpdir(), 'lockdown-websocket-'));
    const apiPort = await port();
    const setup = join(dir, 'config.json');
    const address = 'http://127.0.0.1:' + apiPort;
    const tokens = ['host'.repeat(12), 'guest'.repeat(12)];
    await writeFile(setup, JSON.stringify({
        state: join(dir, 'rating.json'),
        players: [{ name: 'Host', token: tokens[0] }, { name: 'Guest', token: tokens[1] }],
        relay: { websocket: true },
    }));
    const child = spawn(process.execPath, [fileURLToPath(new URL('server-directory.mjs', import.meta.url))],
        { env: { ...process.env, LOCKDOWN_REGISTRY: '', LOCKDOWN_ONLINE: setup, PORT: String(apiPort) }, stdio: 'inherit' });
    t.after(() => child.kill());
    const post = async (player, body) => {
        const response = await fetch(address + '/v2/online', {
            method: 'POST', headers: { authorization: 'Bearer ' + tokens[player], 'content-type': 'application/json' },
            body: JSON.stringify(body),
        });
        assert.equal(response.status, 200);
        return response.json();
    };
    for (let tries = 0; ; tries++) {
        try { await post(0, { op: 'catalog' }); break; }
        catch (error) { if (tries === 30) throw error; await delay(50); }
    }

    const result = await new Promise((resolve, reject) => {
        const body = JSON.stringify({ op: 'search', mode: 'STANDARD', ranked: false, compat: 'test' });
        const req = httpRequest(address + '/v2/online', { method: 'POST', headers: {
            authorization: 'Bearer ' + tokens[1],
            'content-type': 'application/json',
            'content-length': Buffer.byteLength(body),
            connection: 'Upgrade, HTTP2-Settings',
            upgrade: 'h2c',
            'http2-settings': 'AAMAAABk',
        }}, async res => {
            try {
                let text = '';
                for await (const chunk of res) text += chunk;
                resolve([res.statusCode, JSON.parse(text)]);
            } catch (error) { reject(error); }
        });
        req.once('error', reject);
        req.end(body);
    });
    assert.deepEqual(result, [200, { waiting: true }]);

    const heartbeat = { op: 'host', local: 1, public: false, ranked: false, mode: 'STANDARD',
        compat: 'test', version: 'test', status: 'LOBBY', capacity: 6, members: ['host'], watchable: true };
    const { code } = await post(0, heartbeat);
    const guest = await post(1, { op: 'join', code, compat: 'test' });
    const host = (await post(0, heartbeat)).incoming[0];
    const open = ticket => {
        const client = new WebSocket('ws://127.0.0.1:' + apiPort + '/v2/relay');
        t.after(() => client.terminate());
        const stream = createWebSocketStream(client);
        stream.write(ticket + '\n');
        return { stream, ready: once(stream, 'data') };
    };
    const a = open(host.ticket);
    const b = open(guest.ticket);
    for (const [packet] of await Promise.all([a.ready, b.ready])) assert.equal(packet.toString(), 'OK\n');
    const message = once(b.stream, 'data');
    a.stream.write('game traffic');
    assert.equal((await message)[0].toString(), 'game traffic');
});
