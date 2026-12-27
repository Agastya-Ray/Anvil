// Shared top bar, save-on-exit and file exchange for box pages.
import {rpc, $, el, toast, b64} from './bridge.js'; import {icon, KIND} from './ui.js';
export function bar(box, ...btns) {
  document.title = box.name; const root = document.documentElement.style, c = KIND[box.type][0]; root.setProperty('--bar', `var(${c})`); if (c === '--marigold') root.setProperty('--onbar', '#17242e');
  const b = $('.bar'); b.append(el('button', {ariaLabel: 'Close box', onclick: () => window.dabbaBack()}, icon('back')), el('div', {class: 't', textContent: box.name}), ...btns);
}
export function menu(items) {
  const d = el('dialog', {}); document.body.append(d); d.onclick = e => { if (e.target === d) d.close(); };
  const b = el('button', {ariaLabel: 'Box menu', onclick: () => { d.replaceChildren(el('div', {class: 'sheet', style: 'gap:0'}, ...items.map(([t, s, fn]) => el('button', {class: 'pick', onclick: () => { d.close(); fn(); }}, el('span', {}, el('b', {textContent: t}), el('small', {textContent: s})))))); d.showModal(); }}, icon('more'));
  menu.close = () => d.open && (d.close(), true); return b;
}
export function persist(get, isDirty = () => true) {
  let busy, last = Date.now();
  const save = async loud => { const m = get(); if (!m || busy) return busy; busy = m.save().then(() => { last = Date.now(); if (loud) toast('Saved. It opens right here next time.'); }, e => { toast('Could not save: ' + (e?.message || 'phone storage may be full'), 6000); throw e; }).finally(() => busy = null); return busy; };
  document.addEventListener('visibilitychange', () => { if (document.hidden && isDirty() && Date.now() - last > 15000) save().catch(() => {}); });
  return save;
}
export function pickFile(multi = true) { return new Promise(ok => { const i = el('input', {type: 'file', multiple: multi}); i.onchange = () => ok([...i.files]); i.click(); }); }
export const give = (name, u8) => rpc('saveFile', {name, data: b64(u8)}).then(r => r && toast(`Saved ${name}`)).catch(e => toast(e.message));
export function waiting(text) { const p = el('progress', {max: 1}), w = el('div', {class: 'wait'}, el('b', {textContent: text}), p); return {node: w, set: v => p.value = v, fail: m => w.replaceChildren(el('b', {textContent: 'This box did not start'}), el('span', {textContent: m})), done: () => w.remove()}; }
