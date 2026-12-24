# wallet-service

Сервис электронных кошельков: счета в тенге, пополнения, переводы и история операций.

Главная цель проекта: корректная работа с деньгами при одновременных операциях, повторных запросах и сбоях.

**Статус:** работает открытие и просмотр счетов, пополнения и переводы в разработке.

## Документация

- [Требования к MVP](docs/requirements.md)
- [Схема БД](docs/database.md)
- [Контракт API](docs/api.md)

## Стек

Java 21, Spring Boot, Spring Data JPA, Maven, PostgreSQL, Flyway, Testcontainers.

## Запуск

Нужны JDK 21 и запущенный Docker. Maven ставить не нужно: его скачает `./mvnw`.

```bash
docker compose up -d --wait
./mvnw spring-boot:run
```

Приложение слушает порт 8080, PostgreSQL из Compose доступен на `localhost:5433`. Миграции применяются при старте.

Чтобы видеть в логах SQL от Hibernate, включи профиль `local`:

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Подключение к другой базе задают переменные `DB_URL`, `DB_USERNAME` и `DB_PASSWORD`.

## Тесты

```bash
./mvnw verify
```

Тесты сами поднимают отдельный PostgreSQL в Docker, Compose для них не нужен.
