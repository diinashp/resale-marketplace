# Resale Marketplace

Backend маркетплейса подержанных вещей. Стек: Kotlin, JDK 21, Spring Boot, PostgreSQL, Liquibase, gRPC, Kafka и Keycloak.

## Архитектура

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

Авторизация — `Authorization: Bearer <JWT>`. Keycloak: `http://localhost:8081`, realm `resale-marketplace`. Учётные записи создаются в Admin Console; пароль пользователя задаётся с `Temporary = Off`. Вход Swagger использует `Authorize`, клиент `resale-marketplace-swagger` и Authorization Code с PKCE. Проверяются подпись, срок действия, issuer и audience `resale-marketplace-api`.

При существующем realm redirect URI клиента Swagger должны включать `/swagger-ui/oauth2-redirect.html` на портах `8080`, `8082`, `8083`, а web origins — соответствующие адреса. Полные схемы запросов и ответов представлены в OpenAPI.

## Проверки

Требования: JDK 21 и работающий Docker. Из каталога `server`:

```sh
./gradlew check
```

Команда выполняет unit-тесты, межсервисные интеграционные тесты и KtLint всех Kotlin-модулей. Интеграционные тесты используют отдельные PostgreSQL и Kafka через Testcontainers и четыре JVM-процесса сервисов. Покрыты основной сценарий, отмена, права доступа, конкурирующие запросы, timeout, потеря ответа, недоступность сервисов и Kafka, перезапуск процесса и повторная доставка событий.
