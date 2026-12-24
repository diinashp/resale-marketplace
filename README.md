# Resale Marketplace

Маркетплейс подержанных вещей с клиентом для Android и iOS. Серверный стек — Kotlin, JDK 21, Spring Boot, PostgreSQL, Liquibase, gRPC, Kafka и Keycloak.

## Архитектура сервера

| Сервис | Ответственность | API | База данных |
|---|---|---|---|
| `user-service` | Профили пользователей и связь с Keycloak | gRPC `9091` | `marketplace_users` |
| `listing-service` | Объявления и доступность товара | REST `8080`, gRPC `9092` | `marketplace_listings` |
| `reservation-service` | Создание, отмена и подтверждение бронирований | REST `8082` | `marketplace_reservations` |
| `notification-service` | Уведомления участников бронирования | REST `8083` | `marketplace_notifications` |

Сервисы запускаются отдельными процессами и управляют собственными данными и миграциями. Внешнее API использует REST/JSON, синхронные межсервисные вызовы — gRPC. Модуль `contracts` содержит Protobuf-контракты, `user-client` — общий gRPC-клиент пользователей.

## Бизнес-сценарий

| Операция | Объявление | Бронирование |
|---|---|---|
| Создание объявления | `AVAILABLE` | — |
| Бронирование другим пользователем | `RESERVED` | `ACTIVE` |
| Отмена участником | `AVAILABLE` | `CANCELLED` |
| Подтверждение получения покупателем | `SOLD` | `COMPLETED` |

Бронирование собственного объявления запрещено. Блокировка строки объявления предотвращает одновременное бронирование одной вещи. Изменение и удаление объявления доступны владельцу.

## Асинхронность и обработка ошибок

Корутины выполняют фоновое восстановление бронирований и доставку событий в Kafka. Отправка ожидает callback без блокировки потока; число одновременных отправок ограничено. Работа с блокирующей базой выполняется на `Dispatchers.IO`, транзакции не удерживаются во время сетевых вызовов.

Изменение бронирования и событие сохраняются одной транзакцией через transactional outbox. Kafka передаёт события создания, отмены и завершения в `notification-service`. Уведомления сохраняются покупателю и продавцу; повторная обработка исключается по `eventId`. После недоступности Kafka отправка продолжается из outbox.

Для gRPC настроены deadline 3 секунды и до 3 попыток с задержками 100 и 200 мс. Бизнес-ошибки не повторяются. Незавершённые операции сохраняются в базе и восстанавливаются после перезапуска. Стабильный `reservationId` обеспечивает безопасный повтор межсервисных команд; заголовок `Idempotency-Key` с UUID — повтор создания брони клиентом.

REST возвращает ошибки `400`, `401`, `403`, `404`, `409`, `503` и `504`. Создание брони возвращает `201` либо `202` с `Location`; отмена и подтверждение — `204` либо `202`. При отложенном выполнении результат доступен через `GET /api/reservations/{id}`. Промежуточные статусы: `PENDING`, `CANCELLING`, `COMPLETING`; отклонённое создание — `FAILED` с `failureCode`.

## Запуск

Требования: Docker с Compose v2, доступ к интернету для первой сборки. Конфигурация `server/.env` содержит `POSTGRES_PASSWORD`, `KEYCLOAK_DB_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`; шаблон — `server/.env.example`.

```sh
cd server
[ -f .env ] || cp .env.example .env
docker compose up --build --remove-orphans -d --wait --wait-timeout 240
```

Пароли задаются в `.env` до запуска. Compose запускает четыре сервиса, PostgreSQL, Kafka и Keycloak; базы, topic и новый realm создаются автоматически. Существующий realm сохраняется. Автоматический перенос данных из прежней базы монолита `marketplace` не выполняется.

Каждый сервис имеет multi-stage Dockerfile: сборка на JDK, запуск на JRE под непривилегированным пользователем. Кэш Gradle используется повторно. Healthcheck проверяет REST и базу данных либо доступность gRPC-порта. Graceful shutdown завершает активные запросы и фоновые операции до закрытия соединений; лимиты остановки Compose учитывают время завершения компонентов.

Состояние и логи: `docker compose ps`, `docker compose logs -f`. Остановка: `docker compose stop`.

## REST API и авторизация

