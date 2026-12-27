// Installs the real APKs on a running Android device or emulator and drives them. Needs adb and a DEBUG=1 build.
import {execFileSync} from 'child_process'; import fs from 'fs'; import path from 'path'; import {createRequire} from 'module';
const WS = createRequire(path.resolve('web/package.json'))('ws'), wait = ms => new Promise(r => setTimeout(r, ms)); let bad = 0, port = 9300; fs.mkdirSync('shots', {recursive: true});
const adb = (...a) => { try { return execFileSync('adb', a, {maxBuffer: 64e6}).toString().trim(); } catch (e) { return (e.stdout || '') + ''; } };
const shot = n => { try { fs.writeFileSync(`shots/${n}.png`, execFileSync('adb', ['exec-out', 'screencap', '-p'], {maxBuffer: 64e6})); } catch {} };
const ok = (n, v) => { console.log(v ? 'PASS' : 'FAIL', n); if (!v) bad++; shot(n.replace(/\W+/g, '-')); return v; };
const until = async (f, ms = 60000) => { for (const t = Date.now(); Date.now() - t < ms; await wait(500)) { try { const v = await f(); if (v) return v; } catch {} } return false; };
/** Run JavaScript in the web page shown by one of the app's processes. */
async function page(proc) {
  const pid = await until(() => adb('shell', 'pidof', proc), 30000); if (!pid) throw new Error(proc + ' did not start');
  const p = port++; adb('forward', `tcp:${p}`, `localabstract:webview_devtools_remote_${pid}`);
  const t = await until(async () => (await (await fetch(`http://127.0.0.1:${p}/json`)).json()).find(x => x.type === 'page'), 30000); if (!t) throw new Error('no page in ' + proc);
  const ws = new WS(t.webSocketDebuggerUrl, {perMessageDeflate: false}); await new Promise((r, n) => { ws.on('open', r); ws.on('error', n); }); let id = 0; const m = new Map();
  ws.on('message', d => { const r = JSON.parse(d); m.get(r.id)?.(r); m.delete(r.id); });
  const js = e => Promise.race([wait(20000), new Promise(r => { m.set(++id, r); ws.send(JSON.stringify({id, method: 'Runtime.evaluate', params: {expression: e, awaitPromise: true, returnByValue: true, userGesture: true}})); }).then(r => { if (r.result?.exceptionDetails) throw new Error(r.result.exceptionDetails.exception?.description); return r.result?.result?.value; })]);
  return {pid, js, has: (s, ms) => until(async () => (await js('term.text()'))?.includes(s), ms)};
}
const tap = t => `[...document.querySelectorAll('button')].find(b=>b.innerText.includes(${JSON.stringify(t)})).click()`;
const slot = async id => until(() => { const x = adb('shell', 'run-as', 'in.dabba.app', 'cat', 'shared_prefs/slots.xml').match(new RegExp(`name="s(\\d)">${id}<`)); return x && 'in.dabba.app:s' + x[1]; }, 20000);
const home = async () => { adb('shell', 'am', 'start', '-n', 'in.dabba.app/.MainActivity'); await wait(1500); return page('in.dabba.app'); };
const boxes = () => JSON.parse(adb('shell', 'run-as', 'in.dabba.app', 'cat', 'files/boxes.json') || '[]');
const step = async (n, f) => { if (process.env.ONLY && !n.includes(process.env.ONLY)) return; try { await f(); } catch (e) { ok(n + ' (' + e.message + ')', false); } };

