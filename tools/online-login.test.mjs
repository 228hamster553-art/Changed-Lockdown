import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import test from 'node:test';
import { minecraftLogin } from './online-login.mjs';

test('Minecraft login binds a one-use challenge to the verified UUID', async () => {
    const uuid = randomUUID();
    let state = { minecraftAccounts: {}, minecraftSessions: {} };
    const store = { snapshot: () => state, save: next => { state = next; } };
    let allowed = true;
    let result = null;
    const configured = [{ id: 'existing', name: 'Existing', uuid: randomUUID(), verified: true }];
    const login = minecraftLogin(store, {
        enabled: () => allowed,
        configured: () => configured,
        failure: (status, error) => Object.assign(new Error(error), { status }),
        verify: async () => result,
    });
    let time = Date.now();
    const start = () => login.start({ name: 'NewPlayer', uuid }, time);
    allowed = false;
    assert.throws(start, { status: 403 });
    allowed = true;
    const first = start();
    assert.throws(start, { status: 429 });
    assert.equal(login.authenticate('a'.repeat(43), time), null);

    result = { name: 'NewPlayer', id: randomUUID().replaceAll('-', '') };
    await assert.rejects(login.finish(first, time), { status: 403 });
    result = { name: 'NewPlayer', id: uuid.replaceAll('-', '') };
    await assert.rejects(login.finish(first, time), { status: 403 });

    time += 3000;
    const second = start();
    const loginResult = await login.finish(second, time);
    assert.equal(login.authenticate(loginResult.token, time).uuid, uuid);
    assert.equal(login.authenticate(loginResult.token, time).id, 'newplayer');
    assert.ok(!JSON.stringify(state).includes(loginResult.token));
    assert.equal(login.authenticate(loginResult.token, loginResult.expires), null);
    await assert.rejects(login.finish(second, time), { status: 403 });

    time += 3000;
    const collision = login.start({ name: 'Existing', uuid }, time);
    result = { name: 'Existing', id: uuid.replaceAll('-', '') };
    await assert.rejects(login.finish(collision, time), { status: 409 });

    time += 3000;
    const stale = start();
    await assert.rejects(login.finish(stale, time + 60_001), { status: 403 });
});