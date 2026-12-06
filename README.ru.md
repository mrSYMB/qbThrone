<div align="center">

<img src=".github/images/qbthrone-icon.png" width="132" alt="Иконка qbThrone">

# qbThrone

**Неофициальный форк Throne с нативными профилями ByeDPI и qWDTT**

[![Release](https://img.shields.io/github/v/release/mrSYMB/qbThrone?style=flat-square&label=release&color=2F80ED)](https://github.com/mrSYMB/qbThrone/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/mrSYMB/qbThrone/total?style=flat-square&logo=github&label=downloads)](https://github.com/mrSYMB/qbThrone/releases)
[![Stars](https://img.shields.io/github/stars/mrSYMB/qbThrone?style=flat-square&logo=github&label=stars)](https://github.com/mrSYMB/qbThrone/stargazers)
[![License](https://img.shields.io/github/license/mrSYMB/qbThrone?style=flat-square&color=6E7781&v=2)](LICENSE)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#требования)

[English](README.md) · [Русский](README.ru.md)

</div>

> qbThrone не связан с проектом Throne. Throne распространяется под GPL-3.0;
> форк сохраняет ту же лицензию и указывает авторов оригинала.

<p align="center">
  <img width="230" src=".github/images/qbthrone-main.png" alt="Главный экран qbThrone">
  <img width="230" src=".github/images/qbthrone-byedpi.png" alt="Настройки профиля ByeDPI">
</p>
<p align="center">
  <img width="230" src=".github/images/qbthrone-qwdtt.png" alt="Настройки профиля qWDTT">
  <img width="230" src=".github/images/qbthrone-test.png" alt="Тест стратегий ByeDPI">
</p>

<p align="center"><sub>Скриншоты с Android-эмулятора; имена профилей и адреса — примеры.</sub></p>

qbThrone сохраняет ядро Throne, VPN, маршрутизацию и подписки. Добавлены два
полноценных типа профилей, которые настраиваются в обычном редакторе профиля:

- **ByeDPI** — нативный carrier `ciadpi`, локальный SOCKS, все desync-опции,
  стратегии командной строки и тестер на 60 стратегий.
- **qWDTT** — нативный клиент qWDTT, VK-аккаунт и звонки, TURN-credentials и
  настройки туннеля.

Отдельных plugin APK и второго VpnService нет: оба carrier — локальные SOCKS,
которые использует единственный VPN Throne.

## Требования

- Android 7.0 (API 24) или новее.
- `arm64-v8a` для телефонов, `x86_64` для эмуляторов. `armeabi-v7a` не публикуется.
- Package id: `com.throne.unified`.

## Установка

Скачай APK и `SHA256SUMS` из
[GitHub Releases](https://github.com/mrSYMB/qbThrone/releases). APK подписан
постоянным ключом, поэтому новые версии ставятся поверх старых и сохраняют профили.

При установке из файла Google Play Protect может предложить проверку. Выбери
«Установить всё равно» или ставь через ADB. Версии в Play Store нет.

## Профиль ByeDPI

**Add profile → ByeDPI**, затем карандаш:

- локальный SOCKS-порт;
- режим стратегии: UI settings или command line;
- полный UI-редактор: connections, buffer, TTL, desync HTTP/HTTPS/UDP, method,
  split, fake TTL/SNI/offset, OOB, mixed case, TLS record split, hosts, TFO,
  UDP fake, SACK;
- **Test strategies**: 60 стратегий с результатами по доменам; Apply записывает
  выбранную стратегию прямо в профиль.

Test settings и Domain lists доступны из тестера.

## Профиль qWDTT

**Add profile → qWDTT**, затем карандаш:

- **Server**: адрес, порт, пароль qWDTT-сервера (не пароль VK).
- **VK**: режим авторизации. **VK Teams (no login)** — по умолчанию для новых
  профилей: клиент сам создаёт комнату, вход в VK и ссылка на звонок не нужны.
  **VK account** — классический режим (статус, Sign in to VK, Sign out),
  **Anonymous call hash** — вход по известному звонку.
- **VK calls**: хеши/ссылки, Create VK call, Test call join, статус TURN;
  показываются только в режимах, где нужны.
- **Tunnel**: workers, captcha solver, obfuscation, TURN transport, свой TURN,
  DNS и fallback, опционально RTP-obfs AEAD.
- **Ports**: внутренний и локальный SOCKS5-порты.

TURN-credentials запрашиваются при подключении профиля. В режиме VK Teams кеш
комнат лежит в файлах приложения и переиспользуется, пока не истечёт. VK-сессия
общая; ссылки на звонки и настройки туннеля — у каждого профиля свои.

### Ссылки qWDTT

```
qwdtt://config?name=My%20Server&peer=203.0.113.10:56000&hashes=HASH&workers=8&port=9000&pass=SERVER_PASSWORD
```

```
wdtt://203.0.113.10:56000:56001:9000:SERVER_PASSWORD:VK_HASH
```

`qwdtt:config?...` принимается как алиас. Вставляй ссылки через **Add profile →
Import from clipboard**, открывай как VIEW intent или сканируй QR. Сырые
JSON/Base64 и `.qwdtt`-файлы не поддержаны.

## Обновления

Новые сборки qbThrone ставятся через **About → Check for updates**, профили
сохраняются. Приложение также проверяет обновления каждые 6 часов и при запуске,
и показывает уведомление, когда есть новая версия. Списки стратегий и сайтов
ByeDPI обновляются из Test settings.

## Разработка

Сборка и релизы: [RELEASING.md](RELEASING.md) и
[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md). Исходники доступны в этом
репозитории под GPL-3.0.

## Благодарности

- [Throne](https://github.com/throneproj/Throne) и
  [Throne for Android](https://github.com/throneproj/ThroneForAndroid)
- [SagerNet/sing-box](https://github.com/SagerNet/sing-box)
- [XTLS/Xray-core](https://github.com/xtls/xray-core)
- [romanvht/ByeByeDPI](https://github.com/romanvht/ByeByeDPI) 1.8.2
- qWDTT 1.4.6 / [proxy-turn-vk-android](https://github.com/SpaceNeuroX/proxy-turn-vk-android)

## Лицензия

GPL-3.0. См. [LICENSE](LICENSE).
