# Руководство по развёртыванию Tradify

Документ описывает, как собрать и запустить Tradify в Docker: всё приложение одной командой или только инфраструктуру для разработки.

## 1. Состав развёртывания

| Контейнер | Образ | Порт на хосте | Назначение |
|---|---|---|---|
| `tradify-frontend` | собирается из `frontend/Dockerfile` (Nginx) | **3000** | раздаёт React-приложение, проксирует `/api`, `/images`, Swagger на бэкенд |
| `tradify-backend` | собирается из `Dockerfile` (Java 17) | 8080 | Spring Boot, REST API |
| `tradify-db` | `postgres:17` | 5432 | база данных |
| `tradify-kafka` | `apache/kafka:4.1.1` | 9092 | брокер сообщений (KRaft, без ZooKeeper) |
| `tradify-redis` | `redis:7.4.2-alpine` | 6379 | кэш справочников |

```
Браузер ──▶ :3000  Nginx (frontend)
                    ├── /            → статика React (index.html, assets)
                    └── /api, /images, /swagger-ui ──▶ backend:8080
                                                       ├──▶ postgres:5432
                                                       ├──▶ kafka:29092
                                                       └──▶ redis:6379
```

Пользователь работает только с портом 3000. Фронт и API находятся на одном адресе, поэтому cookie сессии работает без настройки CORS.

## 2. Требования

- Docker Desktop (или Docker Engine + Compose v2);
- свободные порты 3000, 8080, 5432, 9092, 6379;
- около 3 ГБ свободного места для образов;
- интернет при первой сборке: скачиваются образы, зависимости Maven и npm.

JDK, Maven и Node.js на компьютере для этого режима не нужны: всё собирается внутри Docker.

## 3. Быстрый старт

```bash
git clone https://github.com/terletsky-alx/tradify.git
cd tradify
docker compose --profile app up -d --build
```

Первая сборка занимает 3–7 минут, следующие быстрее за счёт кэша слоёв.

После запуска:
- приложение: **http://localhost:3000**
- Swagger UI: http://localhost:3000/swagger-ui.html
- API напрямую: http://localhost:8080/api/ads

При старте бэкенда Flyway сам создаёт таблицы (миграции V1–V7), а Spring создаёт топик Kafka `ad-events`.

Проверка:
```bash
docker compose --profile app ps
docker logs -f tradify-backend        # ждём строку "Started TradifyApplication"
```

## 4. Как устроены образы

### Бэкенд: `Dockerfile` (двухэтапная сборка)

1. **build** (`maven:3.9.11-eclipse-temurin-17`): сначала копируется только `pom.xml` и скачиваются зависимости. Это отдельный слой: если поменялся только код, зависимости повторно не качаются. Затем собирается jar (`mvn package -DskipTests`).
2. **runtime** (`eclipse-temurin:17-jre`): в итоговый образ попадает только JRE и `app.jar`, без Maven и исходников. Приложение запускается от непривилегированного пользователя `tradify`.

Тесты при сборке образа не запускаются: интеграционным тестам нужен Docker (Testcontainers). Их запускают отдельно командой `./mvnw test`.

### Фронтенд: `frontend/Dockerfile`

1. **build** (`node:22-alpine`): `npm ci` по `package-lock.json`, затем `npm run build`, результат в `dist/`.
2. **runtime** (`nginx:1.27-alpine`): Nginx раздаёт `dist/` и проксирует запросы на бэкенд по `frontend/nginx.conf`:
   - `/api/`, `/images/`, `/swagger-ui`, `/v3/api-docs` → `http://backend:8080`;
   - все остальные адреса → `index.html`, чтобы работали маршруты React Router (`/ads/5`, `/profile`);
   - `client_max_body_size 50m` — для загрузки фото;
   - файлы из `/assets/` кэшируются браузером на год (в их именах есть хеш).

## 5. Конфигурация

Бэкенд настраивается переменными окружения (заданы в `docker-compose.yml`):

| Переменная | Значение в Docker | По умолчанию (локально) |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://postgres:5432/tradify` | `jdbc:postgresql://localhost:5432/tradify` |
| `DB_USERNAME` / `DB_PASSWORD` | `tradify` / `tradify` | `tradify` / `tradify` |
| `KAFKA_BOOTSTRAP_SERVERS` | `kafka:29092` | `localhost:9092` |
| `REDIS_HOST` | `redis` | `localhost` |

Внутри Docker сервисы обращаются друг к другу по именам (`postgres`, `kafka`, `redis`, `backend`), а не по `localhost`.

**Почему у Kafka два адреса.** Kafka сообщает клиенту адрес, по которому к ней подключаться. Приложению из IntelliJ нужен `localhost:9092`, а контейнеру бэкенда `kafka:29092`. Поэтому настроены два слушателя: `PLAINTEXT` (для хоста) и `DOCKER` (для docker-сети).

## 6. Данные

| Том | Что хранит |
|---|---|
| `tradify-data` | база PostgreSQL |
| `tradify-uploads` | загруженные фото объявлений и аватары |

Тома сохраняются при `docker compose down` и перезапуске. Сообщения Kafka хранятся внутри контейнера и пропадают при его пересоздании. Это допустимо: уведомления уже сохранены в базе.

## 7. Режим разработки

Для работы в IntelliJ запускается только инфраструктура:
```bash
docker compose up -d                  # postgres, kafka, redis
./mvnw spring-boot:run                # бэкенд на :8080
cd frontend && npm install && npm run dev   # фронт на :5173
```
Без флага `--profile app` контейнеры бэкенда и фронта не запускаются.

## 8. Управление

| Действие | Команда |
|---|---|
| остановить, данные сохранятся | `docker compose --profile app down` |
| пересобрать после изменений кода | `docker compose --profile app up -d --build` |
| пересобрать только бэкенд | `docker compose --profile app up -d --build backend` |
| логи бэкенда | `docker logs -f tradify-backend` |
| удалить всё вместе с данными | `docker compose --profile app down -v` |
| зайти в базу | `docker exec -it tradify-db psql -U tradify -d tradify` |
| сообщения Kafka | `docker exec -it tradify-kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic ad-events --from-beginning` |
| ключи Redis | `docker exec -it tradify-redis redis-cli KEYS '*'` |

## 9. Возможные проблемы

| Симптом | Причина и решение |
|---|---|
| `port is already allocated` | порт занят. Для 5432 обычно мешает локальный PostgreSQL: `brew services stop postgresql@18` |
| бэкенд перезапускается, в логе `Connection refused` к базе | база ещё не готова; compose ждёт healthcheck PostgreSQL, обычно проходит само за 10–20 секунд |
| в логе `Connection to node -1 could not be established` | Kafka ещё стартует; клиент переподключается сам |
| 502 на `localhost:3000/api/...` | бэкенд не запущен или ещё стартует: `docker logs tradify-backend` |
| `Validate failed: Migrations have failed validation` | база создана другой версией миграций; для учебной базы: `docker compose --profile app down -v` и запуск заново |
| страница `/ads/5` после обновления даёт 404 | не применился `nginx.conf`; пересобрать фронт: `docker compose --profile app up -d --build frontend` |

## 10. Что изменить для боевого сервера

- задать свои пароли через файл `.env`, а не хранить их в `docker-compose.yml`;
- не публиковать наружу порты 5432, 9092, 6379 и 8080, оставить только 80/443 у Nginx;
- включить HTTPS (например, сертификат Let's Encrypt в Nginx);
- для Kafka подключить том и использовать несколько брокеров с репликацией;
- хранить фото в объектном хранилище (S3, MinIO) вместо тома.
