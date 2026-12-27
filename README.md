# Dabba

Sealed boxes for running anything on a phone. Each box has its own storage and permissions.

| Box | What runs in it | Android | iPhone |
| --- | --- | --- | --- |
| Linux | Alpine Linux with Python, git, bash; `apk add` for more | yes | yes |
| Code | Python, JavaScript, web pages, C, C++, Node, Lua, Ruby, PHP, Perl, shell | yes | yes |
| App | HTML file or ZIP with an `index.html` | yes | yes |
| Website | Any site with a separate login | yes | yes |
| PC | 32-bit x86 ISO, IMG or floppy images, such as older Windows or DOS | yes | yes |
| Android apps | Second copies of apps, or APK files, in a work profile | with Dabba Apps | not possible |

## Layout
- `src/` web layer, bundled into `core/` by `build-core.sh`
- `android/app` main app, `android/apps` helper that owns the separate space
- `ios/` iPhone app, generated with XcodeGen
- `vm/` builds the ready-booted Linux snapshot; `dev/` desktop server and tests

## Build
- Web tools: `cd web && npm install`
- Android, on Ubuntu 24.04: `apt install aapt dalvik-exchange apksigner zipalign libandroid-23-java default-jdk zip`, then `android/build.sh app` and `android/build.sh apps`. Keep `android/dabba.p12`: updates must be signed with the same key.
- iPhone, on a Mac: `brew install xcodegen`, `cd ios && xcodegen generate`, open the project, choose your team, run.
- Tests: `node dev/test.mjs`, `node dev/shell-test.mjs`

## Limits
- Linux and PC boxes emulate a 32-bit processor, so they are far slower than the phone itself.
- Turning Internet off blocks web requests and connections. A hostile page could still try WebRTC, so do not rely on it against malware.
- After an app update that changes the emulator, saved Linux and PC states may need a reset.

## Rebuilding the Linux snapshot
Only needed to change what Linux starts with. `npm pack v86@0.5.530` and `npm pack external-sandbox-v86@0.4.0`, unpack them to `dl/v86` and `dl/esv`, install `cpio` and `zstd`, run `node vm/snapshot.mjs`, then compress `/tmp/linux.state` to `core/vendor/linux.state.zst`. See `vm/PROVENANCE.md`.
