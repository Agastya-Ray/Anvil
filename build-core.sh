#!/bin/sh
# Bundles src/ into core/, the web layer both phone apps ship.
cd "$(dirname "$0")" && NODE_PATH=web/node_modules web/node_modules/.bin/esbuild src/home.js src/linux.js src/code.js src/disk.js --bundle --minify --format=esm --target=chrome95,safari16 --outdir=core --log-level=warning
