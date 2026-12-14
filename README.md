# Tradify

Сервис объявлений в духе Kufar. Можно выложить вещь на продажу с фотками, найти что-то по городу и цене, посмотреть профиль продавца и получить уведомление, когда твоё объявление опубликовали или оно набрало просмотры.

Делал как учебный проект по Spring Boot, но старался, чтобы всё работало как в нормальном сервисе, а не «лишь бы сдать».

![Главная](docs/screenshots/01-home.png)

**Стек:** Java 17 · Spring Boot 4.1 · PostgreSQL 17 · Flyway · Kafka · Redis · React 19 · Vite · Docker

---

## Быстрый старт

Нужен только Docker:

```bash
docker compose --profile app up -d --build
```

Через пару минут сайт откроется на **http://localhost:3000**, Swagger на http://localhost:8080/swagger-ui.html.
Подробно про контейнеры, переменные окружения и типичные ошибки: [DEPLOY.md](DEPLOY.md).

<details>
<summary>Запуск для разработки (без сборки образов)</summary>

Нужны Docker, JDK 17+ и Node.js.

```bash
# 1. PostgreSQL, Kafka и Redis
docker compose up -d

# 2. бэкенд (порт 8080)
./mvnw spring-boot:run

# 3. фронтенд (порт 5173), в отдельном терминале
cd frontend
npm install
npm run dev
```

Дальше открыть http://localhost:5173.

> Если при старте ругается `role "tradify" does not exist`, значит порт 5432 занял локальный PostgreSQL (у меня был из Homebrew): `brew services stop postgresql@18`.

</details>

---

## Что умеет

- регистрация и вход, профиль с аватаркой, телефоном, городом и «о себе»;
- подача объявления: заголовок, описание, цена (или «договорная»), состояние, город, категория и до 10 фото;
- поиск по словам + фильтры по городу, категории (вместе с подкатегориями), цене и состоянию, сортировка по дате и цене;
- страница объявления с галереей и счётчиком просмотров;
- профиль продавца со всеми его активными объявлениями;
- «Мои объявления»: редактирование, отметка «продано», удаление;
- уведомления продавцу: объявление опубликовано, продано, набрало очередные 10 просмотров.

## Как выглядит

Интерфейс специально сделал минималистичным: светлый фон, один шрифт (Inter), тонкие линии вместо рамок и теней, чёрные кнопки и один зелёный акцент (точка в логотипе и непрочитанные уведомления). UI-библиотеки не брал, всё на своём CSS.

**Поиск с фильтрами.** Фильтры пишутся в адресную строку, так что ссылку с поиском можно скинуть кому-то, и обновление страницы ничего не сбрасывает.

![Поиск](docs/screenshots/02-search.png)

**Страница объявления.** Галерея, характеристики, счётчик просмотров. Кнопки редактирования видит только автор.

![Объявление](docs/screenshots/06-ad-page.png)

**Профиль продавца**

![Продавец](docs/screenshots/07-seller.png)

**Подача объявления.** Первое фото становится обложкой, проверка и на клиенте, и на сервере.

![Новое объявление](docs/screenshots/05-new-ad.png)

**Мои объявления.** Вкладки по статусу: активные, проданные, удалённые.

![Мои объявления](docs/screenshots/08-my-ads.png)

**Уведомления.** Приходят через Kafka, счётчик на колокольчике обновляется сам.

![Уведомления](docs/screenshots/11-notifications.png)

<details>
<summary>Ещё скриншоты: вход, регистрация, профиль</summary>

![Вход](docs/screenshots/04-login.png)
![Регистрация](docs/screenshots/03-register.png)
![Профиль](docs/screenshots/10-profile.png)

</details>

---

## Как устроено

```mermaid
flowchart LR
    B[Браузер] --> F[React SPA<br/>nginx :3000]
    F -- /api --> C[Spring Boot :8080]
    C --> DB[(PostgreSQL)]
    C --> R[(Redis)]
    C -- ad-events --> K[[Kafka]]
    K --> C
```

Бэкенд обычный слоёный: контроллер → сервис → репозиторий → база. Наружу отдаю только DTO, сущности не светятся (хотя бы потому, что в `User` лежит хеш пароля).

Пара моментов, над которыми пришлось подумать:

**Уведомления через Kafka.** Сначала хотел просто создавать уведомление прямо в `AdService`, но тогда модуль объявлений зависит от уведомлений, и если с ними что-то не так, падает создание объявления. Сейчас `AdService` только публикует событие, а `AdEventProducer` отправляет его в топик `ad-events`, причём **после коммита транзакции** (`@TransactionalEventListener(AFTER_COMMIT)`). Иначе можно отправить событие про объявление, которое потом откатилось. Читает топик `AdEventConsumer` и сохраняет уведомление в отдельную таблицу.

```mermaid
flowchart LR
    U[Пользователь] --> C[AdController]
    C --> S[AdService]
    S --> DB[(PostgreSQL)]
    S -. после коммита .-> P[AdEventProducer]
    P --> K[[Kafka: ad-events]]
    K --> CO[AdEventConsumer]
    CO --> N[NotificationService]
    N --> DB
```

