# Аудит carrier-слоя: Throne + ByeDPI + qWDTT

Дата: 4 декабря 2026.
Цель: понять, что именно нужно перенести в Throne для полноценных
глобальных экранов ByeDPI/qWDTT, а не только для кнопок в меню.

## Источники

- Throne for Android `v2.1.1`, ядро `throneproj/Throne` ref
  `365c012dad1e2fdf2b5eca311ef3781265128da3`.
- qWDTT `1.4.6` (`SpaceNeuroX/proxy-turn-vk-android`), APK и исходники.
- ByeByeDPI `1.8.2`, репозиторий `romanvht/ByeByeDPI`, commit
  `e0061427e7d1fea14b4178c908c5f8c2d60d8b3f` (26 ноября 2026),
  APK `v.1.8.2` и исходники с сабмодулями. В master уже есть
  пост-релизные исправления `proxytest_strategies.list` от 24 ноября.
- Эмулятор: AVD `unified35`, android-35, google_apis, x86_64.

## 1. Точки интеграции в Throne

Throne уже даёт почти всё, что нужно:

- `outbound/Outbound.kt` — базовый тип профиля.
- `outbound/OutboundFactory.kt` — регистрация типа, схемы ссылок,
  `CONVENTION_CLASSES`.
- `outbound/config/ConfigGenerator.kt` — превращает профиль в JSON sing-box.
- `outbound/config/LocalPorts.kt` — `PortLease` для локальных портов.
- `bg/proto/ProxyInstance.kt` — `launch()`/`close()` вокруг старта ядра.
- `bg/VpnService.kt` — единственный VpnService; здесь же пришлось исключить
  собственный UID из tun, иначе carrier-сокеты зацикливаются.
- `ui/profile/BindingSettingsActivity.kt` — готовый экран настроек по XML.
- `ui/profiles/ProfileImports.kt`, `ProfileSettingsRouter.kt`,
  `res/menu/add_profile_menu.xml` — регистрация нового типа в UI.

Текущая реализация уже добавлена в форк:

- `outbound/types/ByeDpi.kt`
- `outbound/types/Qwdtt.kt`
- `bg/carrier/CarrierRuntime.kt`
- `ui/profile/ByeDpiSettingsActivity.kt`
- `ui/profile/QwdttSettingsActivity.kt`
- `jniLibs/{arm64-v8a,x86_64}/libbyedpi.so`
- `jniLibs/{arm64-v8a,x86_64}/libclient.so`

Проверено на эмуляторе: ByeDPI-профиль, VPN, локальный SOCKS 1082,
Chrome через ByeDPI открыл `example.com`. qWDTT: профиль и процесс
компилируются, экран открывается; реальный VK-туннель не проверялся.

## 2. ByeDPI

### Нативная часть

`libbyedpi.so` экспортирует JNI:

- `Java_io_github_romanvht_byedpi_core_ByeDpiProxy_jniStartProxy`
- `Java_io_github_romanvht_byedpi_core_ByeDpiProxy_jniStopProxy`

`jniStartProxy` передаёт argv в `ciadpi main()`. Первый аргумент обязан быть
`ciadpi`. `jniStopProxy` делает `shutdown(server_fd)`; вызов `startProxy`
блокирующий, поэтому его держат в отдельном потоке.

Проверено readelf: зависимости только `libandroid/liblog/libm/libdl/libc`,
`libhev-socks5-tunnel.so` для proxy-режима не требуется.

### Модель настроек

В ByeByeDPI есть два режима:

1. **UI settings** (`ByeDpiProxyUIPreferences`):
   - ip/port, max connections, buffer size;
   - desync HTTP/HTTPS/UDP;
   - метод: `None/Split/Disorder/OOB/DISOOB/Fake`;
   - split position, split at host;
   - fake TTL/SNI/offset, OOB char;
   - mixed case, remove spaces;
   - TLS record split;
   - hosts blacklist/whitelist;
   - TCP Fast Open, drop SACK, UDP fake count.
2. **CMD settings** (`ByeDpiProxyCmdPreferences`):
   - произвольная строка аргументов;
   - поддержка `{list:name}` для подстановки доменных списков;
   - `--ip`/`--port` добавляются, если их нет в строке.

Дефолт command mode: `-o1 -a1 -r-5+se`.
Есть история команд в SharedPreferences (`byedpi_cmd_args`).

### Тестер стратегий

`TestService` делает так:

1. Загружает список стратегий из `assets/proxytest_strategies.list`
   (в текущем master 60 строк, `{sni}` заменяется на выбранный SNI).
2. Загружает активные домены из `DomainListUtils` (файлы
   `proxytest_*.sites`).
