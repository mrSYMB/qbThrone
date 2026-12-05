<div align="center">

# qbThrone

**Unofficial Throne fork with native ByeDPI and qWDTT profiles**

[![Release](https://img.shields.io/github/v/release/mrSYMB/qbThrone?style=flat-square&label=release&color=2F80ED)](https://github.com/mrSYMB/qbThrone/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/mrSYMB/qbThrone/total?style=flat-square&logo=github&label=downloads)](https://github.com/mrSYMB/qbThrone/releases)
[![Stars](https://img.shields.io/github/stars/mrSYMB/qbThrone?style=flat-square&logo=github&label=stars)](https://github.com/mrSYMB/qbThrone/stargazers)
[![License](https://img.shields.io/github/license/mrSYMB/qbThrone?style=flat-square&color=6E7781)](LICENSE)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#requirements)

[English](README.md) · [Русский](README.ru.md)

</div>

> qbThrone is not affiliated with the Throne project. Throne is free software under
> GPL-3.0; this fork keeps the same license. All credit for the original client,
> core, routing and subscription engine belongs to the Throne/SagerNet authors.

<p align="center">
  <img width="230" src=".github/images/qbthrone-main.png" alt="qbThrone main screen">
  <img width="230" src=".github/images/qbthrone-byedpi.png" alt="ByeDPI profile settings">
</p>
<p align="center">
  <img width="230" src=".github/images/qbthrone-qwdtt.png" alt="qWDTT profile settings">
  <img width="230" src=".github/images/qbthrone-test.png" alt="ByeDPI strategy test">
</p>

<p align="center"><sub>Screenshots from the Android emulator; profile names and addresses are examples.</sub></p>

qbThrone keeps Throne's core, VPN, routing profiles and subscription support, and
adds two first-class profile types that are configured entirely inside the normal
profile editor (the pencil on a profile card):

- **ByeDPI** — native `ciadpi` carrier, a local SOCKS endpoint, every desync
  option, command-line strategies and the 60-strategy tester.
- **qWDTT** — native qWDTT client, VK account/call handling, TURN credentials and
  the tunnel settings, all in the profile.

There are no plugin APKs and no second VpnService. Both carriers run as local
SOCKS services that Throne's single VPN consumes.

## Requirements

- Android 7.0 (API 24) or newer.
- `arm64-v8a` for phones and `x86_64` for emulators. `armeabi-v7a` is not
  published because the bundled native carriers are not built for 32-bit.
- Package id: `com.throne.unified` (debug builds use `.debug`).

## Installation

Download the APK and `SHA256SUMS` from
[GitHub Releases](https://github.com/mrSYMB/qbThrone/releases). The APK is signed
with a stable release key, so newer qbThrone versions install over older ones
without uninstalling or losing profiles.

Sideloaded APKs may trigger a Google Play Protect scan prompt. qbThrone cannot
disable it; use "Install anyway" or install through ADB/your preferred installer.
There is no Play Store build.

## ByeDPI profile

Create **Add profile → ByeDPI**, then open the pencil:

- local SOCKS port;
- strategy mode: UI settings or command line;
- full UI editor: max connections, buffer, TTL, HTTP/HTTPS/UDP desync, method,
  split, fake TTL/SNI/offset, OOB byte, mixed case, TLS record split, hosts,
  TCP Fast Open, UDP fake, SACK;
- **Test strategies**: runs the bundled 60 strategies against selected domain
  lists, shows per-domain details, and applies the chosen strategy directly to
  the profile (`mode=cmd`, `args`).

The test screen also contains Test settings (delay, requests, concurrency,
timeout, fake SNI, domain lists, custom strategy list) and Domain lists
(select, add, refresh, reset).

## qWDTT profile

Create **Add profile → qWDTT** and open the pencil:

- **Server**: address, port and the qWDTT server password (not the VK password).
- **VK account**: status, Sign in to VK (WebView), Sign out.
- **VK calls**: call hashes/links, Create VK call (creates, copies and adds the
  hash to the profile), Test call join, TURN credential status.
- **Tunnel**: workers per link/hash, account or anonymous auth, obfuscation,
  TURN transport, custom TURN server, DNS for VK, DNS fallback, optional
  RTP-obfs AEAD instead of DTLS.
- **Ports**: internal qWDTT port and local SOCKS5 port.

VK credentials are requested automatically when the profile connects. The VK
session is shared by all qWDTT profiles, while call links and tunnel settings are
per profile.

### qWDTT links

The original qWDTT link formats are supported:

```
qwdtt://config?name=My%20Server&peer=203.0.113.10:56000&hashes=HASH&workers=8&port=9000&pass=SERVER_PASSWORD
```

Legacy WDTT:

```
wdtt://203.0.113.10:56000:56001:9000:SERVER_PASSWORD:VK_HASH
```

`qwdtt:config?...` is accepted as an alias. Links can be pasted through
**Add profile → Import from clipboard**, opened as an external VIEW intent, or
scanned as a QR code. Raw JSON/Base64 configs and `.qwdtt` files are not
supported.

## How traffic flows

```
Throne VpnService → sing-box → 127.0.0.1:<local SOCKS>
  → libciadpi.so (ByeDPI) or libclient.so (qWDTT) → remote side
```

For qWDTT the remote side is a VK TURN relay leading to the qWDTT server; for
ByeDPI it is the normal network path with the selected desync strategy.

## Updates

The in-app updater checks releases in this repository and installs a newer APK
when one is published. Releases are built and published manually; GitHub Actions
are intentionally not used.

While the repository is private the updater cannot reach GitHub. Once the first
release is public, updates work from **About → Check for updates**.

ByeDPI strategy/site lists can already be refreshed from the test settings.
Versioned carrier-data updates and profile update badges are planned; they will
not require a new APK.

## Building

Requirements:

- JDK 17;
- Android SDK with build-tools 35.0.1 and platform 36;
- Android NDK r28b;
- Go 1.27.x (for ThroneCore);
- Python 3 for release assets.

`local.properties`:

```properties
sdk.dir=C:\\AndroidSdkTv
```

ThroneCore and the sing-box schema are generated from
`throneproj/Throne` at the `THRONE_CORE_REF` pinned in `nb4a.properties`.
The exact steps are in `.github/actions/throne-core/action.yml`; the resulting
`app/libs/ThroneCore.aar` and `app/src/main/assets/schema/sing-box.json` are
git-ignored.

Build a debug APK:

```bash
./gradlew :app:assembleDebug
```

Build a release and prepare assets (Windows):

```powershell
.\buildScript\local_release.ps1 stable
```

The script runs `:app:assembleOssRelease`, then
`buildScript/release_assets.py`, which writes the APKs, `SHA256SUMS` and
`qbthrone-update.json` to `dist/`. See [RELEASING.md](RELEASING.md) for the
manual GitHub release steps and version rules.

## Native components

- ByeDPI engine: [romanvht/ByeByeDPI](https://github.com/romanvht/ByeByeDPI)
  1.8.2, commit `e006142` (`libciadpi.so`).
- qWDTT client: qWDTT 1.4.6 (`libclient.so`) from the qWDTT /
  [proxy-turn-vk-android](https://github.com/SpaceNeuroX/proxy-turn-vk-android)
  project.
- Throne core: [throneproj/Throne](https://github.com/throneproj/Throne) at the
  pinned ref, unchanged.

## Credits

- [Throne](https://github.com/throneproj/Throne) and
  [Throne for Android](https://github.com/throneproj/ThroneForAndroid)
- [SagerNet/sing-box](https://github.com/SagerNet/sing-box)
- [XTLS/Xray-core](https://github.com/xtls/xray-core)
- [romanvht/ByeByeDPI](https://github.com/romanvht/ByeByeDPI)
- qWDTT / `proxy-turn-vk-android` authors

## License

GPL-3.0. See [LICENSE](LICENSE).
