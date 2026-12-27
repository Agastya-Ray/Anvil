import {createRequire} from 'module'; import path from 'path'; import fs from 'fs'; await import('./server.mjs');
const {chromium} = createRequire(path.resolve('web/package.json'))('playwright-core'); const b = await chromium.launch({executablePath: '/usr/bin/google-chrome', args: ['--no-sandbox']}), p = await b.newPage({viewport: {width: 412, height: 860}}), url = fs.readFileSync('/tmp/rt/url', 'utf8').trim();
p.on('pageerror', e => console.log('PAGEERR', e.message));
await p.route('**/__rpc*', async r => r.request().postDataJSON().method === 'relay' ? r.fulfill({json: {result: {url}}}) : r.continue());
const r = await fetch('http://localhost:8099/__rpc', {method: 'POST', body: JSON.stringify({method: 'create', params: {type: 'linux', name: 'L', net: true}})}).then(r => r.json());
await p.goto('http://localhost:8099/linux.html?id=' + r.result.id); await p.waitForFunction(() => window.vm && term.text().includes('included')); 
await p.evaluate(() => vm.type('time wget -qO /tmp/x http://192.0.2.2:8200/a; sha1sum /tmp/x; for i in 1 2 3; do wget -qO- http://192.0.2.2:8200/a | sha1sum & done; wait; echo A""LL\r')); await p.waitForFunction(() => term.text().includes('ALL'), null, {timeout: 90000}).catch(() => {}); console.log(await p.evaluate(() => term.text())); await b.close(); process.exit();
