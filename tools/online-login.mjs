import { createHash, randomBytes } from 'node:crypto';

const challengeLifetime = 60_000;
const sessionLifetime = 7 * 24 * 60 * 60 * 1000;
const fingerprint = token => createHash('sha256').update(token).digest('hex');
const namePattern = /^[A-Za-z0-9_]{3,16}$/;
const uuidPattern = /^[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}$/i;

async function verifyMinecraft(name, challenge) {
    const url = new URL('https://sessionserver.mojang.com/session/minecraft/hasJoined');
    url.searchParams.set('username', name);
    url.searchParams.set('serverId', challenge);
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 6000);
    const response = await fetch(url, { signal: controller.signal, redirect: 'manual' }).finally(() => clearTimeout(timeout));
    if (response.status === 204 || response.status === 404) return null;
    if (!response.ok) throw new Error('Minecraft session service unavailable');
    return await response.json();
}

export function minecraftLogin(store, { enabled, configured, failure, verify = verifyMinecraft, challenges = new Map(), names = new Map() }) {
    let inFlight = 0;

    function start(body, now) {
        if (!enabled()) throw failure(403, 'Регистрация через Minecraft закрыта');
        const { name, uuid } = body;
        if (typeof name !== 'string' || !namePattern.test(name) || typeof uuid !== 'string' || !uuidPattern.test(uuid)
            || ['__proto__', 'constructor', 'prototype'].includes(name.toLowerCase()))
            throw failure(400, 'Не удалось прочитать профиль Minecraft');
        for (const [challenge, entry] of challenges) if (entry.until <= now) challenges.delete(challenge);
        for (const [id, until] of names) if (until <= now) names.delete(id);
        const id = name.toLowerCase();
        if (challenges.size >= 256 || names.has(id)) throw failure(429, 'Повтори подключение через несколько секунд');
        const challenge = randomBytes(16).toString('hex');
        names.set(id, now + 2500);
        challenges.set(challenge, { name, id, uuid: uuid.toLowerCase(), until: now + challengeLifetime });
        return { challenge };
    }

    async function finish(body, now) {
        if (!enabled()) throw failure(403, 'Регистрация через Minecraft закрыта');
        const entry = challenges.get(body.challenge);
        if (!entry || entry.until <= now) throw failure(403, 'Время входа истекло');
        if (inFlight >= 16) throw failure(429, 'Сервис занят, повтори подключение');
        challenges.delete(body.challenge);
        inFlight++;
        let profile;
        try {
            profile = await verify(entry.name, body.challenge);
        } catch {
            throw failure(503, 'Сервис учётных записей Minecraft временно недоступен');
        } finally {
            inFlight--;
        }
        if (typeof profile?.id !== 'string' || profile.id.replaceAll('-', '').toLowerCase() !== entry.uuid.replaceAll('-', '')
                || profile.name?.toLowerCase() !== entry.id)
            throw failure(403, 'Открой Minecraft через лаунчер под своим аккаунтом Java Edition');

        const registered = Object.values(store.snapshot().minecraftAccounts);
        const assigned = [...configured(), ...registered];
        if (assigned.some(row => row.id === entry.id && row.uuid !== entry.uuid || row.uuid === entry.uuid && row.id !== entry.id))
            throw failure(409, 'Ник и UUID отличаются от сохранённой записи. Обратись к владельцу сервиса');

        const token = randomBytes(32).toString('base64url');
        const expires = Date.now() + sessionLifetime;
        const next = structuredClone(store.snapshot());
        next.minecraftAccounts[entry.uuid] = { id: entry.id, name: profile.name, uuid: entry.uuid };
        for (const [key, session] of Object.entries(next.minecraftSessions))
            if (session.expires <= now) delete next.minecraftSessions[key];
        const owned = Object.entries(next.minecraftSessions).filter(([, session]) => session.uuid === entry.uuid);
        owned.sort((a, b) => a[1].expires - b[1].expires);
        for (const [key] of owned.slice(0, Math.max(0, owned.length - 3))) delete next.minecraftSessions[key];
        next.minecraftSessions[fingerprint(token)] = { uuid: entry.uuid, expires };
        store.save(next);
        return { token, expires };
    }

    function authenticate(token, now) {
        if (!enabled() || !/^[A-Za-z0-9_-]{43}$/.test(token)) return null;
        const state = store.snapshot();
        const session = state.minecraftSessions[fingerprint(token)];
        if (!session || session.expires <= now) return null;
        return state.minecraftAccounts[session.uuid] ?? null;
    }

    return { start, finish, authenticate };
}
