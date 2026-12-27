// Small xterm-style terminal: enough for bash, vi, less, htop, nano, apk progress bars.
const BASE = ['#20292c','#e0605a','#6fbf73','#e2b23c','#5aa2d8','#c07ab8','#4fb8b0','#d5dedf','#6b7a7e','#ff8a80','#9ae09c','#ffd166','#8cc8f5','#e0a3da','#86dcd5','#ffffff'];
const color = n => n < 16 ? BASE[n] : n < 232 ? (n -= 16, `rgb(${[n/36|0,(n/6|0)%6,n%6].map(v => v ? v*40+55 : 0)})`) : `rgb(${[0,0,0].fill((n-232)*10+8)})`;
const blank = a => ({c: ' ', a});
const DEC = {j:'┘',k:'┐',l:'┌',m:'└',n:'┼',q:'─',t:'├',u:'┤',v:'┴',w:'┬',x:'│',a:'▒','`':'◆'};
export class Term {
  constructor(host, {onData, onResize}) {
    this.host = host; this.onData = onData; this.onResize = onResize; this.back = []; this.dec = new TextDecoder();
    host.classList.add('term'); host.innerHTML = '<div class="t-scroll"><div class="t-back"></div><div class="t-live"></div></div><textarea class="t-in" autocapitalize="off" autocomplete="off" autocorrect="off" spellcheck="false" aria-label="Terminal input"></textarea>';
    [this.scroll, this.input] = [host.children[0], host.children[1]]; [this.hist, this.live] = this.scroll.children;
    this.cols = 80; this.rows = 24; this.reset(); this.keys(); this.fit();
    new ResizeObserver(() => this.fit()).observe(host);
  }
  reset() { this.a = ''; this.sgr = {}; this.x = this.y = 0; this.top = 0; this.bot = this.rows - 1; this.state = 0; this.cursor = true; this.wrap = true; this.g0 = false; this.scr = this.empty(); this.alt = null; this.saved = null; this.pending = false; this.app = false; this.paste = false; this.draw(); }
  empty() { return Array.from({length: this.rows}, () => this.row()); }
  row() { return Array.from({length: this.cols}, () => blank('')); }
  fit() {
    const p = document.createElement('span'); p.textContent = 'M'.repeat(50); p.style.cssText = 'position:absolute;visibility:hidden;white-space:pre'; this.live.append(p);
    const w = p.getBoundingClientRect().width / 50, h = parseFloat(getComputedStyle(this.live).lineHeight); p.remove();
    if (!w || !this.host.clientHeight) return;
    const cols = Math.max(20, Math.floor((this.scroll.clientWidth - 16) / w)), rows = Math.max(5, Math.floor((this.host.clientHeight - 12) / h));
    this.cw = w; if (cols === this.cols && rows === this.rows) return;
    const fix = s => { s.forEach(r => { while (r.length < cols) r.push(blank('')); r.length = cols; }); };
    const old = this.cols; this.cols = cols; fix(this.scr); if (this.alt) fix(this.alt.scr);
    const setRows = (s, live) => { while (s.length > rows) { if (live && this.y < s.length - 1) s.pop(); else { const r = s.shift(); if (live) { this.y--; if (!this.alt) this.push(r); } } } while (s.length < rows) s.push(this.row()); };
    setRows(this.scr, true); if (this.alt) setRows(this.alt.scr, false);
    this.rows = rows; this.top = 0; this.bot = rows - 1; this.y = Math.max(0, Math.min(this.y, rows - 1)); this.x = Math.min(this.x, cols - 1);
    this.draw(); this.onResize?.(cols, rows);
  }
  write(bytes) { for (const ch of this.dec.decode(bytes, {stream: true})) this.put(ch); this.draw(); }
  put(ch) {
    const c = ch.codePointAt(0);
    if (this.state === 1) { // after ESC
      this.state = 0;
      if (ch === '[') { this.state = 2; this.buf = ''; } else if (ch === ']' || ch === 'P' || ch === '_') { this.state = 3; }
      else if (ch === '(') this.state = 4; else if (ch === ')' || ch === '#') this.state = 5;
      else if (ch === '7') this.save(); else if (ch === '8') this.restore();
      else if (ch === 'M') { this.y === this.top ? this.sdown(1) : this.y && this.y--; } else if (ch === 'D') this.lf(); else if (ch === 'E') { this.x = 0; this.lf(); }
      else if (ch === 'c') { this.reset(); } else if (ch === '=') this.kp = true;
      return;
    }
    if (this.state === 2) { if (c >= 0x40 && c <= 0x7e) { this.state = 0; this.csi(ch, this.buf); } else this.buf += ch; return; }
    if (this.state === 3) { if (c === 7) this.state = 0; else if (c === 27) this.state = 6; return; }
    if (this.state === 6) { this.state = ch === '\\' ? 0 : 3; return; }
    if (this.state === 4) { this.g0 = ch === '0'; this.state = 0; return; }
    if (this.state === 5) { this.state = 0; return; }
    if (c === 27) this.state = 1; else if (c === 13) { this.x = 0; this.pending = false; } else if (c === 10 || c === 11 || c === 12) this.lf();
    else if (c === 8) { this.pending = false; this.x && this.x--; } else if (c === 9) this.x = Math.min(this.cols - 1, (this.x & ~7) + 8);
    else if (c === 7) navigator.vibrate?.(15); else if (c >= 32 && c !== 127) this.char(this.g0 && DEC[ch] || ch);
  }
  char(ch) {
    if (this.pending && this.wrap) { this.x = 0; this.lf(); }
    this.pending = false; this.scr[this.y][this.x] = {c: ch, a: this.a}; this.last = ch;
    this.x === this.cols - 1 ? this.pending = true : this.x++;
  }
  lf() { this.pending = false; this.y === this.bot ? this.sup(1) : this.y < this.rows - 1 && this.y++; }
  sup(n) { while (n--) { const r = this.scr.splice(this.top, 1)[0]; if (!this.top && !this.alt) this.push(r); this.scr.splice(this.bot, 0, this.row()); } }
  sdown(n) { while (n--) { this.scr.splice(this.bot, 1); this.scr.splice(this.top, 0, this.row()); } }
  push(r) { const d = document.createElement('div'); this.paint(d, r, -1); this.back.push(d); }
  save() { this.saved = {x: this.x, y: this.y, a: this.a, sgr: {...this.sgr}}; }
  restore() { if (this.saved) Object.assign(this, {...this.saved, sgr: {...this.saved.sgr}}); this.pending = false; }
  csi(f, s) {
    const priv = /^[?>=]/.test(s) ? s[0] : '', p = s.replace(/^[?>=]/, '').replace(/[ !"$']+$/, '').split(/[;:]/).map(v => v === '' ? NaN : +v), n = p[0] || 1;
    const R = this.scr[this.y], cl = (v, m) => Math.max(0, Math.min(m, v)); if (f !== 'm') this.pending = false;
    const clear = (r, a, b) => { for (let i = a; i < b; i++) r[i] = blank(this.bg()); };
    switch (priv && !'hl'.includes(f) ? '' : f) {
      case 'A': this.y = cl(this.y - n, this.rows - 1); break; case 'B': case 'e': this.y = cl(this.y + n, this.rows - 1); break;
      case 'C': case 'a': this.x = cl(this.x + n, this.cols - 1); break; case 'D': this.x = cl(this.x - n, this.cols - 1); break;
      case 'E': this.x = 0; this.y = cl(this.y + n, this.rows - 1); break; case 'F': this.x = 0; this.y = cl(this.y - n, this.rows - 1); break;
      case 'G': case '`': this.x = cl(n - 1, this.cols - 1); break; case 'd': this.y = cl(n - 1, this.rows - 1); break;
      case 'H': case 'f': this.y = cl(n - 1, this.rows - 1); this.x = cl((p[1] || 1) - 1, this.cols - 1); break;
      case 'J': { const m = p[0] || 0; if (m === 0) { clear(R, this.x, this.cols); for (let i = this.y + 1; i < this.rows; i++) clear(this.scr[i], 0, this.cols); }
        else if (m === 1) { for (let i = 0; i < this.y; i++) clear(this.scr[i], 0, this.cols); clear(R, 0, this.x + 1); }
        else if (m === 2) this.scr.forEach(r => clear(r, 0, this.cols)); else { this.back = []; this.hist.textContent = ''; } break; }
      case 'K': { const m = p[0] || 0; clear(R, m ? 0 : this.x, m === 1 ? this.x + 1 : this.cols); break; }
      case 'X': clear(R, this.x, Math.min(this.cols, this.x + n)); break;
      case 'P': R.splice(this.x, n); while (R.length < this.cols) R.push(blank(this.bg())); break;
      case '@': for (let i = 0; i < n; i++) R.splice(this.x, 0, blank(this.bg())); R.length = this.cols; break;
      case 'L': case 'M': if (this.y >= this.top && this.y <= this.bot) for (let i = 0; i < Math.min(n, this.rows); i++) f === 'L' ? (this.scr.splice(this.bot, 1), this.scr.splice(this.y, 0, this.row())) : (this.scr.splice(this.y, 1), this.scr.splice(this.bot, 0, this.row())); break;
      case 'S': this.sup(Math.min(n, this.rows)); break; case 'T': this.sdown(Math.min(n, this.rows)); break;
      case 'b': for (let i = 0; i < Math.min(n, 999); i++) this.char(this.last || ' '); break;
      case 'r': this.top = cl((p[0] || 1) - 1, this.rows - 1); this.bot = cl((p[1] || this.rows) - 1, this.rows - 1); if (this.bot <= this.top) { this.top = 0; this.bot = this.rows - 1; } this.x = this.y = 0; break;
      case 's': this.save(); break; case 'u': this.restore(); break;
      case 'n': if (p[0] === 6) this.onData(`\x1b[${this.y + 1};${this.x + 1}R`); else if (p[0] === 5) this.onData('\x1b[0n'); break;
      case 'c': this.onData('\x1b[?6c'); break;
      case 'm': this.setSgr(p); break;
      case 'h': case 'l': if (priv === '?') for (const v of p) { const on = f === 'h';
        if (v === 25) this.cursor = on; else if (v === 7) this.wrap = on; else if (v === 1) this.app = on; else if (v === 2004) this.paste = on;
        else if (v === 1049 || v === 47 || v === 1047) { if (on && !this.alt) { if (v === 1049) this.save(); this.alt = {scr: this.scr, saved: this.saved}; this.scr = this.empty(); } else if (!on && this.alt) { this.scr = this.alt.scr; this.saved = this.alt.saved; this.alt = null; if (v === 1049) this.restore(); this.top = 0; this.bot = this.rows - 1; } } }
    }
  }
  bg() { return this.sgr.b ? `background:${this.sgr.b}` : ''; }
  setSgr(p) {
    const s = this.sgr;
    for (let i = 0; i < p.length; i++) { const v = p[i] || 0;
      if (!v) for (const k in s) delete s[k]; else if (v === 1) s.w = 1; else if (v === 2) s.d = 1; else if (v === 3) s.i = 1; else if (v === 4) s.u = 1; else if (v === 7) s.r = 1;
      else if (v === 22) { delete s.w; delete s.d; } else if (v === 23) delete s.i; else if (v === 24) delete s.u; else if (v === 27) delete s.r;
      else if (v >= 30 && v < 38) s.f = color(v - 30); else if (v >= 90 && v < 98) s.f = color(v - 82); else if (v === 39) delete s.f;
      else if (v >= 40 && v < 48) s.b = color(v - 40); else if (v >= 100 && v < 108) s.b = color(v - 92); else if (v === 49) delete s.b;
      else if (v === 38 || v === 48) { const k = v === 38 ? 'f' : 'b'; if (p[i + 1] === 5) { s[k] = color(p[i + 2] || 0); i += 2; } else if (p[i + 1] === 2) { s[k] = `rgb(${[p[i+2]||0, p[i+3]||0, p[i+4]||0]})`; i += 4; } } }
    const [f, b] = s.r ? [s.b || 'var(--t-bg)', s.f || 'var(--t-fg)'] : [s.f, s.b];
    this.a = [f && `color:${f}`, b && `background:${b}`, s.w && 'font-weight:700', s.d && 'opacity:.65', s.i && 'font-style:italic', s.u && 'text-decoration:underline'].filter(Boolean).join(';');
  }
  paint(d, r, cur) {
    let end = r.length; while (end > 0 && r[end - 1].c === ' ' && !r[end - 1].a && end - 1 !== cur) end--;
    d.textContent = ''; let i = 0;
    while (i < end) { let j = i, t = ''; const a = r[i].a; if (i === cur) { t = r[i].c; j++; } else while (j < end && r[j].a === a && j !== cur) t += r[j++].c;
      if (a || i === cur) { const s = document.createElement('span'); if (a) s.style.cssText = a; if (i === cur) s.className = 't-cur'; s.textContent = t; d.append(s); } else d.append(t); i = j; }
    if (!end) d.append('\u200b');
  }
  draw() { if (this.raf) return; this.raf = requestAnimationFrame(() => { this.raf = 0;
    const pin = this.scroll.scrollHeight - this.scroll.scrollTop - this.scroll.clientHeight < 40;
    if (this.back.length) { this.hist.append(...this.back.splice(0)); while (this.hist.childElementCount > 2000) this.hist.firstChild.remove(); }
    while (this.live.childElementCount < this.rows) this.live.append(document.createElement('div')); while (this.live.childElementCount > this.rows) this.live.lastChild.remove();
    this.scr.forEach((r, y) => this.paint(this.live.children[y], r, this.cursor && y === this.y ? this.x : -1));
    if (pin) this.scroll.scrollTop = this.scroll.scrollHeight; }); }
  text() { return [...this.hist.children, ...this.live.children].map(d => d.textContent.replace(/\u200b/g, '')).join('\n').trimEnd(); }
  send(s) {
    if (this.ctrl) { this.ctrl = false; this.onMod?.(); if (/^[a-z@[\\\]^_ ]$/i.test(s)) s = String.fromCharCode(s.toUpperCase().charCodeAt(0) & 31); }
    if (this.altKey) { this.altKey = false; this.onMod?.(); s = '\x1b' + s; }
    this.onData(s); this.scroll.scrollTop = this.scroll.scrollHeight;
  }
  key(k) { const o = this.app ? '\x1bO' : '\x1b['; const m = {Up: o+'A', Down: o+'B', Right: o+'C', Left: o+'D', Home: o+'H', End: o+'F', Esc: '\x1b', Tab: '\t', Enter: '\r', PgUp: '\x1b[5~', PgDn: '\x1b[6~', Del: '\x1b[3~', Back: '\x7f'}; if (m[k]) this.send(m[k]); }
  pasteText(t) { t = t.replace(/\r?\n/g, '\r'); this.onData(this.paste ? `\x1b[200~${t}\x1b[201~` : t); }
  keys() {
    // Phone keyboards rewrite whole words, so compare the field before and after instead of trusting key events.
    const i = this.input, PAD = '\u200b\u200b\u200b\u200b'; let prev; const reset = () => { i.value = prev = PAD; i.setSelectionRange(4, 4); }; reset();
    i.addEventListener('focus', reset); this.host.addEventListener('click', () => { if (!String(getSelection())) i.focus(); });
    i.addEventListener('input', e => { const v = i.value; let n = 0; const a = [...prev], b = [...v]; while (n < a.length && n < b.length && a[n] === b[n]) n++;
      let k = 0; while (k < a.length - n && k < b.length - n && a[a.length - 1 - k] === b[b.length - 1 - k]) k++; if (k && a.length !== b.length) k = 0;
      const del = a.length - n, add = b.slice(n).join('');
      if (del) this.send('\x7f'.repeat(del)); if (add) for (const part of add.split(/(\n)/)) if (part) this.send(part === '\n' ? '\r' : part);
      prev = v; if (/\n/.test(v) || !v.startsWith(PAD) || (!e.isComposing && v.length > 120)) reset(); });
    i.addEventListener('compositionend', () => { if (i.value.length > 120) reset(); });
    i.addEventListener('paste', e => { e.preventDefault(); this.pasteText(e.clipboardData.getData('text')); });
    i.addEventListener('keydown', e => { if (e.isComposing) return; const k = {ArrowUp: 'Up', ArrowDown: 'Down', ArrowLeft: 'Left', ArrowRight: 'Right', Escape: 'Esc', Tab: 'Tab', Home: 'Home', End: 'End', PageUp: 'PgUp', PageDown: 'PgDn', Delete: 'Del', Enter: 'Enter'}[e.key];
      if (k) { e.preventDefault(); this.key(k); if (k === 'Enter') reset(); } else if (e.ctrlKey && e.key.length === 1 && !(e.key === 'v')) { e.preventDefault(); this.ctrl = true; this.send(e.key); } });
  }
}
export function keyRow(term, extra = []) {
  const row = document.createElement('div'); row.className = 'keys';
  const add = (label, fn, name) => { const b = document.createElement('button'); b.type = 'button'; b.textContent = label; b.setAttribute('aria-label', name || label); b.addEventListener('pointerdown', e => e.preventDefault()); b.addEventListener('click', () => fn(b)); row.append(b); return b; };
  add('Esc', () => term.key('Esc')); add('Tab', () => term.key('Tab'));
  const c = add('Ctrl', () => { term.ctrl = !term.ctrl; mod(); term.input.focus(); }), a = add('Alt', () => { term.altKey = !term.altKey; mod(); term.input.focus(); });
  const mod = term.onMod = () => { c.setAttribute('aria-pressed', !!term.ctrl); a.setAttribute('aria-pressed', !!term.altKey); }; mod();
  for (const [l, k] of [['↑', 'Up'], ['↓', 'Down'], ['←', 'Left'], ['→', 'Right']]) add(l, () => term.key(k), k);
  for (const s of ['/', '-', '|', '~', ...extra]) add(s, () => term.send(s));
  return row;
}
