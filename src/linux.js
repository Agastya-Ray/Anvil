import {rpc, $, el, toast} from './bridge.js'; import {Term, keyRow} from './term.js'; import {startLinux, forget} from './vm.js'; import {bar, menu, persist, pickFile, give, waiting} from './chrome.js';
const box = await rpc('box'); let vm; const save = persist(() => vm);
const term = window.term = new Term($('#term'), {onData() {}});
bar(box, menu([
  ['Save now', 'Keep this exact moment. Closing the box also saves.', () => save(true).catch(() => {})],
  ['Bring files in', 'They appear in /files.', async () => { const f = await pickFile(); for (const x of f) await vm.put(x.name.replace(/[/\0]/g, '_'), new Uint8Array(await x.arrayBuffer())); toast(`${f.length === 1 ? f[0].name : f.length + ' files'} now in /files`); }],
  ['Take a file out', 'Copy it to /files first, then type its name.', () => ask('File name in /files', async n => { try { await give(n.split('/').pop(), await vm.get(n.replace(/^\/?files\//, ''))); } catch { toast(`There is no /files/${n}`); } })],
  ['Paste', 'Type out the clipboard.', async () => { try { term.pasteText(await navigator.clipboard.readText()); } catch { term.input.focus(); toast('Long-press the keyboard area and choose Paste'); } }],
  ['Copy all text', 'Everything on screen and above it.', () => navigator.clipboard.writeText(term.text()).then(() => toast('Copied'), () => toast('Select the text on screen and copy it'))],
  ['Factory reset', 'Erase everything and start fresh.', () => ask('Type RESET to erase this computer', async v => { if (v === 'RESET') { await forget(); location.reload(); } })]]));
function ask(label, fn) { const i = el('input', {autocapitalize: 'off'}), d = el('dialog', {}, el('form', {class: 'sheet', method: 'dialog', onsubmit: () => setTimeout(() => { d.remove(); if (i.value.trim()) fn(i.value.trim()); })}, el('label', {class: 'f'}, label, i), el('button', {class: 'btn', textContent: 'OK'}))); d.onclick = e => { if (e.target === d) d.remove(); }; document.body.append(d); d.showModal(); i.focus(); }
const w = waiting('Waking up Linux'); $('.body').append(w.node); $('.body').after(keyRow(term));
let closing;
window.dabbaBack = async () => { if (menu.close() || closing) return true; closing = true; const s = waiting('Saving your computer'); $('.body').append(s.node); try { await save(); } catch { closing = false; s.done(); return true; } rpc('exit'); return true; };
try {
  vm = window.vm = await startLinux({box, term, onProgress: w.set}); w.done();
  vm.type(vm.restored ? '\r' : `clear; echo "Alpine Linux $(cat /etc/alpine-release)"; echo "Python, git and bash are included."; echo "${box.net ? 'Add more with: apk add nano gcc nodejs' : 'Internet is off for this box.'}"; echo\r`);
} catch (e) { w.fail(e.message || String(e)); }
