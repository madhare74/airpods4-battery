# AGENTS.md — правила проекта airpods4-battery

Репозиторий: https://github.com/madhare74/airpods4-battery (публичный, владелец `madhare74`, ветка `main`).
Локальная папка: `D:\MultiTool\HomeChats\Chat-49\airpods4-battery`.

## Что это за проект

Android-приложение «AirPods Battery» для Samsung Galaxy S24 Ultra (Android 17): показывает заряд AirPods 3, AirPods 4 и AirPods 4 ANC — левого наушника, правого наушника и зарядного кейса.

## Концепция (не нарушать без явной просьбы пользователя)

- **Только по запросу.** Никаких фоновых служб, foreground service, постоянных уведомлений, будильников, WorkManager и автозапуска.
- Данные берутся только при открытии приложения (сканирование до 15 секунд, при находке завершается через 0,7 с) или при нажатии кнопки обновления на виджете.
- Виджет 4×1 хранит последние сохранённые цифры и сам не обновляется. На виджете есть кнопка-стрелка «тихое обновление»: `QuickScanActivity` — прозрачное окно с маленькой карточкой, сканирует 2–6 секунд, сохраняет результат, обновляет виджет и закрывается. Это обычная Activity, не служба.
- Долгий тап по виджету принадлежит лаунчеру Samsung, поэтому кнопка обновления — отдельный элемент на виджете.
- Разрешения: только `BLUETOOTH_SCAN` (с `neverForLocation`) и `BLUETOOTH_CONNECT`. Геолокация, интернет, уведомления не запрашиваются.

## Два пути получения заряда

1. **Прямое подключение AAP (основной, с v2.0, исправлено в v2.0.1).** Если есть сопряжённые classic-устройства с именем, содержащим «AirPods», приложение открывает BR/EDR L2CAP CoC сокет на PSM `0x1001` и шлёт handshake + notification enable + InitExt, затем читает сообщения: батарея (команда `0x0004`, точность 1%), ear detection (`0x0006`), bud role (`0x0008`), information (`0x001D`, номер модели). Сокет закрывается сразу после чтения — никаких фоновых соединений. Код: `scan/AapBatteryClient.kt`, чистый разбор: `protocol/AapProtocol.kt`.
   - **Важно про сокет:** публичный `BluetoothSocketSettings` (API 36+) поддерживает только LE PSM 128..255 и PSM `0x1001` отклоняет. Поэтому используется скрытый метод `BluetoothDevice.createInsecureL2capSocket(int)` через `l2cap/HiddenApiBypass.kt` (`setExemptions("Landroid/bluetooth/")`), как в CAPod. Файлы `l2cap/ArtMirror.kt`, `l2cap/NeverCall.java`, `l2cap/HiddenApiBypass.kt` — из LSPosed/AndroidHiddenApiBypass (Apache 2.0), не менять без причины.
   - Ошибки создания сокета возвращать текстом в `AapReadResult.note` (видно в диагностике).
   - В v2.0.2 сокет открылся, но AirPods не прислали батарею за 3,5 с. Сейчас окно чтения 6 с, после ConnectResponse (status=0) повторно отправляются NOTIFY_1/NOTIFY_2, а в note при неудаче пишется сводка: число ответов, разобранные кадры (`ConnectResp`, `Msg(cmd=0x0004,len=..)`, `Disconnect`), причина завершения (таймаут / поток закрыт / обрыв чтения).
2. **BLE-реклама (запасной).** Если AAP недоступен (Android < 17, нет сопряжённых AirPods, сокет не открылся) — обычный BLE-скан рекламы Apple.

## Протокол BLE-рекламы

- Источник данных — BLE-реклама Apple: Company ID `0x004C`, сообщение Proximity Pairing (тип `0x07`, длина 25 байт), префикс payload `0x01`, байты идут подряд от offset 2 (несколько сообщений в одном пакете — цикл).
- Коды моделей: AirPods 3 — `0x1320`, AirPods 4 — `0x1920`, AirPods 4 ANC — `0x1B20`. Формат у всех одинаковый.
- Заряд в открытой части — шаг 10%: полубайт `0..10` → 0..100%, `15` = нет данных, `>10` → 100%.
- `byte[5]`: старший полубайт — флаги (bit0/bit1 — зарядка наушников с учётом flip, bit2 — зарядка кейса), младший — заряд кейса.
- Если bit5 в `status` (`byte[3]`) не выставлен, полубайты заряда и биты зарядки «перевёрнуты» (left/right меняются местами).
- Признак `15` в заряде кейса не затирает последнее известное значение (см. `ScanAccumulator`).
- Точные 1% в зашифрованном блоке не используем (нужен ключ из iCloud).
- Разбор сверен с CAPod: https://github.com/d4rken-org/capod (тестовые пакеты взяты оттуда).

## Стек и версии

