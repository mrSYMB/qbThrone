# qbThrone — заметки по разработке

Один APK на базе Throne Mobile со встроенными ByeDPI и qWDTT: настройки,
подбор стратегий, VK-авторизация и диагностика. Отдельные plugin APK не нужны.
Неофициальный форк; package id `com.throne.unified`, отображаемое имя `qbThrone`.

## Что изменено

### ByeDPI

- `outbound/types/ByeDpi.kt` — outbound-тип `byedpi`; для sing-box это обычный
  SOCKS5 на `127.0.0.1:<порт>`. Все настройки стратегии — поля профиля.
- `bg/carrier/byedpi/ByeDpiStore.kt` — только параметры тестера и история;
  рабочая стратегия берётся из профиля.
- `ByeDpiArgsBuilder.kt` — сборка argv `ciadpi` из UI-настроек профиля или из
  командной строки, с разбором кавычек и проверкой уже заданных `--ip/--port`.
- `ByeDpiAssets.kt` — списки стратегий и сайтов из assets с обновлением по сети
  (`raw.githubusercontent.com/romanvht/ByeByeDPI`), без релиза APK.
- `ByeDpiSiteLists.kt` — встроенные и пользовательские списки доменов,
  выбранные списки, скрытие, ручное добавление и выбор для теста.
- `ByeDpiTestRunner.kt` — тестер: поднимает `ciadpi` на свободном порту,
  проверяет домены выбранных списков через локальный SOCKS, подставляет
  `{sni}` из настроек, собирает результат по каждому домену.
- `res/xml/byedpi_preferences.xml` — редактор профиля (карандаш): имя, локальный
  порт, режим UI/Command line, аргументы, полный набор desync-опций (split, fake,
  OOB, mixed case, TLS record split, hosts, TFO, UDP fake, SACK), Test strategies.
- `ByeDpiSettingsActivity` — профиль ByeDPI: при смене режима поле аргументов и
  UI-категория переключаются; для нового профиля тест недоступен до сохранения.
- `ByeDpiTestActivity` — карточки стратегий, прогресс-бары, счёт `/32`,
  раскрываемые детали по доменам, Copy log, шестерёнка Test settings.
  Apply пишет выбранную стратегию прямо в этот профиль и помечает строку Applied;
  после возврата редактор профиля перезагружается.
- `ByeDpiTestSettingsActivity` — задержка, запросы, параллельность, таймаут,
  SNI фейк-пакетов, списки доменов, свой список стратегий.
- `ByeDpiSiteListsActivity` — карточки списков доменов с чекбоксами, Add list,
  Refresh, Reset lists, Edit/Copy/Delete.
- Глобального раздела Carriers и общих стратегий больше нет: каждый профиль
  самодостаточен.

### qWDTT

- `outbound/types/Qwdtt.kt` — профиль qWDTT: сервер, пароль, VK-хеши, воркеры,
  режим авторизации, obfs, TURN-транспорт, кастомный TURN, DNS и fallback,
  локальные порты, SOCKS5-авторизация.
- Ссылки qWDTT: поддержан формат оригинала
  `qwdtt://config?name=&peer=&hashes=&workers=&port=&pass=`
  (и алиас `qwdtt:config?...`), а также legacy
  `wdtt://<server>:<dtls_port>:<wg_port>:<local_port>:<password>:<vk_hash>`.
  Ссылка импортируется через Add profile → Import from clipboard, share/VIEW
  intent или QR (тот же парсер). JSON/base64 и `.qwdtt`-файлы пока не поддержаны.
- `res/xml/qwdtt_preferences.xml` — редактор профиля (карандаш) по категориям:
  Server, VK account, VK calls, Tunnel, Ports.
- Внутри профиля qWDTT:
  - Server: адрес, порт, пароль сервера (не VK).
  - VK account: статус, Sign in to VK (WebView), Sign out. Сессия VK общая для
    всех qWDTT-профилей, но вход/выход доступны из каждого профиля.
  - VK calls: список хешей/ссылок, Create VK call (создаёт, копирует и добавляет
    хеш в профиль), Test call join (проверяет вход и показывает TURN-серверы),
    статус TURN credentials.
  - Tunnel: workers per link/hash, auth mode, obfs, TURN transport, Custom TURN,
    DNS for VK, DNS fallback, RTP obfs AEAD.
  - Ports: internal qWDTT port и SOCKS5 port.
- `bg/carrier/qwdtt/vk/` — портированный VK-стек:
  - `VkSession.kt` — cookies, `web_token`, кеш access token, `stripVkUrl`,
    `VkApiJoin` (messages.getCallToken → auth.anonymLogin →
    vchat.joinConversationByLink) и `VkCallCreator` (calls.start);
  - `VkCredsProvider.kt` — входит в звонки по API, пишет
    `files/vk_turn_creds.json`, кеширует на 3 минуты, отдаёт только живые звонки;
  - `VkLoginActivity.kt` — WebView-вход в VK; после появления `remixsid`
    получает web-token и сохраняет его.
