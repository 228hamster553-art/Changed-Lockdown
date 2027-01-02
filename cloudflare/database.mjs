import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { resolve } from 'node:path';

export const run = (...args) => execFileSync(process.execPath, ['node_modules/wrangler/bin/wrangler.js', ...args], {
    encoding: 'utf8', stdio: ['ignore', 'pipe', 'inherit'], env: { ...process.env, WRANGLER_SEND_METRICS: 'false' }
});
const config = JSON.parse(readFileSync('wrangler.jsonc', 'utf8'));
const database = config.d1_databases[0];
const databases = JSON.parse(run('d1', 'list', '--json'));
const current = databases.find(row => row.name === database.database_name);
if (!current) run('d1', 'create', database.database_name);
const db = current ?? JSON.parse(run('d1', 'list', '--json')).find(row => row.name === database.database_name);
if (!db?.uuid) throw new Error('D1 database unavailable');
database.database_id = db.uuid;
config.main = '../' + config.main;
mkdirSync('build', { recursive: true });
export const file = resolve('build/cloudflare.json');
writeFileSync(file, JSON.stringify(config));
run('d1', 'execute', database.database_name, '--config', file, '--remote', '--file', 'cloudflare/schema.sql');
