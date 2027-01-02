import { readFileSync, writeFileSync, mkdtempSync, rmSync, rmdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { rows } from './storage.mjs';

const [path, flag] = process.argv.slice(2);
if (!path) throw new Error('node cloudflare/import.mjs <config.json> [--remote]');
const read = file => JSON.parse(readFileSync(file, 'utf8'));
const config = read(path);
const scores = read(config.state);
const shop = read(config.shopState || config.state + '.shop');
shop.verified ??= {};
shop.minecraftAccounts ??= {};
// Old bearer tokens and world grants must never become credentials on the new service.
delete shop.minecraftSessions;
delete shop.profileSessions;
for (const player of config.players) {
    const id = player.name.toLowerCase();
    if (!player.uuid) throw new Error('Missing UUID: ' + id);
    const uuid = player.uuid.toLowerCase();
    if (shop.minecraftAccounts[uuid] && shop.minecraftAccounts[uuid].id !== id) throw new Error('Conflicting account: ' + id);
    shop.minecraftAccounts[uuid] = { id, name: player.name, uuid };
    shop.verified[id] ??= player.verified === true;
}
const entries = rows({ shop, scores });
console.log('Profiles:', Object.keys(shop.profiles).length, 'D1 rows:', entries.size);
if (flag === '--remote') {
    const { run, file: configFile } = await import('./database.mjs');
    const quote = value => "'" + value.replaceAll("'", "''") + "'";
    const sql = [...entries.values()].map(({ section, id, data }) =>
        'INSERT OR IGNORE INTO lockdown(section,id,data) VALUES (' + [section, id, data].map(quote).join(',') + ');');
    const folder = mkdtempSync(join(tmpdir(), 'lockdown-import-'));
    try {
        const file = join(folder, 'import.sql');
        writeFileSync(file, sql.join('\n'), { mode: 0o600 });
        run('d1', 'execute', 'changed-lockdown', '--config', configFile, '--remote', '--file', file);
    } finally {
        rmSync(join(folder, 'import.sql'), { force: true });
        rmdirSync(folder);
    }
}
