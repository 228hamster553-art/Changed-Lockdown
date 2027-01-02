import { writeFileSync } from 'node:fs';
import { run, file } from './database.mjs';

const output = run('deploy', '--config', file);
const url = output.match(/https:\/\/changed-lockdown\.[a-z0-9-]+\.workers\.dev\b/)?.[0];
if (!url) throw new Error('Enable workers.dev for the Cloudflare account');
const health = await fetch(url + '/health', { signal: AbortSignal.timeout(15000) });
if (!health.ok || (await health.json()).transport !== 'e4mc') throw new Error('Worker health check failed');
writeFileSync('build/endpoint.json', JSON.stringify({ url }) + '\n');
console.log(url);
