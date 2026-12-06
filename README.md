<div align="center">

<img src=".github/images/qbthrone-icon.png" width="132" alt="qbThrone icon">

# qbThrone

**Unofficial Throne fork with native ByeDPI and qWDTT profiles**

[![Release](https://img.shields.io/github/v/release/mrSYMB/qbThrone?style=flat-square&label=release&color=2F80ED)](https://github.com/mrSYMB/qbThrone/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/mrSYMB/qbThrone/total?style=flat-square&logo=github&label=downloads)](https://github.com/mrSYMB/qbThrone/releases)
[![Stars](https://img.shields.io/github/stars/mrSYMB/qbThrone?style=flat-square&logo=github&label=stars)](https://github.com/mrSYMB/qbThrone/stargazers)
[![License](https://img.shields.io/github/license/mrSYMB/qbThrone?style=flat-square&color=6E7781&v=2)](LICENSE)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#requirements)

[English](README.md) · [Русский](README.ru.md)

</div>

> qbThrone is not affiliated with the Throne project. Throne is free software under
> GPL-3.0; this fork keeps the same license and credits the original authors.

<p align="center">
  <img width="230" src=".github/images/qbthrone-main.png" alt="qbThrone main screen">
  <img width="230" src=".github/images/qbthrone-byedpi.png" alt="ByeDPI profile settings">
</p>
<p align="center">
  <img width="230" src=".github/images/qbthrone-qwdtt.png" alt="qWDTT profile settings">
  <img width="230" src=".github/images/qbthrone-test.png" alt="ByeDPI strategy test">
</p>

<p align="center"><sub>Screenshots from the Android emulator; profile names and addresses are examples.</sub></p>

qbThrone keeps Throne's core, VPN, routing and subscription support. It adds two
first-class profile types, configured inside the normal profile editor:

- **ByeDPI** — native `ciadpi` carrier, local SOCKS, every desync option,
  command-line strategies and the 60-strategy tester.
- **qWDTT** — native qWDTT client, VK account and call handling, TURN credentials
  and tunnel settings.

No plugin APKs, no second VpnService: both carriers are local SOCKS services used
by Throne's single VPN.

## Requirements

- Android 7.0 (API 24) or newer.
- `arm64-v8a` for phones, `x86_64` for emulators. `armeabi-v7a` is not published.
- Package id: `com.throne.unified`.

## Installation

Download the APK and `SHA256SUMS` from
[GitHub Releases](https://github.com/mrSYMB/qbThrone/releases). The APK is signed
with a stable key, so newer versions install over older ones and keep profiles.

A Google Play Protect scan prompt may appear for sideloaded APKs; use "Install
anyway" or ADB. There is no Play Store build.

## ByeDPI profile

**Add profile → ByeDPI**, then open the pencil:

- local SOCKS port;
- strategy mode: UI settings or command line;
- full UI editor: connections, buffer, TTL, HTTP/HTTPS/UDP desync, method, split,
  fake TTL/SNI/offset, OOB, mixed case, TLS record split, hosts, TFO, UDP fake,
  SACK;
- **Test strategies**: 60 strategies with per-domain results; Apply writes the
  chosen strategy directly into the profile.

Test settings and Domain lists are available from the tester.

## qWDTT profile

**Add profile → qWDTT**, then open the pencil:

- **Server**: address, port, qWDTT server password (not the VK password).
- **VK**: the auth mode. **VK Teams (no login)** is the default for new profiles:
  the client creates a room itself and no VK account or call link is needed.
  **VK account** keeps the classic flow (status, Sign in to VK, Sign out) and
  **Anonymous call hash** joins a known call.
- **VK calls**: hashes/links, Create VK call, Test call join, TURN status; shown
  for the modes that use them.
- **Tunnel**: workers, captcha solver, obfuscation, TURN transport, custom TURN,
  DNS and fallback, optional RTP-obfs AEAD.
- **Ports**: internal and local SOCKS5 ports.

TURN credentials are requested when the profile connects. In VK Teams mode the
room cache lives in the app's files and is reused until it expires. The VK
session is shared; call links and tunnel settings are per profile.

### qWDTT links

```
qwdtt://config?name=My%20Server&peer=203.0.113.10:56000&hashes=HASH&workers=8&port=9000&pass=SERVER_PASSWORD
```

```
wdtt://203.0.113.10:56000:56001:9000:SERVER_PASSWORD:VK_HASH
```

`qwdtt:config?...` is accepted as an alias. Paste links through **Add profile →
Import from clipboard**, open them as a VIEW intent, or scan a QR code. Raw
JSON/Base64 and `.qwdtt` files are not supported.

## Updates

Install new qbThrone builds from **About → Check for updates**; profiles are kept.
The app also checks for updates every 6 hours and when it starts, and shows a
notification when a new version exists. ByeDPI strategy and site lists can be
refreshed from Test settings.

## Development

Build and release instructions: [RELEASING.md](RELEASING.md) and
[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md). Source code is available in this
repository under GPL-3.0.

## Credits

- [Throne](https://github.com/throneproj/Throne) and
  [Throne for Android](https://github.com/throneproj/ThroneForAndroid)
- [SagerNet/sing-box](https://github.com/SagerNet/sing-box)
- [XTLS/Xray-core](https://github.com/xtls/xray-core)
- [romanvht/ByeByeDPI](https://github.com/romanvht/ByeByeDPI) 1.8.2
- qWDTT 1.4.6 / [proxy-turn-vk-android](https://github.com/SpaceNeuroX/proxy-turn-vk-android)

## License

GPL-3.0. See [LICENSE](LICENSE).