Swagger UI: `http://localhost:{порт}/swagger-ui/index.html`; OpenAPI: `/v3/api-docs`. Документация доступна на портах `8080`, `8082`, `8083`.

| API | Основные операции |
|---|---|
| `/api/listing` | `POST` — создание, `GET` — поиск |
| `/api/listing/{id}` | `GET`, `PATCH`, `DELETE`; `POST /restore` — восстановление |
| `/api/listing/seller` | `GET` — собственные объявления |
| `/api/reservations` | `POST` — создание бронирования |
| `/api/reservations/{id}` | `GET` — состояние; `POST /cancel`, `POST /confirm-receipt` |
| `/api/reservations/buyer`, `/api/reservations/seller` | `GET` — собственные бронирования |
| `/api/notifications` | `GET` — уведомления текущего пользователя |

Авторизация — `Authorization: Bearer <JWT>`. Keycloak по умолчанию — `http://localhost:8081`, realm `resale-marketplace`. Учётные записи создаются в Admin Console; пароль пользователя задаётся с `Temporary = Off`. Вход Swagger использует `Authorize`, клиент `resale-marketplace-swagger` и Authorization Code с PKCE. Проверяются подпись, срок действия, issuer и audience `resale-marketplace-api`.

При существующем realm redirect URI клиента Swagger должны включать `/swagger-ui/oauth2-redirect.html` на портах `8080`, `8082`, `8083`, а web origins — соответствующие адреса. Полные схемы запросов и ответов представлены в OpenAPI.

## Мобильное приложение

«Второй круг» — приложение для Android и iOS на Kotlin Multiplatform. На устройстве оно отображается под именем Resale Marketplace. Обе платформы используют один интерфейс на Compose Multiplatform. Сценарии покупателя и продавца описаны в [USE_CASES.md](USE_CASES.md), снимки экранов находятся в [screens/](screens/).

### Структура клиента

Точки входа находятся в `client/androidApp` и `client/iosApp`. Общий код размещён в [commonMain](client/shared/src/commonMain/kotlin/ru/shpakova/marketplace).

| Файл или пакет | Назначение |
|---|---|
| `App.kt` | Выбор текущего экрана, верхняя панель и вкладки |
| `ui/` | Экраны, общая форма создания и редактирования, тема и карточка товара |
| `viewmodel/MarketViewModel.kt` | Состояние экранов, загрузка данных, обработка действий и ошибок |
| `model/` | Объявление, бронь и уведомление |
| `api/` | Запросы к серверу через Ktor и вход через Keycloak |

### Возможности приложения

| Раздел | Действия |
|---|---|
| Каталог | Просмотр карточки, фильтрация по цене и продавцу, бронирование |
| Мои вещи | Создание и редактирование объявления, удаление и восстановление, просмотр по статусу |
| Брони | Покупки и продажи, детали одной брони, отмена и подтверждение получения |
| Уведомления | История событий покупателя и продавца по кнопке с колокольчиком |

Редактирование и удаление доступны владельцу в разделе «В продаже». После подтверждения удаления вещь исчезает из каталога. Восстановление из раздела «Удалённые» возвращает её в продажу.

История уведомлений загружается при открытии и по кнопке «Обновить». Системные push-уведомления не используются.

### Локальный сервер

Для демонстрации на iPhone и эмуляторе Android используется один Mac с Docker и локальным сервером. Устройства находятся в доверенной сети с доступом к Mac. HTTP предназначен для локальных тестовых данных.

В `server/.env` к параметрам базы данных и Keycloak добавляется IPv4-адрес Mac без протокола и порта. Пример значения для домашней сети приведён ниже.

```dotenv
MARKETPLACE_HOST=192.168.1.10
```

Адрес Wi-Fi обычно доступен по команде `ipconfig getifaddr en0`. При смене адреса требуется повторный запуск Docker Compose из раздела «Запуск» и пересборка клиента. Из `.env` в приложение попадает только `MARKETPLACE_HOST`. Без этого параметра используется `localhost`. В таком режиме симулятор iOS работает с Mac напрямую, а эмулятор Android требует перенаправления портов.

```sh
for port in 8080 8081 8082 8083; do adb reverse tcp:$port tcp:$port; done
```

