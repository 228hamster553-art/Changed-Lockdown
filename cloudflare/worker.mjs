import { DurableObject } from 'cloudflare:workers';
import { service } from '../tools/online-service.mjs';
import { persist, restore, rows } from './storage.mjs';

export default {
    async fetch(request, env) {
        const path = new URL(request.url).pathname;
        if (path === '/health' && request.method === 'GET') {
            await env.DB.prepare('SELECT 1 FROM lockdown LIMIT 1').first();
            return Response.json({ service: 'lockdown', transport: 'e4mc' });
        }
        if (path !== '/v2/online' || request.method !== 'POST') return new Response(null, { status: 404 });
        return env.LOBBY.getByName('global').fetch(request);
    }
};

const keys = ['rooms', 'matches', 'queue', 'shopTickets', 'challenges', 'names', 'previews'];
const encode = value => JSON.stringify(value, (_, entry) => entry instanceof Set ? { membersOfSet: [...entry] } : entry);
const decode = value => JSON.parse(value, (_, entry) => Array.isArray(entry?.membersOfSet) ? new Set(entry.membersOfSet) : entry);

export class Lobby extends DurableObject {
    constructor(ctx, env) {
        super(ctx, env);
        this.tail = Promise.resolve();
        this.sql = ctx.storage.sql;
        this.sql.exec('CREATE TABLE IF NOT EXISTS live (name TEXT PRIMARY KEY, data TEXT NOT NULL)');
    }

    async load() {
        const state = await restore(this.env.DB);
        const live = Object.fromEntries(keys.map(key => [key, new Map()]));
        this.saved = new Map();
        for (const { name, data } of this.sql.exec('SELECT name, data FROM live')) {
            this.saved.set(name, data);
            const split = name.indexOf('/');
            live[name.slice(0, split)].set(name.slice(split + 1), decode(data));
        }
        this.live = live;
        this.persisted = rows(state);
        this.dirty = false;
        const mark = () => { this.dirty = true; };
        this.api = service(() => ({
            players: [], minecraftLogin: true, ownerUuid: this.env.OWNER_UUID,
            range: JSON.parse(this.env.RANKED_RANGE)
        }), { ...state, saveShop: mark, saveScores: mark }, { e4mc: true }, live);
    }

    saveLive() {
        const next = new Map();
        for (const key of keys) {
            for (const [id, value] of this.live[key]) next.set(key + '/' + id, encode(value));
        }
        this.ctx.storage.transactionSync(() => {
            for (const [name, data] of next) {
                if (this.saved.get(name) !== data)
                    this.sql.exec('INSERT OR REPLACE INTO live(name,data) VALUES(?,?)', name, data);
            }
            for (const name of this.saved.keys()) {
                if (!next.has(name)) this.sql.exec('DELETE FROM live WHERE name=?', name);
            }
        });
        this.saved = next;
    }

    async fetch(request) {
        let body;
        try {
            if (Number(request.headers.get('content-length')) > 65536) return new Response(null, { status: 413 });
            const bytes = await request.arrayBuffer();
            if (bytes.byteLength > 65536) return new Response(null, { status: 413 });
            body = JSON.parse(new TextDecoder().decode(bytes));
            if (!body || typeof body.op !== 'string') throw new SyntaxError();
        } catch {
            return Response.json({ error: 'Неверный запрос' }, { status: 400 });
        }
        // Serialize mutations across awaits, including Minecraft verification and D1 commits.
        const task = this.tail.then(() => this.run(body, request.headers.get('authorization')));
        this.tail = task.catch(() => {});
        return task;
    }

    async run(body, authorization) {
        try {
            if (!this.api) await this.load();
            let response;
            try {
                response = Response.json(await this.api.request(body, authorization));
            } catch (error) {
                if (!error.status) throw error;
                response = Response.json({ error: error.message }, { status: error.status });
            }
            if (this.dirty) {
                const next = rows(this.api.snapshot());
                await persist(this.env.DB, this.persisted, next);
                this.persisted = next;
                this.dirty = false;
            }
            this.saveLive();
            return response;
        } catch (error) {
            this.api = null;
            console.error('Lockdown storage or request error', error.name);
            return Response.json({ error: 'Ошибка сервиса Lockdown' }, { status: 503 });
        }
    }
}
