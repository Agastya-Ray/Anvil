// One RPC for all hosts: Android (message port), iOS (webkit handler), dev server (fetch).
let port, seq = 0; const wait = new Map(), queue = [];
const ios = window.webkit?.messageHandlers?.dabba;
const native = location.host === 'core.dabba.internal';
const settle = m => { const w = wait.get(m.id); if (!w) return; wait.delete(m.id); m.error ? w.no(new Error(m.error)) : w.ok(m.result); };
window.__dabbaReply = settle;
addEventListener('message', e => {
  // Only the native shell sends a port with no source window; page frames always have one.
  if (e.source || port || e.data !== 'dabba-port' || !e.ports[0]) return;
  port = e.ports[0]; port.onmessage = ev => settle(JSON.parse(ev.data)); port.start();
  for (const q of queue.splice(0)) port.postMessage(q);
});
export function rpc(method, params = {}) {
  if (!ios && !native) return fetch('/__rpc' + location.search, {method: 'POST', body: JSON.stringify({method, params})})
    .then(r => r.json()).then(r => { if (r.error) throw new Error(r.error); if (r.goto) location.href = r.goto; return r.result; });
  return new Promise((ok, no) => {
    const id = ++seq; wait.set(id, {ok, no});
    const msg = JSON.stringify({id, method, params});
    ios ? ios.postMessage(msg) : port ? port.postMessage(msg) : queue.push(msg);
  });
}
export const $ = (s, r = document) => r.querySelector(s);
export function el(tag, props = {}, ...kids) {
  const n = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) k === 'class' ? n.className = v : k in n ? n[k] = v : n.setAttribute(k, v);
  n.append(...kids.filter(k => k != null)); return n;
}
let toastT;
export function toast(text, ms = 3500) {
  let t = $('#toast'); if (!t) document.body.append(t = el('div', {id: 'toast', role: 'status'}));
  t.textContent = text; t.classList.add('on'); clearTimeout(toastT); toastT = setTimeout(() => t.classList.remove('on'), ms);
}
export const b64 = u8 => { let s = ''; for (let i = 0; i < u8.length; i += 32768) s += String.fromCharCode(...u8.subarray(i, i + 32768)); return btoa(s); };
