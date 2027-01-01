import { randomUUID } from 'node:crypto';
import { isDeepStrictEqual } from 'node:util';

export function administration(shop, runtime, failure) {
    const previews = new Map();
    const knownModes = new Set(['STANDARD', 'PLUS', 'INFECTION', 'FREE']);
    const key = value => typeof value === 'string' && /^[a-z0-9][a-z0-9_.:-]{0,79}$/i.test(value);
    const int = (value, min, max) => Number.isSafeInteger(value) && value >= min && value <= max;
    const time = value => int(value, 0, 8_640_000_000_000_000);
    const text = (value, max) => typeof value === 'string' && value.trim().length > 0 && value.length <= max;
    const get = (obj, id) => Object.hasOwn(obj, id) ? obj[id] : undefined;
    function invalid(reason = 'Проверьте параметры действия') { throw failure(400, reason); }
    function known(item) { if (!shop.prices.has(item)) invalid('Товар не найден'); }
    function user(id) { if (typeof id !== 'string' || !runtime.accounts().some(row => row.id === id)) invalid('Игрок не найден'); }
    function period(row) { if (!time(row.from) || !time(row.until) || row.from >= row.until) invalid('Проверьте даты'); }

    function plan(state, action, now) {
        const { type, target, value = {}, reason } = action;
        if (!text(reason, 240) || !key(target)) invalid('Укажите цель и причину');
        let section, property = target, next, details = [];
        switch (type) {
        case 'balance': {
            user(target);
            if (!int(value.points, -1_000_000, 1_000_000) || value.points === 0) invalid('Укажите изменение очков');
            const player = shop.profile(state, target);
            const balance = shop.balance(player);
            if (balance + value.points < 0) invalid('Баланс будет отрицательным');
            section = 'profiles';
            next = { ...player, adjustment: player.adjustment + value.points };
            details = [target + ' · ' + balance + ' → ' + (balance + value.points) + ' ОА'];
            break;
        }
        case 'grant': {
            known(target);
            const ids = value.player === '*' ? runtime.accounts().map(row => row.id) : [value.player];
            if (ids.length === 0 || ids.length > 500) invalid('Превышен размер массовой выдачи');
            const changes = ids.map(id => {
                user(id);
                const player = shop.profile(state, id);
                return { section: 'profiles', property: id, before: player,
                    after: player.owned.includes(target) ? player : { ...player, owned: [...player.owned, target] } };
            }).filter(row => !isDeepStrictEqual(row.before, row.after));
            if (!changes.length) invalid('У выбранных игроков уже есть предмет');
            return { changes, details: [target + ' · получателей ' + changes.length, ...changes.map(row => row.property)] };
        }
        case 'catalog':
            known(target);
            if (!int(value.price, 1, 100000) || typeof value.hidden !== 'boolean') invalid();
            if (value.discount != null) {
                if (!int(value.discount, 1, 99)) invalid('Проверьте скидку');
                period(value);
            }
            section = 'catalog';
            next = { price: value.price, hidden: value.hidden };
            if (value.discount != null) Object.assign(next, { discount: value.discount, from: value.from, until: value.until });
            details = [target + ' · ' + shop.offer(target, now).price + ' → ' + value.price + ' ОА',
                value.hidden ? 'Скрыть из продажи' : 'Показать в магазине'];
            if (value.discount != null) details.push('Скидка ' + value.discount + '% · ' + new Date(value.from).toISOString() + ' — ' + new Date(value.until).toISOString());
            break;
        case 'gift':
            if (value.player !== '*') user(value.player);
            if (!time(value.until) || value.until <= now || !int(value.points, 0, 100000)
                    || !text(value.title, 120) || (!value.points && !value.item)) invalid();
            if (value.item) known(value.item);
            section = 'gifts';
            if (get(state.gifts, target)) invalid('Создайте новый ID подарка');
            next = { player: value.player, until: value.until, points: value.points, item: value.item || '', title: value.title };
            details = [next.title, 'Получатели · ' + next.player, next.points + ' ОА · ' + (next.item || '—')];
            break;
        case 'event':
            period(value);
            if (!key(value.event) || !text(value.title, 120) || !int(value.goal, 1, 10000)
                || !int(value.points, 0, 100000) || value.mode && !knownModes.has(value.mode)) invalid();
            section = 'events';
            if (get(state.events, target)) invalid('Создайте новый ID операции');
            next = { from: value.from, until: value.until, goal: value.goal, points: value.points,
                event: value.event, mode: value.mode || '', title: value.title };
            details = [next.title, next.event + ' · ' + next.goal + ' · ' + next.points + ' ОА'];
            break;
        case 'host':
            user(target);
            if (typeof value.enabled !== 'boolean') invalid();
            section = 'verified';
            next = value.enabled;
            details = [target + (next ? ' · подтвердить хоста' : ' · отозвать подтверждение')];
            break;
        case 'void': {
            const match = get(runtime.rated(), target);
            if (!match || get(state.voided, target)) invalid('Матч недоступен для пересчёта');
            section = 'voided';
            next = true;
            details = [target + ' · ' + match.mode + ' · ' + match.host,
                ...runtime.ratingImpact(target).map(row => row.id + ' · ' + row.before + ' → ' + row.after)];
            break;
        }
        case 'disable':
            if (!['mode', 'map', 'class'].includes(value.kind) || value.kind === 'mode' && !knownModes.has(target)
                    || !time(value.until) || value.kind === 'class' && !runtime.classIds.has(target)) invalid();
            section = 'disabled';
            property = value.kind + ':' + target;
            next = value.until || undefined;
            details = [property, ...(next ? runtime.impacted(value.kind, target) : ['Разрешить для новых матчей'])];
            break;
        case 'news':
            period(value);
            if (!text(value.title, 120) || !text(value.body, 1200)) invalid();
            section = 'news';
            next = { from: value.from, until: value.until, title: value.title, body: value.body };
            details = [next.title, next.body];
            break;
        case 'maintenance':
            if (target !== 'service' || typeof value.enabled !== 'boolean') invalid();
            section = 'disabled';
            property = 'maintenance';
            next = value.enabled;
            details = [next ? 'Новые поиски приостановлены' : 'Подбор возобновится', ...runtime.impacted('all', '')];
            break;
        case 'undo': {
            const original = get(state.audit, target);
            if (!original?.reversible || original.undone) invalid('Отмена недоступна');
            const changes = original.changes.map(row => {
                if (!isDeepStrictEqual(get(state[row.section], row.property), row.after))
                    throw failure(409, 'После операции данные изменились');
                return { ...row, before: row.after, after: row.before };
            });
            return { changes, details: ['Отмена · ' + original.reason, ...original.details] };
        }
        default: invalid('Неизвестное действие');
        }
        return { changes: [{ section, property, before: get(state[section], property), after: next }], details };
    }

    function inspect(state, tab, query, now, offset) {
        const find = value => JSON.stringify(value).toLowerCase().includes(query);
        const compact = rows => {
            const filtered = rows.filter(find);
            return { entries: filtered.slice(offset, offset + 10), total: filtered.length };
        };
        const items = Object.entries;
        switch (tab) {
        case 'players': return compact(runtime.accounts().map(({ id, name }) => {
            const player = shop.profile(state, id);
            return { id, name, balance: shop.balance(player), owned: player.owned };
        }));
        case 'catalog': return compact([...shop.prices.keys()].map(id => ({
            id, ...get(state.catalog, id), ...shop.offer(id, now)
        })));
        case 'events': return compact([...items(state.events), ...items(state.gifts)].map(([id, row]) => ({ id, ...row })));
        case 'matches': return compact([
            ...items(runtime.rated()).reverse().map(([id, row]) => ({ id, ...row, voided: !!get(state.voided, id) })),
            ...items(state.rounds).reverse().map(([id, row]) => ({ id, ...row })),
            ...runtime.accounts().map(({ id, verified }) => ({ id, verified }))
        ]);
        case 'balance': return compact(items(state.disabled).map(([id, until]) => ({ id, until })));
        case 'news': return compact(items(state.news).reverse().map(([id, row]) => ({ id, ...row })));
        case 'service': return compact(runtime.status());
        case 'audit': return compact(Object.values(state.audit).reverse().map(row => ({
            id: row.id, type: row.action.type, target: row.action.target, reason: row.reason, time: row.time,
            details: row.details, changes: row.changes.map(change => ({
                key: change.property,
                before: change.section === 'profiles' ? { balance: shop.balance(change.before), owned: change.before.owned } : change.before,
                after: change.section === 'profiles' ? { balance: shop.balance(change.after), owned: change.after.owned } : change.after
            })), reversible: row.reversible && !row.undone
        })));
        default: invalid('Неизвестная вкладка');
        }
    }

    return (account, body, now) => {
        if (!runtime.owner(account)) throw failure(403, 'Доступ только владельцу сервиса');
        const state = structuredClone(shop.snapshot());
        for (const [id, row] of previews) if (row.until <= now) previews.delete(id);
        if (body.op === 'admin_list') {
            const query = typeof body.query === 'string' ? body.query.toLowerCase().slice(0, 140) : '';
            return inspect(state, body.tab, query, now, int(body.offset, 0, 1_000_000) ? body.offset : 0);
        }
        if (body.op === 'admin_preview') {
            if (previews.size >= 100 || !body.action || typeof body.action !== 'object') invalid();
            const planned = plan(state, body.action, now);
            const id = randomUUID();
            previews.set(id, { action: body.action, planned, owner: account.id, until: now + 120000 });
            return { id, details: planned.details };
        }
        if (body.op !== 'admin_commit' || !key(body.id)) invalid();
        const previous = get(state.audit, body.id);
        if (previous) return { id: previous.id, details: previous.details };
        const preview = previews.get(body.id);
        if (!preview || preview.owner !== account.id) throw failure(409, 'Предпросмотр истёк');
        const planned = plan(state, preview.action, now);
        if (!isDeepStrictEqual(planned, preview.planned)) throw failure(409, 'Данные изменились. Обновите предпросмотр');
        for (const { section, property, after } of planned.changes) {
            if (after === undefined) delete state[section][property];
            else state[section][property] = after;
        }
        if (preview.action.type === 'undo') state.audit[preview.action.target].undone = true;
        const reversible = !['undo', 'gift', 'event'].includes(preview.action.type);
        state.audit[body.id] = { id: body.id, action: preview.action, reason: preview.action.reason, time: now,
            actor: account.id, details: planned.details, changes: planned.changes, reversible };
        shop.save(state);
        previews.delete(body.id);
        return { id: body.id, details: planned.details };
    };
}
