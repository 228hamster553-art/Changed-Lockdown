import { Miniflare, convertV4MiniflareOptions } from 'miniflare';
import { readFileSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { execFileSync } from 'node:child_process';
import assert from 'node:assert/strict';
import test from 'node:test';

test('D1 and SQLite Durable Object survive restart and authorize only verified players', async t => {
    const folder = mkdtempSync(join(tmpdir(), 'lockdown-worker-'));
    const config = JSON.parse(readFileSync('wrangler.jsonc', 'utf8'));
    execFileSync(process.execPath, ['node_modules/wrangler/bin/wrangler.js', 'deploy', '--dry-run', '--outdir', folder],
        { env: { ...process.env, WRANGLER_SEND_METRICS: 'false' }, stdio: 'pipe' });
    const accounts = { Host: config.vars.OWNER_UUID, Guest: '12345678-1000-4000-8000-012345678901' };
    const start = () => new Miniflare(convertV4MiniflareOptions({ resourcePersistencePath: join(folder, 'data'), workers: [{
        modules: true, scriptPath: join(folder, 'worker.js'), compatibilityDate: config.compatibility_date,
        compatibilityFlags: config.compatibility_flags, bindings: config.vars,
        d1Databases: ['DB'],
        durableObjects: { LOBBY: { className: 'Lobby', useSQLite: true } },
        outboundService: request => {
            const url = new URL(request.url);
            const name = url.searchParams.get('username');
            assert.equal(url.hostname, 'sessionserver.mojang.com');
            return Response.json({ name, id: accounts[name].replaceAll('-', '') });
        }
    }] }));
    let worker = start();
    t.after(async () => { await worker.dispose(); rmSync(folder, { recursive: true, force: true }); });
    const db = await worker.getD1Database('DB');
    await db.prepare(readFileSync('cloudflare/schema.sql', 'utf8')).run();
    await db.prepare('INSERT INTO lockdown VALUES (?,?,?)').bind('shop.profiles', 'host',
        JSON.stringify({ points: 2000, spent: 0, owned: [], history: [] })).run();
    const tokens = {};
    async function call(name, body, expected = 200) {
        const response = await worker.dispatchFetch('https://localhost/v2/online', {
            method: 'POST', headers: { authorization: 'Bearer ' + tokens[name] }, body: JSON.stringify(body)
        });
        const value = await response.json();
        assert.equal(response.status, expected, JSON.stringify(value));
        return value;
    }
    for (const [name, uuid] of Object.entries(accounts)) {
        const { challenge } = await call(name, { op: 'auth_challenge', name, uuid });
        tokens[name] = (await call(name, { op: 'auth_finish', challenge })).token;
    }
    await call('Guest', { op: 'admin_list', tab: 'players' }, 403);
    const purchase = { op: 'buy', item: 'class:medic', price: 1000 };
    await Promise.all([call('Host', purchase), call('Host', purchase)]);
    const host = { op: 'host', mode: 'STANDARD', version: '0.21.0', compat: 'test', local: 1,
        public: true, status: 'LOBBY', capacity: 6, members: ['host'] };
    await call('Host', host, 400);
    host.address = 'sample.e4mc.link';
    await call('Host', host);
    const found = await call('Guest', { op: 'search', mode: host.mode, compat: host.compat });
    assert.equal(found.connect.address, host.address);
    assert.equal(found.connect.pending, true);
    await worker.dispose();
    worker = start();
    const profile = await call('Host', { op: 'shop' });
    assert.equal(profile.balance, 1000);
    assert.deepEqual(profile.owned, ['class:medic']);
    assert.equal(profile.adminUuid, accounts.Host);
    assert.equal((await call('Host', host)).incoming[0].uuid, accounts.Guest);
    await call('Host', { ...host, admitted: ['guest'] });
    assert.equal((await call('Guest', { op: 'admission', room: 'host.1' })).pending, false);
    await call('Host', { op: 'close', room: 'host.1' });
    await call('Guest', { ...host, local: 2, ranked: true, members: ['guest'] }, 403);
    await call('Guest', { op: 'result', match: 'fake', outcomes: [] }, 403);
    await call('Host', { op: 'result', match: 'fake', outcomes: [] }, 403);
    assert.equal((await call('Guest', { op: 'catalog' })).rooms.length, 0);
    const action = { type: 'host', target: 'host', value: { enabled: true }, reason: 'host' };
    const preview = await call('Host', { op: 'admin_preview', action });
    await call('Host', { op: 'admin_commit', id: preview.id });
    await call('Host', { ...host, ranked: true });
    const search = { op: 'search', mode: host.mode, compat: host.compat, ranked: true };
    await call('Host', search);
    const { match } = await call('Guest', search);
    assert.ok(match);
    await call('Host', { op: 'accept', match });
    await call('Guest', { op: 'connect', match }, 409);
    await call('Guest', { op: 'accept', match });
    assert.equal((await call('Guest', { op: 'connect', match })).connect.address, host.address);
    await call('Host', { op: 'start', room: 'host.1', match, roster: ['host', 'guest'] });
    const result = { op: 'result', match, outcomes: [
        { id: 'host', hunter: true, won: true }, { id: 'guest', hunter: false, won: false }
    ] };
    await call('Host', result);
    await call('Host', result);
    assert.equal((await call('Guest', { op: 'catalog' })).rating, 984);
});
