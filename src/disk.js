import {rpc, $, el, toast} from './bridge.js'; import {icon} from './ui.js'; import {startDisk, forget} from './vm.js'; import {bar, menu, persist, waiting} from './chrome.js';
const box = await rpc('box'); let vm; const save = persist(() => vm), scr = $('#screen'), inner = $('.in', scr), kb = $('#kb');
bar(box, el('button', {ariaLabel: 'Keyboard', onclick: () => kb.focus()}, icon('kbd')), menu([['Save now', 'Keep this exact moment. Closing the box also saves.', () => save(true).catch(() => {})], ['Restart', 'Like pressing the reset button.', () => vm.emu.restart()], ['Forget saved state', 'Boot again from the original disk.', async () => { await forget(); location.reload(); }]]));
const w = waiting('Starting the PC'); $('.body').append(w.node); let closing;
window.dabbaBack = async () => { if (menu.close() || closing) return true; closing = true; if (vm) { const s = waiting('Saving this PC'); $('.body').append(s.node); try { await save(); } catch { closing = false; s.done(); return true; } } rpc('exit'); return true; };
try { vm = window.vm = await startDisk({box, screen: inner, onProgress: w.set}); w.done(); } catch (e) { w.fail(e.message || String(e)); }
const fit = () => { const c = inner.querySelector('canvas'), t = inner.firstElementChild, n = c && c.style.display !== 'none' && c.width ? c : t, W = n.scrollWidth || n.offsetWidth || 640, H = n.scrollHeight || n.offsetHeight || 400, s = Math.min(scr.clientWidth / W, scr.clientHeight / H); inner.style.transform = `translate(${(scr.clientWidth - W * s) / 2}px,${(scr.clientHeight - H * s) / 2}px) scale(${s})`; };
setInterval(fit, 700); fit(); new ResizeObserver(fit).observe(scr);
// The screen is a trackpad: drag moves the pointer, tap clicks, two-finger tap right-clicks, hold then drag moves things.
let p, moved, hold, held, fingers = 0; const mouse = (n, v) => vm?.emu.bus.send(n, v);
scr.addEventListener('pointerdown', e => { fingers++; if (fingers === 1) { p = [e.clientX, e.clientY]; moved = 0; hold = setTimeout(() => { if (moved < 8) { held = true; mouse('mouse-click', [true, false, false]); navigator.vibrate?.(20); } }, 450); } });
scr.addEventListener('pointermove', e => { if (!p || !e.isPrimary) return; const x = e.clientX - p[0], y = e.clientY - p[1]; moved += Math.abs(x) + Math.abs(y); p = [e.clientX, e.clientY]; mouse('mouse-delta', [x * 1.3, -y * 1.3]); });
const up = e => { clearTimeout(hold); if (held) { mouse('mouse-click', [false, false, false]); held = false; } else if (e.type === 'pointerup' && moved < 8 && fingers) { const r = fingers > 1; mouse('mouse-click', [!r, false, r]); setTimeout(() => mouse('mouse-click', [false, false, false]), 60); moved = 99; } fingers = Math.max(0, fingers - 1); if (!fingers) p = null; };
scr.addEventListener('pointerup', up); scr.addEventListener('pointercancel', up);
const PAD = '\u200b\u200b'; const reset = () => { kb.value = PAD; }; reset();
const tapKey = (...codes) => { vm.emu.keyboard_send_scancodes(codes.flatMap(c => c > 255 ? [0xe0, c & 255] : [c])); vm.emu.keyboard_send_scancodes(codes.reverse().flatMap(c => c > 255 ? [0xe0, (c & 255) | 128] : [c | 128])); };
kb.addEventListener('input', () => { const v = kb.value; if (v.length < 2) tapKey(14); else for (const ch of v.slice(2)) ch === '\n' ? tapKey(28) : vm.emu.keyboard_send_text(ch); reset(); });
const mods = {}; const row = $('.keys');
const K = {Esc: 1, Tab: 15, '↑': 0x148, '↓': 0x150, '←': 0x14b, '→': 0x14d, Enter: 28, Win: 0x15b, 'Ctrl+Alt+Del': [29, 56, 0x153], 'Alt+F4': [56, 62], F1: 59, F2: 60, F5: 63, F8: 66, F10: 68, F12: 88};
for (const [n, c] of Object.entries(K)) { const b = el('button', {type: 'button', textContent: n, onclick: () => vm && tapKey(...[c].flat())}); b.addEventListener('pointerdown', e => e.preventDefault()); row.append(b); }
