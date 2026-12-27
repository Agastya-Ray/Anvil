import {rpc, $, el, toast} from './bridge.js'; import {icon, KIND, tint, size} from './ui.js'; import {LANGS} from './langs.js';
let boxes = [], host = {}; const list = $('#stack'), dlg = $('#dlg');
const sub = b => ({code: LANGS[b.lang]?.name, linux: 'Terminal, Python, git', web: 'App', site: (b.url || '').replace(/^https?:\/\//, '').replace(/\/$/, ''), disk: 'PC, ' + size(b.size)})[b.type];
function draw() {
  $('#count').textContent = boxes.length ? `${boxes.length} ${boxes.length === 1 ? 'box' : 'boxes'}, each sealed from the others` : 'Sealed boxes for running anything';
  list.replaceChildren(...boxes.map(b => { const [c] = KIND[b.type]; const li = tint(el('li', {class: 'tier'}), c);
    const open = el('button', {class: 'open', onclick: () => go(b)}, icon(b.type), el('span', {style: 'min-width:0'}, el('b', {textContent: b.name}), el('small', {textContent: sub(b) + (b.net ? '' : ', offline')})));
    li.append(open, el('button', {class: 'more', ariaLabel: 'Settings for ' + b.name, onclick: () => settings(b)}, icon('more'))); return li; }));
  if (!boxes.length) list.append(el('li', {class: 'empty'}, el('b', {textContent: 'Nothing packed yet'}), el('p', {textContent: 'Add a box, then put code, a web app, a website or a whole computer in it.'})));
}
const load = async () => { boxes = await rpc('list'); draw(); };
const go = b => rpc('open', {id: b.id}).catch(e => toast(e.message));
function sheet(...kids) { dlg.replaceChildren(el('div', {class: 'sheet', tabIndex: -1, autofocus: true, style: 'outline:0'}, ...kids)); if (!dlg.open) dlg.showModal(); dlg.scrollTop = 0; }
const pick = (ic, c, t, s, fn) => { const i = tint(el('i'), c); i.append(icon(ic)); return el('button', {class: 'pick', onclick: fn}, i, el('span', {}, el('b', {textContent: t}), el('small', {textContent: s}))); };
const field = (label, input) => el('label', {class: 'f'}, label, input);
async function make(p) { try { const b = await rpc('create', p); dlg.close(); await load(); go(b); } catch (e) { toast(e.message); } }
const nextName = n => { let i = 1, t = n; while (boxes.some(b => b.name === t)) t = `${n} ${++i}`; return t; };
function add() {
  sheet(el('h2', {textContent: 'What goes in the box?'}),
    pick('linux', '--leaf', 'Linux computer', 'A real terminal. Install packages, keep your files.', () => make({type: 'linux', name: nextName('Linux'), net: true})),
    pick('code', '--marigold', 'Code', 'Write and run Python, C, web pages and more.', addCode),
    pick('file', '--cobalt', 'File from this phone', 'HTML, ZIP web app or game, ISO or IMG disk' + (host.os === 'android' ? ', APK' : ''), imp),
    pick('site', '--jamun', 'Website', 'With its own login, separate from your browser.', addSite),
    host.os === 'ios' ? null : pick('apps', '--kumkum', 'Android apps', 'Second copies of apps, in their own space.', apps));
}
function addCode() {
  const n = el('input', {value: nextName('Code'), maxLength: 40}), s = el('select', {}, ...Object.entries(LANGS).map(([k, l]) => el('option', {value: k, textContent: l.name + (l.pkg ? ' (downloads once per box)' : '')})));
  sheet(el('h2', {textContent: 'New code box'}), field('Name', n), field('Language', s), el('button', {class: 'btn', textContent: 'Create box', onclick: () => make({type: 'code', name: n.value.trim() || 'Code', lang: s.value, net: true, source: LANGS[s.value].start})}));
}
function addSite() {
  const u = el('input', {type: 'url', inputMode: 'url', placeholder: 'example.com', autocapitalize: 'off'}), n = el('input', {placeholder: 'Same as the address', maxLength: 40});
  sheet(el('h2', {textContent: 'Website box'}), el('p', {textContent: 'Make two boxes for the same site to stay signed in to two accounts.'}), field('Address', u), field('Name', n),
    el('button', {class: 'btn', textContent: 'Create box', onclick: () => { let url; try { url = new URL(/^https?:\/\//i.test(u.value.trim()) ? u.value.trim() : 'https://' + u.value.trim()); if (!url.hostname.includes('.')) throw 0; } catch { return toast('Enter a web address, like example.com'); }
      make({type: 'site', url: url.href, name: n.value.trim() || nextName(url.hostname.replace(/^www\./, '')), net: true}); }}));
  u.focus();
}
async function imp() {
  try { const r = await rpc('import'); if (!r) return; if (r.apk) return apps(); dlg.close(); await load(); toast(`${r.name} is in its own box`); } catch (e) { toast(e.message, 6000); }
}
async function apps() {
  if (host.apps) { dlg.close(); return rpc('apps').catch(e => toast(e.message)); }
  sheet(el('h2', {textContent: 'Android apps need the helper'}), el('p', {textContent: 'Install Dabba Apps, the second file that came with this one. It makes a separate space on this phone where any Android app can run as a second copy.'}), el('button', {class: 'btn', textContent: 'Got it', onclick: () => dlg.close()}));
}
function settings(b) {
  const name = el('input', {value: b.name, maxLength: 40}); name.onchange = () => { const v = name.value.trim(); if (v) save({name: v}); };
  const save = async p => { Object.assign(b, p); draw(); await rpc('update', {id: b.id, ...p}).catch(e => toast(e.message)); };
  const sw = (k, t, s) => el('label', {class: 'sw'}, el('span', {}, t, el('small', {textContent: s})), el('input', {type: 'checkbox', checked: !!b[k], onchange: e => save({[k]: e.target.checked})}));
  const del = el('button', {class: 'btn bad', textContent: 'Delete box'}); let armed;
  del.onclick = async () => { if (!armed) { armed = 1; del.textContent = 'Tap again to delete everything in it'; return; } try { await rpc('remove', {id: b.id}); dlg.close(); await load(); toast(`Deleted ${b.name}`); } catch (e) { toast(e.message); } };
  const used = el('p', {textContent: ' '}); rpc('size', {id: b.id}).then(n => used.textContent = `${KIND[b.type][1]} box using ${size(n)}`);
  const web = b.type === 'web' || b.type === 'site', vm = ['linux', 'code', 'disk'].includes(b.type);
  sheet(el('div', {}, el('h2', {textContent: b.name}), used), field('Name', name),
    el('div', {}, b.type === 'site' ? null : sw('net', 'Internet', 'Turn off to keep this box offline.'),
      vm ? sw('lan', 'Home network', 'Let it reach other devices on your Wi-Fi.') : null,
      web ? sw('cam', 'Camera', 'Allow this box to use it.') : null, web ? sw('mic', 'Microphone', 'Allow this box to use it.') : null, web ? sw('loc', 'Location', 'Allow this box to see it.') : null,
      b.type === 'disk' ? field('Memory', el('select', {onchange: e => save({ram: +e.target.value})}, ...[64, 128, 256, 512].map(m => el('option', {value: m, textContent: m + ' MB', selected: (b.ram || 128) === m})))) : null),
    el('p', {textContent: 'Changes apply the next time you open the box.'}), del);
}
$('#add').onclick = add; dlg.onclick = e => { if (e.target === dlg) dlg.close(); };
window.dabbaBack = () => dlg.open ? (dlg.close(), true) : false;
document.addEventListener('visibilitychange', () => document.hidden || load());
rpc('host').then(h => { host = h; }); load().catch(e => toast(e.message));
