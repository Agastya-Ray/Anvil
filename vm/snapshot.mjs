import {V86} from '../dl/v86/package/build/libv86.mjs';
import fs from 'fs'; import {execSync} from 'child_process';
const D='dl/esv/package/images/linux/', rd=p=>{const b=fs.readFileSync(p);return {buffer:b.buffer.slice(b.byteOffset,b.byteOffset+b.length)}};
execSync('cd vm/overlay && find . | cpio -o -H newc -R 0:0 2>/dev/null | gzip -9 > ../overlay.gz');
fs.writeFileSync('/tmp/initrd',Buffer.concat([fs.readFileSync(D+'initrd.img'),Buffer.alloc((4-fs.statSync(D+'initrd.img').size%4)%4),fs.readFileSync('vm/overlay.gz')]));
const t0=Date.now(), emu=new V86({wasm_path:'dl/v86/package/build/v86.wasm',bios:rd(D+'seabios.bin'),vga_bios:rd(D+'vgabios.bin'),
 bzimage:rd(D+'bzimage'),initrd:rd('/tmp/initrd'),memory_size:512<<20,vga_memory_size:2<<20,autostart:true,uart1:true,filesystem:{},
 disable_keyboard:true,disable_mouse:true,disable_speaker:true,acpi:false,
 net_device:{type:'virtio',relay_url:'inbrowser'},
 cmdline:'console=ttyS0,115200 quiet loglevel=3 rdinit=/init panic=-1 acpi=off pci=nomsi tsc=reliable'});
let o='',c=''; const say=b=>process.stdout.write(b);
emu.add_listener('serial0-output-byte',b=>{const s=String.fromCharCode(b);o+=s;say(s)});
emu.add_listener('serial1-output-byte',b=>{c+=String.fromCharCode(b)});
const until=async(f,ms=240000)=>{const t=Date.now();while(!f()){if(Date.now()-t>ms)throw Error('timeout '+o.slice(-300)+c);await new Promise(r=>setTimeout(r,100))}};
await until(()=>/# $/.test(o)&&c.includes('READY')); console.log('\nBOOT ms',Date.now()-t0);
// warm caches: python + git, then drop what's only page cache
const run=async cmd=>{o='';emu.serial0_send(cmd+'; echo D""ONE\n');await until(()=>o.includes('DONE\r\n')&&/# $/.test(o))};
await run('python3 -c "import ssl,json,sqlite3,asyncio;print(1)"; git --version; free -m; ls /files; ip addr show eth0 | tail -3; uname -a');
await run('rm -f /root/.python_history /root/.bash_history; echo 3 > /proc/sys/vm/drop_caches; echo 1 > /proc/sys/vm/compact_memory');
o='';emu.serial0_send('history -c; clear\n');await until(()=>/# $/.test(o)); await new Promise(r=>setTimeout(r,1500));
await emu.stop(); const st=await emu.save_state(); fs.writeFileSync('/tmp/linux.state',Buffer.from(st)); console.log('state MB',st.byteLength/1e6);
process.exit(0);
