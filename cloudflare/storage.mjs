// A row per account, receipt, offer, match or audit entry. Only changed rows are written.
export function rows(snapshot) {
    const result = new Map();
    for (const [group, state] of Object.entries(snapshot)) {
        for (const [collection, entries] of Object.entries(state)) {
            const section = group + '.' + collection;
            for (const [id, value] of Object.entries(entries)) {
                result.set(section + '/' + id, { section, id, data: JSON.stringify(value) });
            }
        }
    }
    return result;
}

export async function restore(db) {
    const { results } = await db.prepare('SELECT section, id, data FROM lockdown').all();
    const snapshot = { shop: { profiles: {}, receipts: {} }, scores: { players: {}, completed: {} } };
    for (const { section, id, data } of results) {
        const [group, collection] = section.split('.');
        const table = snapshot[group][collection] ??= {};
        Object.defineProperty(table, id, { enumerable: true, writable: true, configurable: true, value: JSON.parse(data) });
    }
    return snapshot;
}

export async function persist(db, previous, current) {
    const changes = [];
    for (const [key, row] of current) {
        if (previous.get(key)?.data === row.data) continue;
        changes.push(db.prepare('INSERT OR REPLACE INTO lockdown(section,id,data) VALUES(?,?,?)')
            .bind(row.section, row.id, row.data));
    }
    for (const [key, row] of previous) {
        if (!current.has(key)) changes.push(db.prepare('DELETE FROM lockdown WHERE section=? AND id=?').bind(row.section, row.id));
    }
    if (changes.length) await db.batch(changes);
}