- `CarrierRuntime.startQwdtt` сам готовит TURN credentials для account mode,
  подставляет живой список хешей и передаёт `-vk-creds-file`.
- Глобального экрана qWDTT и раздела Carriers больше нет: авторизация, звонки,
  сервер и все настройки живут в профиле. Режим всегда SOCKS5 внутри Throne —
  это транспорт qWDTT, а VPN поднимает Throne.

### Общее

- `bg/carrier/CarrierPlan.kt` — находит все carriers, которые может дозвонить
  конфиг: выбранный профиль, hop'ы chain и профили из активного route.
- `CarrierRuntime` запускает несколько carriers сразу, проверяет конфликты
  loopback-портов и держит watchdog, который пишет в лог неожиданную смерть
  процесса.
- `VpnService` исключает собственный UID из tun, чтобы сокеты carriers не
  зацикливались обратно в VPN.
- Настройки ByeDPI и qWDTT находятся в редакторе соответствующего профиля
  (карандаш на карточке); отдельного раздела Carriers в Settings больше нет.

## Сборка

```powershell
Set-Location C:\Users\Vladislav\Desktop\Servers\throne-unified
.\gradlew.bat :app:assembleDebug --no-daemon --console=plain
.\buildScript\local_release.ps1 stable
```

- Package id: `com.throne.unified` (debug — `com.throne.unified.debug`).
- Отображаемое имя: `qbThrone`; версия форка — `2.1.2-qb.4`.
- GitHub Actions **не используются**: release собирается локально и вручную
  загружается в GitHub Releases. Подробности — `RELEASING.md`.
- Release подписывается постоянным ключом из `keystore/throne-unified-release.jks`;
  пароли лежат в локальном `keystore.properties` и не должны попадать в архив/репозиторий.
- Release APK: `app/build/outputs/apk/oss/release/qbThrone-2.1.2-qb.4-arm64-v8a.apk`
  (или `...-x86_64.apk` для эмулятора). Публикуются только arm64-v8a и x86_64.
- `buildScript/local_release.ps1` складывает APK, `SHA256SUMS` и
  `qbthrone-update.json` в `dist/`.

## Проверено на эмуляторе

- AVD `unified35`, android-35, google_apis, x86_64.
- ByeDPI-профиль: VPN поднимается, Chrome открывает `https://example.com`;
  стратегия берётся из полей профиля.
- В редакторе ByeDPI: переключение UI/Command line скрывает UI-опции и
  выключает поле аргументов; в режиме UI профиль подключается с UI-опциями.
- Тестер стратегий запускается из профиля, проходит по 60 стратегиям и
  показывает результаты по доменам.
- Apply в тестере пишет стратегию прямо в профиль (mode=cmd, args), помечает
  строку Applied; после возврата редактор профиля перезагружается и показывает
  новую стратегию.
- Тест использует выбранные списки доменов (по умолчанию GoogleVideo и YouTube,
  13 + 19 = 32 домена) и подставляет `{sni}` из настроек (`-n "google.com"`).
- Test settings и Domain lists доступны из тестера: задержка, запросы,
  параллельность, таймаут, SNI, списки доменов, свой список стратегий,
  Add/Refresh/Reset/Edit/Copy/Delete.
- Обновление списков с GitHub работает: файлы в `files/byedpi` перезаписаны.
- Chain-профиль с hop ByeDPI: CarrierRuntime находит hop, поднимает его,
  VPN подключается, Chrome открывает `https://example.com`.
- qWDTT-профиль: в редакторе есть Server, VK account, VK calls, Tunnel, Ports.
  VK-статус и Sign in to VK открывают WebView прямо из профиля; Sign out
  очищает сессию и creds.
- Create VK call создаёт звонок, копирует ссылку и добавляет хеш в поле профиля;
  Test call join проверяет вход и показывает TURN-серверы.
- qWDTT-профиль без VK-сессии/хешей даёт понятную ошибку при Connect;
  глобального экрана Carriers больше нет.
- **qWDTT end-to-end проверен на реальном Pixel 5** (qb.3): после входа в VK
  профиль FI подключился, трафик пошёл, выход Finland, HTTP 286 ms.
  Сработали web_token → getCallToken → anonymLogin → join → TURN → libclient.

## Ограничения

- In-app updater настроен на `mrSYMB/qbThrone`, но репозиторий пока private:
  GitHub API/raw недоступны, поэтому проверка обновлений заработает после
  открытия репозитория и загрузки первого Release.
- `PortLease` не выделяет порты автоматически: при двух carriers с одинаковым
  портом выводится ошибка с именами профилей.
- Тестер стратегий на эмуляторе показывает низкий процент успеха; это ожидаемо
  без реального обхода и зависит от сети.