- AGP `9.5.3` (встроенный Kotlin: плагин `org.jetbrains.kotlin.android` НЕ подключать), Gradle `9.9.4`, Kotlin / compose-плагин `2.5.0`.
- Compose BOM `2026.12.00` (Compose 1.13.x), `activity-compose 1.13.0`, JUnit 4.13.2.
- `compileSdk` — 37.1, задаётся блоком (просто `compileSdk = 37` недостаточно, Compose 1.13 требует 37.1):
  ```kotlin
  compileSdk {
      version = release(37) {
          minorApiLevel = 1
      }
  }
  ```
- `targetSdk = 37`, `minSdk = 31`, Java 17.
- Версии зависимостей — только в `gradle/libs.versions.toml`.

## Сборка и CI

- Сборка идёт в GitHub Actions: `.github/workflows/android.yml` на push в `main` и вручную (`workflow_dispatch`).
- Шаги: `./gradlew testDebugUnitTest` → `./gradlew assembleDebug` → артефакт → релиз через `gh release` (`GH_TOKEN`).
- Локально на этой машине JDK/Android SDK нет; проверка — только через Actions: `gh run watch <id> --repo madhare74/airpods4-battery --exit-status`.
- `gradlew` в индексе git должен иметь режим `100755` (`git update-index --chmod=+x gradlew`); переводы строк — `.gitattributes` (`gradlew` LF, `*.bat` CRLF).
- Релиз сейчас привязан к тегу `v2.0.2` в workflow. При выпуске новой версии: поднять `versionCode`/`versionName` в `app/build.gradle.kts` и поменять тег/название релиза в `.github/workflows/android.yml`.
- APK отдаётся пользователю только как asset релиза: https://github.com/madhare74/airpods4-battery/releases/latest

## Сканер BLE (важно)

- Аппаратный `ScanFilter` не использовать: `startScan(emptyList(), settings, callback)`, фильтрация по Company ID `0x004C` в коде. На Samsung офлоад-фильтр/батчинг теряет или задерживает пакеты AirPods (v1.0.0 не находила AirPods 3 именно из-за этого).
- Обрабатывать оба колбэка: `onScanResult` и `onBatchScanResults`.
- Пока идёт скан, каждые 400 мс вызывать `flushPendingScanResults(callback)` (в try/catch).
- В `ScanDiagnostics` копить: всего BLE-результатов, пакетов Apple, распознанных, до 6 уникальных пакетов Apple (hex + адрес + RSSI + счётчик), счётчики типов сообщений Apple (`appleTypeCounts`), до 8 устройств, список сопряжённых classic-устройств, код `onScanFailed`.
- При «не найдены» показывать карточку «Диагностика» с кнопкой копирования отчёта и подсказкой про включённую геолокацию (на Samsung она может требоваться без разрешения на геолокацию). Кнопка «Скопировать» — в шапке карточки; главный экран обязательно прокручиваемый (`verticalScroll`), без `Spacer(weight)` внутри прокрутки.

## Правила кода

- Пакет `ru.airpodsbattery.app`: `model/` — данные, `protocol/` — чистый Kotlin-парсер без Android-зависимостей, `scan/` — сканер и состояние, `data/` — SharedPreferences, `ui/` — Compose, `widget/` — RemoteViews.
- Весь пользовательский текст интерфейса — на русском языке.
- Парсер (`AirPodsParser`) не должен зависеть от Android SDK, чтобы работать в JVM-тестах.
- Изменения парсеров сопровождать тестами: `AirPodsParserTest.kt` (6 тестов на реальных BLE-пакетах) и `AapProtocolTest.kt` (5 тестов на AAP-команды).
- UI: тёмная тема, цвета и скругления — из `ui/Theme.kt`, без сторонних библиотек иконок и картинок.
- Не добавлять сеть, аналитику, рекламу, лишние разрешения.
- Сообщения коммитов — по-английски, коротко, по сути изменения.

## Известные особенности

- У пользователя (S24 Ultra, Android 17, AirPods 3 A2564) BLE-реклама `0x07` от AirPods вообще не приходит — телефон видит только чужие `0x12`/`0x10`. Поэтому основной рабочий путь — AAP напрямую; BLE-скан оставлен для других телефонов/моделей.
- Для AAP нужны: разрешение BLUETOOTH_CONNECT, AirPods должны быть сопряжены (bonded) и подключены к телефону по classic Bluetooth. Имя bonded-устройства должно содержать «AirPods». На практике скрытый L2CAP-путь работает на Android 17 (Samsung S24 Ultra); на более старых версиях может не сработать — тогда остаётся BLE-скан.
- AAP даёт точность 1% (в отличие от 10% в BLE-рекламе) и состояние «в ухе / в кейсе».
- На части прошивок Samsung для BLE-сканирования нужна включённая геолокация (разрешение при этом не требуется).
- Если рядом несколько пар AirPods, показывается модель, чьи пакеты пришли последними (BLE) или первое сопряжённое AirPods (AAP).
- На реальном устройстве поведение сканирования, виджета и тихого обновления нужно проверять на телефоне пользователя (S24 Ultra + AirPods 3 / 4 / 4 ANC).
