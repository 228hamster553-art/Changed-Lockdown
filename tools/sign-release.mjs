import { createHash, createPrivateKey, sign } from 'node:crypto';
import { readFile, writeFile } from 'node:fs/promises';

const [version, protocol, changed, addon, artifact, output, previousPayload] = process.argv.slice(2);
if (!/^\d+\.\d+\.\d+(-test)?$/.test(version ?? '') || !/^\d{1,10}$/.test(protocol ?? '')
    || !/^[0-9.]{1,24}$/.test(changed ?? '') || !/^[0-9.]{1,24}$/.test(addon ?? '')
    || !artifact || !output || !process.env.LOCKDOWN_SIGNING_KEY) {
    throw new Error('Provide version protocol Changed ChangedAddon JAR output [previous payload] and LOCKDOWN_SIGNING_KEY');
}
const jar = await readFile(artifact);
const digest = createHash('sha256').update(jar).digest('hex');
const row = [version, '1.20.1', '47', protocol, changed, addon, digest, jar.length].join('|');
const previous = previousPayload ? (await readFile(previousPayload, 'ascii')).trim().split(/\r?\n/) : [];
const payload = [row, ...previous.filter(line => line && !line.startsWith(version + '|'))].join('\n') + '\n';
const key = createPrivateKey(await readFile(process.env.LOCKDOWN_SIGNING_KEY));
const signature = sign(null, Buffer.from(payload, 'ascii'), key).toString('base64');
await writeFile(output, signature + '\n' + payload, { encoding: 'ascii' });