await step('main app', async () => {
  let h = await home(); ok('home opens and reaches native code', await until(async () => (await h.js("document.querySelector('#count').textContent")).length > 5));
  await h.js("document.querySelector('#add').click()"); await wait(600); await h.js(tap('Linux computer')); const id = (await until(() => boxes()[0])).id; const proc = await slot(id); let b = await page(proc);
  ok('Linux boots', await until(() => b.js("!!window.vm && term.text().includes('bash are included.')"), 180000));
  await b.js("vm.type('python3 -c \"print(6*7)\"; echo kept > /root/k; date +%Y\\r')"); ok('Python runs', await b.has('42\n' + new Date().getUTCFullYear()));
  await b.js("vm.type('apk add --no-cache nano && nano --version | head -1\\r')"); ok('package install over real internet', await b.has('GNU nano, version', 240000));
  await b.js('void dabbaBack()'); ok('closing saves and frees the process', await until(() => !adb('shell', 'pidof', proc), 90000));
  h = await home(); await h.js("document.querySelector('.tier .open').click()"); b = await page(await slot(id)); await until(() => b.js('!!window.vm'), 120000); await wait(2000); await b.js("vm.type('cat /root/k; nano --version | head -1\\r')"); ok('Linux keeps files and packages', await b.has('kept\n') && await b.has('GNU nano')); await b.js('void dabbaBack()');
});
await step('two logins', async () => {
  const seen = []; for (const n of ['One', 'Two']) { const h = await home(); await until(() => h.js("!!document.querySelector('#add')")); await h.js("document.querySelector('#add').click()"); await wait(500); await h.js(tap('Website')); await wait(500);
    const before = boxes().length; await h.js(`(()=>{const i=document.querySelectorAll('dialog input');i[0].value='example.com';i[1].value='${n}'})()`); await h.js(tap('Create box')); await until(() => boxes().length > before); const b = await page(await slot(boxes()[0].id)); await until(() => b.js("location.host==='example.com'&&document.readyState==='complete'")); seen.push(await b.js("(()=>{const v=localStorage.who+'|'+document.cookie;localStorage.who='" + n + "';document.cookie='who=" + n + ";max-age=9999';return v})()")); }
  console.log(seen); ok('website boxes do not share logins', seen.length === 2 && seen.every(s => s === 'undefined|'));
});
// The space needs Android's own setup screens, so press whatever moves it forward and photograph each step.
await step('Android apps helper', async () => {
  const ui = () => { adb('shell', 'uiautomator', 'dump', '/sdcard/u.xml'); return adb('shell', 'cat', '/sdcard/u.xml'); };
  const press = re => { const n = [...ui().matchAll(/<node [^>]*>/g)].map(x => x[0]).find(x => re.test((x.match(/ text="([^"]*)"/) || [])[1] || '') && /enabled="true"/.test(x)); if (!n) return false; const [a, b, c, d] = n.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/).slice(1).map(Number); adb('shell', 'input', 'tap', (a + c) / 2 + '', (b + d) / 2 + ''); return true; };
  adb('shell', 'am', 'start', '-n', 'in.dabba.apps/.HomeActivity'); await wait(3000); ok('helper opens', /Android apps/.test(ui())); adb('logcat', '-c'); if (!ok('phone allows a space', press(/^Make the space$/i))) return; await wait(6000); { const mp = adb('shell', 'pidof', 'com.android.managedprovisioning') || adb('shell', 'pidof', 'com.google.android.managedprovisioning') || 'none'; console.log('df', adb('shell', 'df', '-h', '/data').split('\n').pop(), 'pid', mp); console.log(adb('logcat', '-d').split('\n').filter(l => l.split(/\s+/)[2] === mp || /ManagedProv|DevicePolicyManager|in\.dabba\.apps/.test(l)).slice(0, 70).join('\n')); }
  const say = l => console.log(l, JSON.stringify([...ui().matchAll(/ text="([^"]+)"/g)].map(x => x[1]).slice(0, 14))); let last = '';
  const users = () => adb('shell', 'pm', 'list', 'users'); for (let i = 0; i < 40; i++) { await wait(4000); if (i % 4 === 0) shot('setup-' + i); const now = ui().replace(/[\d]/g, ''); if (now !== last) { last = now; say('setup ' + i); } if (/Delete the space/.test(ui())) break; press(/^(accept.*|agree.*|next|continue|done|ok)$/i); }
  adb('shell', 'am', 'start', '-n', 'in.dabba.apps/.HomeActivity'); const made = ok('space is made', await until(() => /Delete the space/.test(ui()), 30000)); console.log(users()); if (!made) { say('helper'); return; }
  const uid = (users().match(/UserInfo\{(\d+):Dabba/) || [])[1]; for (const u of ['0', uid]) console.log('query as', u, adb('shell', 'cmd', 'package', 'query-activities', '--brief', '--user', u, '-a', 'in.dabba.apps.DO', '-c', 'android.intent.category.DEFAULT'));
  console.log(adb('shell', 'dumpsys', 'package', 'in.dabba.apps').split('\n').filter(l => /User \d+:|abledComp|Activity$/.test(l)).join('\n')); console.log(adb('shell', 'dumpsys', 'package', 'dom', '||', 'true').split('\n').filter(l => /dabba/.test(l)).slice(0, 10).join('\n')); console.log(adb('shell', 'dumpsys', 'package', 'preferred-xml').length);
  press(/^Copy an app from this phone$/); await wait(3000); ok('copy list opens', press(/^Dabba$/)); await wait(6000); for (let i = 0; i < 10 && !/Done\. It is/.test(ui()); i++) { shot('copy-' + i); say('copy ' + i); press(/^(install|allow from this source|settings|continue|ok)$/i); await wait(4000); }
  ok('an app is copied into the space', /Done\. It is/.test(ui())); 
});
fs.writeFileSync('shots/log.txt', adb('logcat', '-d', '-t', '4000')); console.log(bad ? `${bad} failed` : 'All passed'); process.exit(bad ? 1 : 0);