Так выглядят события в топике:

![Сообщения в Kafka](docs/screenshots/12-kafka-topic.png)

А так в логе видно, что отправилось и обработалось:

![Лог Kafka](docs/screenshots/13-kafka-log.png)

И то, что в итоге легло в базу:

![Таблица notifications](docs/screenshots/14-notifications-db.png)

**Кэш в Redis.** Города и категории нужны на каждой странице (фильтры), а меняются почти никогда, поэтому они кэшируются через `@Cacheable` на час. Если Redis лежит, данные просто берутся из базы, сайт не падает.

**Безопасность.** Spring Security на сессиях, пароли в BCrypt. Читать объявления и профили можно без входа, всё, что что-то меняет, только после входа. Чужое объявление изменить нельзя (403). Сортировка разрешена только по `createdAt` и `price`, чтобы нельзя было сортировать по чему попало.

**База.** Схема описана миграциями Flyway (`V1`–`V7`), Hibernate стоит в режиме `validate` и сам ничего не меняет. Удаление объявлений мягкое: статус `ARCHIVED`, из базы ничего не стирается.

**Docker.** У бэкенда и фронта свои многоэтапные Dockerfile: сначала сборка (Maven / Node), потом в образ кладётся только результат (JRE + jar, nginx + статика). Nginx раздаёт фронт и проксирует `/api` на бэкенд, поэтому браузер ходит на один адрес и с CORS возиться не надо. У Kafka два листенера: `localhost:9092` для запуска из IDEA и `kafka:29092` для контейнеров.

![docker ps](docs/screenshots/15-docker-ps.png)

---

## Полезные команды

Посмотреть события Kafka вживую:

```bash
docker exec -it tradify-kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic ad-events --from-beginning
```

Посмотреть кэш в Redis:

```bash
docker exec -it tradify-redis redis-cli KEYS '*'
```

Зайти в базу:

```bash
docker exec -it tradify-db psql -U tradify -d tradify
```

## API (основное)

| Метод | Адрес | Что делает |
|---|---|---|
| POST | `/api/auth/register`, `/api/auth/login`, `/api/auth/logout` | регистрация, вход, выход |
| GET | `/api/ads` | поиск: `q`, `cityId`, `categoryId`, `minPrice`, `maxPrice`, `condition`, `sort`, `page` |
| GET | `/api/ads/{id}` | объявление |
| POST / PUT / DELETE | `/api/ads`, `/api/ads/{id}` | создать / изменить / удалить (только автор) |
| PATCH | `/api/ads/{id}/status` | продано / снова активно |
| POST | `/api/ads/{id}/images` | загрузить фото |
| GET | `/api/users/{id}`, `/api/users/{id}/ads` | профиль продавца |
| GET | `/api/notifications`, `/api/notifications/unread-count` | уведомления |

Полный список и возможность сразу дёрнуть запрос: http://localhost:8080/swagger-ui.html.

## Тесты

```bash
./mvnw test
```

34 теста (Docker должен быть запущен):
- юнит-тесты сервисов на Mockito: права владельца, мягкое удаление, публикация событий, валидация поиска;
- тесты контроллеров на MockMvc: 401 / 400 / 201;
- интеграционные на Testcontainers с настоящими PostgreSQL, Kafka и Redis: регистрация → вход → объявление → поиск, доставка события через Kafka, кэш в Redis.

![Тесты](docs/screenshots/16-tests.png)

## Структура

```
src/main/java/by/tradify/
├── config/       Security, Kafka, Redis, раздача картинок
├── controller/   REST-контроллеры
├── service/      бизнес-логика
├── repository/   Spring Data JPA
├── entity/       сущности
├── dto/          request / response
├── event/        события и Kafka producer / consumer
└── spec/         условия поиска
src/main/resources/db/migration/   миграции Flyway
frontend/src/
├── pages/        страницы
├── components/   шапка, карточка, пагинация, колокольчик
├── api/          запросы к серверу
└── context/      текущий пользователь
Dockerfile, frontend/Dockerfile, frontend/nginx.conf, docker-compose.yml
```

## Что можно улучшить

Знаю, что тут есть что доделать:
- счётчик просмотров считается через read-modify-write, при одновременных запросах можно потерять просмотр. Лечится атомарным `UPDATE ... SET views_count = views_count + 1`;
- если Kafka недоступна в момент отправки, событие теряется. По-хорошему нужен Transactional Outbox;
- колокольчик опрашивает сервер раз в 15 секунд, можно переделать на WebSocket;
- поиск ищет только точное вхождение («Porsche» не найдёт «Porshe»), можно прикрутить `pg_trgm`;
- нет избранного и чата с продавцом.

## Как вёл разработку

Ветки `main` / `dev`, на каждую фичу отдельная ветка и pull request в `dev`, коммиты в формате Conventional Commits (`feat:`, `fix:`, `test:`, `build:`, `style:`, `docs:`).
