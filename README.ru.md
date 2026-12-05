<div align="center">

# qbThrone

**Неофициальный форк Throne с нативными профилями ByeDPI и qWDTT**

[![Release](https://img.shields.io/github/v/release/mrSYMB/qbThrone?style=flat-square&label=release&color=2F80ED)](https://github.com/mrSYMB/qbThrone/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/mrSYMB/qbThrone/total?style=flat-square&logo=github&label=downloads)](https://github.com/mrSYMB/qbThrone/releases)
[![Stars](https://img.shields.io/github/stars/mrSYMB/qbThrone?style=flat-square&logo=github&label=stars)](https://github.com/mrSYMB/qbThrone/stargazers)
[![License](https://img.shields.io/github/license/mrSYMB/qbThrone?style=flat-square&color=6E7781)](LICENSE)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#требования)

[English](README.md) · [Русский](README.ru.md)

</div>

> qbThrone не связан с проектом Throne. Throne распространяется под GPL-3.0;
> форк сохраняет ту же лицензию. Все заслуги за оригинальный клиент, ядро,
> маршрутизацию и подписки принадлежат авторам Throne/SagerNet.

<p align="center">
  <img width="230" src=".github/images/qbthrone-main.png" alt="Главный экран qbThrone">
  <img width="230" src=".github/images/qbthrone-byedpi.png" alt="Настройки профиля ByeDPI">
</p>
<p align="center">
  <img width="230" src=".github/images/qbthrone-qwdtt.png" alt="Настройки профиля qWDTT">
  <img width="230" src=".github/images/qbthrone-test.png" alt="Тест стратегий ByeDPI">
</p>

<p align="center"><sub>Скриншоты с Android-эмулятора; имена профилей и адреса — примеры.</sub></p>

qbThrone сохраняет ядро Throne, VPN, маршрутизацию и подписки и добавляет два
полноценных типа профилей, которые настраиваются прямо в обычном редакторе
профиля (карандаш на карточке):

- **ByeDPI** — нативный carrier `ciadpi`, локальный SOCKS, все desync-опции,
  стратегии командной строки и тестер на 60 стратегий.
- **qWDTT** — нативный клиент qWDTT, работа с VK-аккаунтом и звонками,
  TURN-credentials и настройки туннеля внутри профиля.

Отдельных plugin APK и второго VpnService нет. Оба carrier работают как
локальные SOCKS-сервисы, которые использует единственный VPN Throne.

## Требования

- Android 7.0 (API 24) или новее.
- `arm64-v8a` для телефонов и `x86_64` для эмуляторов. `armeabi-v7a` не
  публикуется: нативные carrier не собраны под 32 бита.
- Package id: `com.throne.unified` (debug-сборки — `.debug`).

## Установка

Скачай APK и `SHA256SUMS` из
[GitHub Releases](https://github.com/mrSYMB/qbThrone/releases). APK подписан
постоянным release-ключом, поэтому новые версии ставятся поверх старых без
удаления и потери профилей.

При установке из файла Google Play Protect может предложить проверку. qbThrone
не может её отключить; выбирай «Установить всё равно» или ставь через ADB/свой
установщик. Версии в Play Store нет.

## Профиль ByeDPI

Создай **Add profile → ByeDPI** и открой карандаш:

- локальный SOCKS-порт;
- режим стратегии: UI settings или command line;
- полный UI-редактор: max connections, buffer, TTL, desync HTTP/HTTPS/UDP,
  method, split, fake TTL/SNI/offset, OOB byte, mixed case, TLS record split,
  hosts, TCP Fast Open, UDP fake, SACK;
- **Test strategies**: запускает 60 встроенных стратегий по выбранным спискам
  доменов, показывает детали по каждому домену и применяет выбранную стратегию
  прямо в профиль (`mode=cmd`, `args`).

В тестере также есть Test settings (задержка, запросы, параллельность, таймаут,
fake SNI, списки доменов, свой список стратегий) и Domain lists
(выбор, добавление, обновление, сброс).

## Профиль qWDTT

Создай **Add profile → qWDTT** и открой карандаш:

- **Server**: адрес, порт и пароль qWDTT-сервера (не пароль VK).
- **VK account**: статус, Sign in to VK (WebView), Sign out.
- **VK calls**: хеши/ссылки звонков, Create VK call (создаёт, копирует и
  добавляет хеш в профиль), Test call join, статус TURN credentials.
- **Tunnel**: workers per link/hash, account или anonymous, obfuscation,
  TURN transport, свой TURN-сервер, DNS для VK, DNS fallback, опционально
  RTP-obfs AEAD вместо DTLS.
- **Ports**: внутренний порт qWDTT и локальный SOCKS5-порт.

TURN-credentials запрашиваются автоматически при подключении. VK-сессия общая
для всех qWDTT-профилей, а ссылки на звонки и настройки туннеля — у каждого свои.

### Ссылки qWDTT

Поддерживаются форматы оригинального qWDTT:

```
qwdtt://config?name=My%20Server&peer=203.0.113.10:56000&hashes=HASH&workers=8&port=9000&pass=SERVER_PASSWORD
```

Legacy WDTT:

```
wdtt://203.0.113.10:56000:56001:9000:SERVER_PASSWORD:VK_HASH
```

`qwdtt:config?...` принимается как алиас. Ссылку можно вставить через
**Add profile → Import from clipboard**, открыть как внешний VIEW intent или
отсканировать QR. Сырые JSON/Base64 и файлы `.qwdtt` пока не поддержаны.

## Как идёт трафик

```
VpnService Throne → sing-box → 127.0.0.1:<локальный SOCKS>
  → libciadpi.so (ByeDPI) или libclient.so (qWDTT) → удалённая сторона
```

У qWDTT удалённая сторона — TURN-ретранслятор VK, ведущий к qWDTT-серверу;
у ByeDPI — обычная сеть с выбранной desync-стратегией.

## Обновления

Встроенный updater проверяет релизы в этом репозитории и устанавливает новый APK.
Релизы собираются и публикуются вручную; GitHub Actions намеренно не используются.

Пока репозиторий приватный, updater не может достучаться до GitHub. После
публикации первого релиза обновления работают через **About → Check for updates**.

Списки стратегий и сайтов ByeDPI уже можно обновлять из Test settings.
Версионируемые data-обновления и бейджи на профилях запланированы; они не будут
требовать нового APK.

## Сборка

Требования:

- JDK 17;
- Android SDK с build-tools 35.0.1 и platform 36;
- Android NDK r28b;
- Go 1.27.x (для ThroneCore);
- Python 3 для release-ассетов.

`local.properties`:

```properties
sdk.dir=C:\\AndroidSdkTv
```

ThroneCore и схема sing-box генерируются из `throneproj/Throne` по
`THRONE_CORE_REF` из `nb4a.properties`. Точные шаги —
в `.github/actions/throne-core/action.yml`; результат
(`app/libs/ThroneCore.aar` и `app/src/main/assets/schema/sing-box.json`)
игнорируется git.

Debug APK:

```bash
./gradlew :app:assembleDebug
```

Release и подготовка ассетов (Windows):

```powershell
.\buildScript\local_release.ps1 stable
```

Скрипт запускает `:app:assembleOssRelease`, затем
`buildScript/release_assets.py`, который кладёт APK, `SHA256SUMS` и
`qbthrone-update.json` в `dist/`. Инструкция по ручному релизу и правилам
версий — в [RELEASING.md](RELEASING.md).

## Нативные компоненты

- Движок ByeDPI: [romanvht/ByeByeDPI](https://github.com/romanvht/ByeByeDPI)
  1.8.2, commit `e006142` (`libciadpi.so`).
- Клиент qWDTT: qWDTT 1.4.6 (`libclient.so`) из проекта qWDTT /
  [proxy-turn-vk-android](https://github.com/SpaceNeuroX/proxy-turn-vk-android).
- Ядро Throne: [throneproj/Throne](https://github.com/throneproj/Throne) на
  зафиксированном ref, без изменений.

## Благодарности

- [Throne](https://github.com/throneproj/Throne) и
  [Throne for Android](https://github.com/throneproj/ThroneForAndroid)
- [SagerNet/sing-box](https://github.com/SagerNet/sing-box)
- [XTLS/Xray-core](https://github.com/xtls/xray-core)
- [romanvht/ByeByeDPI](https://github.com/romanvht/ByeByeDPI)
- Авторы qWDTT / `proxy-turn-vk-android`

## Лицензия

GPL-3.0. См. [LICENSE](LICENSE).
