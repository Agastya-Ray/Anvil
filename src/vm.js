// Runs the emulator: the bundled Linux machine, or a disk image the person brought.
import {rpc} from './bridge.js';
const IDB = () => new Promise((ok, no) => { const r = indexedDB.open('dabba', 1); r.onupgradeneeded = () => r.result.createObjectStore('kv'); r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error); });
const kv = async (mode, fn) => { const db = await IDB(); try { return await new Promise((ok, no) => { const t = db.transaction('kv', mode), q = fn(t.objectStore('kv')); t.oncomplete = () => ok(q.result); t.onerror = t.onabort = () => no(t.error); }); } finally { db.close(); } };
export const forget = () => kv('readwrite', s => s.delete('state'));
const engine = () => import(new URL('vendor/libv86.js', location.href));
async function savedState() {
  const blob = await kv('readonly', s => s.get('state')).catch(() => null);
  return blob ? {buffer: await new Response(blob.stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer()} : null;
}
class Machine {
  async save() {
    const was = this.emu.is_running(); await this.emu.stop();
    try { const st = await this.emu.save_state(); if (was) this.emu.run();
      const blob = await new Response(new Blob([st]).stream().pipeThrough(new CompressionStream('gzip'))).blob();
      await kv('readwrite', s => s.put(blob, 'state')); return blob.size;
    } catch (e) { if (was && !this.emu.is_running()) this.emu.run(); throw e; }
  }
}
export async function startLinux({box, term, onProgress}) {
  const m = new Machine(), {V86} = await engine(), saved = await savedState(); m.restored = !!saved;
  const relay = box.net ? (await rpc('relay')).url : 'inbrowser';
  const emu = m.emu = new V86({wasm_path: 'vendor/v86.wasm', bios: {url: 'vendor/seabios.bin'}, vga_bios: {url: 'vendor/vgabios.bin'}, initial_state: saved || {url: 'vendor/linux.state.zst'},
    memory_size: 512 << 20, vga_memory_size: 2 << 20, autostart: true, uart1: true, filesystem: {}, disable_keyboard: true, disable_mouse: true, disable_speaker: true, acpi: false,
    net_device: {type: 'virtio', relay_url: relay}});
  const ctl = s => emu.serial_send_bytes(1, new TextEncoder().encode(s + '\n'));
  let buf = [], c = '', t; const marks = [];
  emu.add_listener('serial0-output-byte', b => { buf.push(b); m.tap?.(b); if (!t) t = setTimeout(() => { t = 0; term.write(new Uint8Array(buf)); buf = []; }, 8); });
  emu.add_listener('serial1-output-byte', b => { c += String.fromCharCode(b); for (const k of [...marks]) if (c.includes(k.s)) { marks.splice(marks.indexOf(k), 1); k.ok(); } if (c.length > 4096) c = c.slice(-512); });
  const mark = s => { c = ''; return new Promise(ok => marks.push({s, ok})); };
  emu.add_listener('download-progress', e => e.lengthComputable && onProgress?.(e.loaded / e.total));
  await new Promise((ok, no) => { emu.add_listener('emulator-started', ok); emu.add_listener('download-error', e => no(new Error('Could not load ' + e.file_name))); });
  // A snapshot wakes with an old clock and shared random state, so refresh both before anything runs.
  const clock = mark('CLOCK'); ctl('T ' + Math.floor(Date.now() / 1000)); await clock;
  const seed = mark('SEEDED'); ctl('R ' + [...crypto.getRandomValues(new Uint8Array(48))].map(b => b.toString(16).padStart(2, '0')).join('')); await seed;
  ctl(`S ${term.cols} ${term.rows}`); term.onResize = (a, b) => ctl(`S ${a} ${b}`); term.onData = s => emu.serial_send_bytes(0, new TextEncoder().encode(s));
  // Wall clock drifts while the phone sleeps.
  document.addEventListener('visibilitychange', () => { if (!document.hidden) ctl('T ' + Math.floor(Date.now() / 1000)); });
  m.type = s => term.onData(s);
  m.put = (name, data) => emu.create_file('/' + name, typeof data === 'string' ? new TextEncoder().encode(data) : data);
  m.get = name => emu.read_file('/' + name);
  // Type a command and resolve with its exit status, read back out of band through the shared folder.
  m.exec = async cmd => { const tag = '.x' + Math.random().toString(36).slice(2); m.type(` ${cmd}; echo $? >/files/${tag}\r`);
    for (;;) { await new Promise(r => setTimeout(r, 200)); const r = await m.get(tag).catch(() => null); if (r?.length) { m.type(` rm -f /files/${tag}; clear\r`); return +new TextDecoder().decode(r); } } };
  return m;
}
export async function startDisk({box, screen, onProgress}) {
  const m = new Machine(), {V86} = await engine(), saved = await savedState(); m.restored = !!saved;
  const ext = box.file.split('.').pop().toLowerCase(), img = {url: '/__disk/' + box.id + '/disk.' + ext, async: true, size: box.size, use_parts: true, fixed_chunk_size: 256 * 1024};
  const slot = ext === 'iso' ? 'cdrom' : box.size <= 2949120 ? 'fda' : 'hda';
  if (slot === 'fda') Object.assign(img, {async: false, use_parts: false, fixed_chunk_size: undefined});
  const emu = m.emu = new V86({wasm_path: 'vendor/v86.wasm', bios: {url: 'vendor/seabios.bin'}, vga_bios: {url: 'vendor/vgabios.bin'}, [slot]: img, ...(saved ? {initial_state: saved} : {}),
    memory_size: (box.ram || 128) << 20, vga_memory_size: 8 << 20, autostart: true, screen_container: screen,
    net_device: {type: 'ne2k', relay_url: box.net ? (await rpc('relay')).url : 'inbrowser'}});
  emu.add_listener('download-progress', e => e.lengthComputable && onProgress?.(e.loaded / e.total));
  await new Promise((ok, no) => { emu.add_listener('emulator-started', ok); emu.add_listener('download-error', e => no(new Error('Could not read the disk image'))); });
  return m;
}