3. Для каждой строки:
   - собирает `ciadpi` args;
   - поднимает `NativeEngine` в proxy-режиме на локальном порту;
   - ждёт старт;
   - проверяет сайты через `SiteCheckUtils` с конкурентностью/таймаутом;
   - записывает `StrategyResult` (success/total по каждому сайту);
   - останавливает движок.
4. Результаты сохраняет в `proxy_test_results.json`, показывает в UI,
   по нажатию применяет команду в `byedpi_cmd_args`.

Для Throne это переносится без VpnService: тестеру нужен только локальный
SOCKS, а не VPN. `CarrierRuntime`/`ByeDpiProxy` уже умеют его поднимать;
нужен отдельный `ByeDpiTestService`/ViewModel и `SiteCheck` на OkHttp.

### Что добавить в Throne

- Глобальный `ByeDpiSettings` store: UI/CMD режим, все поля UISettings,
  SNI, тестовые домены, история.
- Экран настроек: поля + пресеты + редактор команды.
- Экран тестера: список стратегий, прогресс, результаты, «применить».
- В профиле ByeDPI: «использовать глобальную стратегию» или override.

## 3. qWDTT

### Клиент и режимы

`libclient.so` — Go-бинарник, запускается как отдельный процесс из
`nativeLibraryDir` (qWDTT-приложение делает именно так). Для Throne:

- `-mode socks -socks 127.0.0.1:<socksPort>`
- `-listen 127.0.0.1:<internalPort>`
- `-peer <server>:<port>`
- `-vk <hashes>`
- `-n <workers>`
- `-password <serverPassword>`
- `-vk-auth account|anonymous`
- `-vk-creds-file <path>` (account mode)
- `-account-per-hash <1..10>`
- `-obfs audio|video`
- `-turn-transport tcp|udp`
- `-go-dns <profile>`
- `-device-id <ANDROID_ID>`
- `-notls` для direct-режима

`CarrierRuntime.startQwdtt` запускает процесс, ждёт `socksPort`, читает
stdout в лог, останавливает `destroy()`. В текущем форке account mode
требует готовый `vk_turn_creds.json`, иначе процесс не стартует.

### VK auth flow в qWDTT

Ключевые файлы:

- `VkAuthWebViewManager.kt` — основной менеджер, WebView/Compose-активити.
- `VkApiJoin.kt` — быстрый вход через API.
- `VkCallLiveness.kt` — проверка, жив ли звонок.
- `VkCallHashGenerator.kt` — создание новых звонков.
- `VkCaptchaProfile.kt`, `UserAgentGenerator.kt`, `VkWebViewCookies.kt`.

Поток `authenticateAll(context, hashes)`:

1. Нормализует хеши, убирает дубли.
2. Если есть cookie сессии VK:
   - для всех хешей параллельно (до 4) вызывает `VkApiJoin.join`.
3. Для оставшихся:
   - если сессии нет — открывает WebView-логин;
   - если сессия есть — проверяет звонок через `VkCallLiveness`;
   - при `Ended` — пропускает звонок;
   - при `Alive/Unknown` — пробует headless WebView (22 с);
   - при неудаче и `allowInteractive` — открывает видимый WebView.
4. Возвращает `Map<hash, VkTurnCreds>`.
5. `writeCredsFile` пишет `filesDir/vk_turn_creds.json` формата:
   `{"hashes":{"<hash>":{"u":"...","p":"...","urls":["turn:..."]}}}`.

`VkApiJoin.join` (быстрый путь):

1. `messages.getCallToken` с access_token VK.
2. `auth.anonymLogin` на `calls.okcdn.ru` с `session_data` v3.
3. `vchat.joinConversationByLink` с `joinLink`, `session_key`.
4. Из ответа берётся `turn_server` (`username`, `credential`, `urls`).

Access token берётся из cookie через `login.vk.ru/?act=web_token`
(`VkCallLiveness.webToken`), с fallback на OAuth WebView.
Если API не сработал — WebView грузит `vk.ru/call/join/<hash>`,
инжектит JS, ловит `turn_server` из сетевых ответов/`RTCPeerConnection`,
и возвращает creds.

Создание новых ссылок (`VkCallHashGenerator`):

1. Получает access token.
2. `calls.start` (до 4 подряд, пауза 3 с; при `Internal server error` —
   retry 5/10/20 с).
3. Возвращает `join_link`, из него — hash.

### Что нужно портировать

Минимальный набор для одного APK:

