import {rpc, $, el, toast} from './bridge.js'; import {LANGS} from './langs.js'; import {Term, keyRow} from './term.js'; import {startLinux} from './vm.js'; import {bar, menu, persist, give, waiting} from './chrome.js';
import {EditorView, basicSetup} from 'codemirror'; import {keymap} from '@codemirror/view'; import {indentWithTab} from '@codemirror/commands'; import {indentUnit, StreamLanguage} from '@codemirror/language'; import {oneDark} from '@codemirror/theme-one-dark';
import {javascript} from '@codemirror/lang-javascript'; import {python} from '@codemirror/lang-python'; import {html} from '@codemirror/lang-html';
import {shell} from '@codemirror/legacy-modes/mode/shell'; import {c, cpp} from '@codemirror/legacy-modes/mode/clike'; import {lua} from '@codemirror/legacy-modes/mode/lua'; import {ruby} from '@codemirror/legacy-modes/mode/ruby'; import {perl} from '@codemirror/legacy-modes/mode/perl';
const box = await rpc('box'), L = LANGS[box.lang], SL = m => StreamLanguage.define(m);
const syntax = {python, javascript, node: javascript, html, php: html, shell: () => SL(shell), c: () => SL(c), cpp: () => SL(cpp), lua: () => SL(lua), ruby: () => SL(ruby), perl: () => SL(perl)}[box.lang]();
let vm, term, booting, dirtyVM, worker, t;
const flush = () => { clearTimeout(t); t = 0; return rpc('write', {text: ed.state.doc.toString()}); };
const ed = window.ed = new EditorView({doc: await rpc('read'), parent: $('#ed'), extensions: [basicSetup, keymap.of([indentWithTab]), indentUnit.of(box.lang === 'python' ? '    ' : '  '), syntax, oneDark, EditorView.lineWrapping, EditorView.contentAttributes.of({autocapitalize: 'off', autocorrect: 'off', spellcheck: 'false'}), EditorView.updateListener.of(u => { if (u.docChanged) { clearTimeout(t); t = setTimeout(flush, 500); } })]});
const runB = el('button', {class: 'run', textContent: 'Run', onclick: run}), out = $('#out'), pane = $('#pane'), save = persist(() => dirtyVM && vm, () => dirtyVM);
bar(box, menu([['Save a copy', `Put ${L.file} on this phone.`, () => give(L.file, new TextEncoder().encode(ed.state.doc.toString()))]]), runB);
$('#hide').onclick = () => { stop(); out.hidden = true; }; $('#big').onclick = () => { const f = out.classList.toggle('full'); $('#ed').classList.toggle('hide', f); $('#big').textContent = f ? 'Show code' : 'Full screen'; };
const stop = () => { worker?.terminate(); worker = null; if (box.lang === 'html') pane.replaceChildren(); else if (vm) vm.type('\x03'); };
document.addEventListener('visibilitychange', () => { if (document.hidden && t) flush(); });
let closing; window.dabbaBack = async () => { if (menu.close()) return true; if (!out.hidden) { $('#ed').classList.remove('hide'); out.classList.remove('full'); $('#big').textContent = 'Full screen'; stop(); out.hidden = true; return true; } if (closing) return true; closing = true;
  await flush().catch(() => {}); if (dirtyVM && vm) { const s = waiting('Saving installed tools'); $('.body').append(s.node); await save().catch(() => {}); } rpc('exit'); return true; };
async function run() {
  flush().catch(e => toast(e.message)); ed.contentDOM.blur(); out.hidden = false; const src = ed.state.doc.toString();
  if (box.lang === 'html') { pane.replaceChildren(el('iframe', {sandbox: 'allow-scripts allow-modals allow-forms allow-pointer-lock', title: 'Your page', srcdoc: src})); return; }
  if (box.lang === 'javascript') return runJS(src);
  try { runB.disabled = true; await boot(); } catch (e) { return; } finally { runB.disabled = false; }
  await vm.put(L.file, src); vm.type('\x03'); await new Promise(r => setTimeout(r, 120));
  vm.type(` clear; cd /files${L.need ? `; command -v ${L.need} >/dev/null || apk add --no-cache ${L.pkg}` : ''}; ${L.run}\r`);
  if (L.need) dirtyVM = true; term.input.focus();
}
function boot() {
  return booting ||= (async () => { const h = el('div'), w = waiting('Waking up Linux'); pane.replaceChildren(h); pane.append(w.node); term = window.term = new Term(h, {onData() {}}); pane.after(keyRow(term)); const watch = b => {};
    try { vm = window.vm = await startLinux({box, term, onProgress: w.set}); w.done(); } catch (e) { w.fail(e.message || String(e)); booting = null; $('#out .keys')?.remove(); throw e; } })();
}
function runJS(src) {
  stop(); const log = el('pre', {id: 'log'}); pane.replaceChildren(log); const put = (k, s) => { if (log.childElementCount > 3000) log.firstChild.remove(); log.append(el('div', {class: k, textContent: s})); log.scrollTop = log.scrollHeight; };
  const pre = `const __f=(v,d=0,s=new Set)=>{if(typeof v==='string')return d?JSON.stringify(v):v;if(typeof v==='function')return '[Function '+(v.name||'anonymous')+']';if(typeof v==='bigint')return v+'n';if(v===null||typeof v!=='object')return String(v);if(v instanceof Error)return v.stack||String(v);if(s.has(v))return '[Circular]';if(d>3)return '…';s.add(v);let r;if(Array.isArray(v)||ArrayBuffer.isView(v)&&v.length!=null)r='['+Array.from(v).slice(0,200).map(x=>__f(x,d+1,s)).join(', ')+(v.length>200?', …':'')+']';else if(v instanceof Map)r='Map {'+[...v].map(([a,b])=>__f(a,d+1,s)+' => '+__f(b,d+1,s)).join(', ')+'}';else if(v instanceof Set)r='Set {'+[...v].map(a=>__f(a,d+1,s)).join(', ')+'}';else if(v instanceof Date)r=v.toISOString();else r='{ '+Object.entries(v).map(([k,x])=>k+': '+__f(x,d+1,s)).join(', ')+' }';s.delete(v);return r};
for(const k of ['log','info','debug','warn','error'])console[k]=(...a)=>postMessage([k,a.map(x=>__f(x)).join(' ')]);console.table=console.log;addEventListener('unhandledrejection',e=>{console.error('Uncaught (in promise)',e.reason);e.preventDefault()});\n`;
  // A module worker gives top-level await; the prelude is one import so error lines match the editor.
  const a = URL.createObjectURL(new Blob([pre], {type: 'text/javascript'})), u = URL.createObjectURL(new Blob([`import ${JSON.stringify(a)};` + src + '\n;postMessage(["sys","Finished"])'], {type: 'text/javascript'}));
  worker = new Worker(u, {type: 'module'}); worker.onmessage = e => put(...(Array.isArray(e.data) ? e.data : ['log', JSON.stringify(e.data)])); worker.onerror = e => { put('error', e.message ? `${e.message}${e.lineno ? ` (line ${e.lineno})` : ''}` : 'This code could not start. Check for a typing mistake.'); e.preventDefault(); };
}
