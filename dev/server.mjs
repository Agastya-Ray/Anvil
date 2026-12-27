// Desktop stand-in for the phone shells, used for testing the web layer.
import http from 'http'; import fs from 'fs'; import net from 'net'; import path from 'path'; import {createRequire} from 'module';
const {WebSocketServer} = createRequire(path.resolve('web/package.json'))('ws');
const PORT = +process.env.PORT || 8099, boxes = [], files = {}, T = {js: 'text/javascript', html: 'text/html', css: 'text/css', wasm: 'application/wasm', woff2: 'font/woff2'};
export const CSP = "default-src 'self' 'unsafe-inline' 'unsafe-eval' data: blob:";
const api = {host: () => ({os: 'android', apps: false}), list: () => boxes, size: () => 12e6, relay: () => ({url: `wisp://127.0.0.1:${PORT}/wisp/`}),
  create: p => { const {source, ...b} = p, id = 'b' + (boxes.length + 1) + Date.now().toString(36); boxes.unshift({id, ...b}); files[id] = source; return boxes[0]; },
  update: ({id, ...p}) => Object.assign(boxes.find(b => b.id === id), p), remove: ({id}) => boxes.splice(boxes.findIndex(b => b.id === id), 1) && null,
  box: (p, id) => boxes.find(b => b.id === id), read: (p, id) => files[id], write: ({text}, id) => { files[id] = text; }, saveFile: ({name, data}) => { fs.writeFileSync('/tmp/out-' + name, Buffer.from(data, 'base64')); return true; }};
const srv = http.createServer(async (q, s) => { const u = new URL(q.url, 'http://x'), id = u.searchParams.get('id');
  if (u.pathname === '/__rpc') { let b = ''; for await (const c of q) b += c; const {method, params} = JSON.parse(b); let r = {};
    try { if (method === 'open') { const x = boxes.find(b => b.id === params.id); r.goto = `/${x.type}.html?id=${x.id}`; } else if (method === 'exit') r.goto = '/home.html'; else r.result = api[method](params, id) ?? null; } catch (e) { r.error = e.message; } return s.end(JSON.stringify(r)); }
  const d = /^\/__disk\/(\w+)\/disk(?:-(\d+)-(\d+))?\.\w+$/.exec(u.pathname); if (d) { const x = fs.readFileSync(boxes.find(b => b.id === d[1]).path); return s.end(d[2] ? x.subarray(+d[2], +d[3]) : x); }
  const f = path.join('core', path.normalize(u.pathname)); if (!fs.existsSync(f) || fs.statSync(f).isDirectory()) return s.writeHead(404).end();
  const b = boxes.find(b => b.id === id), h = {'content-type': T[f.split('.').pop()] || 'application/octet-stream', 'content-length': fs.statSync(f).size}; if (b && !b.net) h['content-security-policy'] = CSP; s.writeHead(200, h); fs.createReadStream(f).pipe(s); });
new WebSocketServer({server: srv}).on('connection', ws => { const st = new Map(), fr = (t, i, b) => { const h = Buffer.alloc(5); h[0] = t; h.writeUInt32LE(i, 1); ws.send(Buffer.concat([h, b])); }, u32 = n => { const b = Buffer.alloc(4); b.writeUInt32LE(n); return b; }; fr(3, 0, u32(128));
  ws.on('message', m => { const t = m[0], i = m.readUInt32LE(1), b = m.subarray(5); if (t === 1) { const c = net.connect(b.readUInt16LE(1), b.subarray(3).toString()); let n = 0; st.set(i, c); c.on('data', d => fr(2, i, d)).on('close', () => { st.delete(i); fr(4, i, Buffer.from([2])); }).on('error', () => {}); } else if (t === 2) { st.get(i)?.write(b); fr(3, i, u32(128)); } else if (t === 4) { st.get(i)?.destroy(); st.delete(i); } }); });
srv.listen(PORT);