- `VkTurnCreds` data class.
- `VkAuthWebViewManager` (можно урезать Compose-UI и логгинг).
- `VkAuthActivity` (WebView + капча/логин).
- `VkApiJoin`, `VkCallLiveness`, `VkCallHashGenerator`.
- `VkCaptchaProfile`, `UserAgentGenerator`, `VkWebViewCookies`.
- Замены зависимостей:
  - `TunnelManager.addVkAuthLog` -> `Logs`.
  - `NotificationHelper` -> Throne notification/foreground.
  - `MainActivity.isForeground/currentActivity` -> lifecycle Throne.
  - `AppDnsResolver` -> OkHttp/Throne DNS.
  - `SettingsStore` -> новый `QwdttSettings`.

Оценка: это самый большой кусок, но он локализован в пакете `vk`.
WebView-логин и капча — не «магия»: всё уже написано, нужно аккуратно
перенести и заменить зависимости.

## 4. Предлагаемая модель настроек

Глобальные значения (раздел Carriers):

- **ByeDPI**: режим UI/CMD, стратегия, SNI, тестовые сайты, таймауты,
  история, порт по умолчанию.
- **qWDTT**: VK-аккаунт, access token/cookies, дефолтные workers, obfs,
  TURN transport, DNS, creds-файл, диагностика.

Профильные значения:

- ByeDPI: serverPort/strategy override.
- qWDTT: peer, password, hashes, workers/obfs override.

Правило: пустое поле = «наследовать глобальное»; заполненное = override.
Так не будет двух источников истины.

## 5. Порядок работ

1. **VK auth** — портировать `vk`-пакет и creds; без него qWDTT не
   работает в одном APK.
2. **ByeDPI settings + tester** — UI-поля, CMD-режим, 26 стратегий,
   SiteCheck, результаты, «применить».
3. **Carriers hub** — раздел в drawer, карточки ByeDPI/qWDTT,
   глобальные настройки и наследование.
4. **Полировка** — диагностика, логи, импорт/экспорт, шифрование creds.

## 6. Что проверено, а что нет

Проверено:

- Throne собирается, запускается на эмуляторе.
- ByeDPI JNI грузится, SOCKS 1082 слушает, sing-box подключается,
  Chrome открывает `example.com`.
- qWDTT-профиль и экран настроек собираются и открываются.

Не проверено:

- qWDTT end-to-end с VK-аккаунтом и FI-сервером.
- Перенос `VkAuthWebViewManager`/капчи в Throne.
- Полный набор стратегий ByeDPI на реальных операторах.
- Поведение на физическом Pixel.

Эти пункты — не «если», а конкретный объём следующего этапа.

## 7. Модель плагинов NekoBox (проверено по исходникам)

NekoBox `1.4.2`, commit `5768494d8ae3c74a057bb6d46c0f8dc071b0d821`
(архивирован 9 февраля 2026). Throne — форк NekoBox, поэтому эту модель
можно перенести почти напрямую.

Плагин — **отдельный APK с нативным исполняемым файлом**, без AIDL.
Контракт:

- APK содержит `ContentProvider` с `exported=true` и action
  `io.nekohasekai.sagernet.plugin.ACTION_NATIVE_PLUGIN`;
- в `meta-data`:
  - `io.nekohasekai.sagernet.plugin.id` = `naive-plugin`;
  - `io.nekohasekai.sagernet.plugin.executable_path` = `libnaive.so`;
- сам бинарник лежит в `jni/<abi>/libnaive.so` плагина;
- базовое приложение находит провайдера через
  `PackageManager.queryIntentContentProviders` или `PackageCache`;
- `PluginManager.init` берёт `nativeLibraryDir` плагина, путь из metadata,
  проверяет `canExecute()` и возвращает абсолютный путь;
- базовое приложение запускает этот бинарник как отдельный процесс,
  передавая ему сгенерированный конфиг;
- для Naive конфиг содержит `listen: socks://127.0.0.1:<port>`; база
  добавляет SOCKS-outbound на этот порт и дальше не знает про протокол.

UX в NekoBox:

- при импорте профиля, требующего плагин, `MainActivity.missingPlugin`
  показывает диалог «Missing Plugin» с кнопкой `DOWNLOAD`;
- кнопка открывает второй диалог: Play Store / F-Droid / Download;
- «Download» открывает ссылку в браузере/кастомном табе, а не скачивает
  и не ставит APK автоматически;
- после установки плагина профиль работает без перезапуска базы.

Для нашей задачи это означает:

- ByeDPI можно оформить как плагин с `ciadpi`-исполняемым файлом и
  metadata; UI стратегий/тестера — либо в плагине, либо в базе;
- qWDTT — плагин с `libclient.so` и metadata; VK-auth UI можно оставить
  в плагине отдельной Activity, а база будет запускать её по Intent;
- база получает plugin registry, process manager и SOCKS-outbound;
- обновление плагина — отдельный APK, база не меняется.

Это ближе к нашему сценарию, чем комбайн: не нужно портировать VK-auth
в Throne и можно обновлять ByeDPI/qWDTT независимо.