| Сервис | Порт | Назначение |
|---|---:|---|
| listing-service | 8080 | Каталог и управление объявлениями |
| Keycloak | 8081 | Вход через браузер |
| reservation-service | 8082 | Брони и подтверждение получения |
| notification-service | 8083 | Уведомления покупателя и продавца |

### Вход и тестовые пользователи

В новом realm `resale-marketplace` клиент `resale-marketplace-mobile` создаётся при первом запуске. Существующий realm сохраняется при перезапуске контейнера. При отсутствии клиента в существующем realm параметры задаются через Admin Console в разделе Clients согласно [конфигурации Keycloak](server/docker/keycloak/resale-marketplace-realm.json).

| Параметр | Значение |
|---|---|
| Client type | OpenID Connect |
| Client ID | `resale-marketplace-mobile` |
| Client authentication, Direct access grants | Off |
| Standard flow, PKCE | On, S256 |
| Valid redirect URIs | `ru.shpakova.marketplace:/callback` |
| Dedicated client scope → Mapper → Audience | Included Custom Audience — `resale-marketplace-api`, Add to access token — On |

В Admin Console по адресу `http://<адрес Mac>:8081` для входа используются логин `admin` и пароль `KEYCLOAK_ADMIN_PASSWORD` из `server/.env`. В разделе Users реалма `resale-marketplace` создаются две учётные записи. Для каждой указываются логин, имя, фамилия и адрес электронной почты. В Credentials задаются пароли с `Temporary = Off`.

В локальной демонстрации `lab4-seller` публикует вещь, а `lab4-buyer` бронирует её. Пароль обоих тестовых аккаунтов хранится в `DEMO_PASSWORD` в локальном `server/.env`. При новом развёртывании пароли задаются в Keycloak вручную. Собственное объявление забронировать нельзя.

Приложение хранит токен в памяти. После перезапуска приложения или истечения срока действия токена требуется повторный вход. Кнопка «Выйти» завершает сеанс в приложении. Если Keycloak предлагает прежнее имя пользователя, значок Restart login рядом с именем возвращает к выбору аккаунта.

### Android

Требования — JDK 21, Android SDK 37.1, Build Tools 36.0.0, Platform Tools и устройство Android 8.0 или новее. Путь к SDK задаётся в `ANDROID_HOME` либо через `sdk.dir` в `client/local.properties`. В Android Studio открывается каталог `client/`, конфигурация запуска — `androidApp`.

Список виртуальных устройств доступен через `emulator -list-avds`. В примере используется эмулятор `Marketplace` и стандартный путь к SDK на macOS.

```sh
"$HOME/Library/Android/sdk/emulator/emulator" -avd Marketplace
```

После загрузки Android сборка и установка выполняются в отдельном терминале из корня репозитория.

```sh
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
cd client
./gradlew :androidApp:installDebug
"$ANDROID_HOME/platform-tools/adb" shell am start -n ru.shpakova.marketplace/.MainActivity
```

### iOS

Требования — Mac с Apple Silicon, Xcode, JDK 21 и iOS 16 или новее. Проект `client/iosApp/iosApp.xcodeproj` использует схему `iosApp`. Сборка общего модуля выполняется автоматически в фазе Compile Kotlin.

Для симулятора в Xcode выбирается установленная модель iPhone. Для физического устройства в Signing & Capabilities указывается Team из Apple Account, на iPhone включается режим разработчика. В качестве устройства запуска выбирается подключённый iPhone. Запуск выполняется через Product → Run.

Если iOS запрашивает доверие к личной подписи, собственный профиль разработчика доступен в «Настройки → Основные → VPN и управление устройством».

Для подключения к серверу приложению Resale Marketplace требуется разрешение в разделе «Настройки → Конфиденциальность и безопасность → Локальная сеть». Если первый запрос завершился до выдачи разрешения, кнопка «Обновить» в каталоге повторяет загрузку.

## Проверки сервера

Требования: JDK 21 и работающий Docker. Из каталога `server`:

```sh
./gradlew check
```

Команда выполняет unit-тесты, межсервисные интеграционные тесты и KtLint всех Kotlin-модулей. Интеграционные тесты используют отдельные PostgreSQL и Kafka через Testcontainers и четыре JVM-процесса сервисов. Покрыты основной сценарий, отмена, права доступа, конкурирующие запросы, timeout, потеря ответа, недоступность сервисов и Kafka, перезапуск процесса и повторная доставка событий.
