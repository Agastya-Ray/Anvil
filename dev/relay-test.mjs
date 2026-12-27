import {createRequire} from 'module'; import path from 'path'; import fs from 'fs'; import crypto from 'crypto'; import {spawn} from 'child_process';
const url = fs.readFileSync('/tmp/rt/url', 'utf8').trim().replace('wisp', 'ws'), WS = createRequire(path.resolve('web/package.json'))('ws');
// A target on a different address than ours: use a network namespace.
const T = process.argv[2]; const u = n => { const b = Buffer.alloc(4); b.writeUInt32LE(n); return b; };
const ws = new WS(url); const got = {}; let credit = 0, closed = {};
ws.on('message', m => { const t = m[0], i = m.readUInt32LE(1); if (t === 2) (got[i] ||= []).push(m.subarray(5)); if (t === 3) credit++; if (t === 4) closed[i] = m[5]; });
await new Promise(r => ws.on('open', r)); const con = (i, h, p) => ws.send(Buffer.concat([Buffer.from([1]), u(i), Buffer.from([1, p & 255, p >> 8]), Buffer.from(h)])), dat = (i, s) => ws.send(Buffer.concat([Buffer.from([2]), u(i), Buffer.from(s)]));
con(1, T, 8200); dat(1, 'GET /big HTTP/1.0\r\n\r\n'); con(2, '127.0.0.1', 8123); con(3, T, 1); con(4, T, 8201); const big = crypto.randomBytes(3e6); for (let i = 0; i < big.length; i += 9000) dat(4, big.subarray(i, i + 9000));
await new Promise(r => setTimeout(r, 4000)); const sha = b => crypto.createHash('sha1').update(b).digest('hex'); const a = Buffer.concat(got[1] || []); const body = a.subarray(a.indexOf('\r\n\r\n') + 4);
console.log('download', body.length, sha(body), 'loopback close', closed[2]?.toString(16), 'refused', closed[3]?.toString(16), 'echo ok', Buffer.concat(got[4] || []).equals(big), 'credits', credit);
const bad = new WS(url.replace(/\w{48}/, 'x')); bad.on('error', e => { console.log('bad token:', e.message); process.exit(0); });
