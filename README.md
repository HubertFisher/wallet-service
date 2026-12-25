# wallet-service

[![CI](https://github.com/HubertFisher/wallet-service/actions/workflows/ci.yml/badge.svg)](https://github.com/HubertFisher/wallet-service/actions/workflows/ci.yml)

REST API электронных кошельков: счета в тенге, пополнения, переводы и история операций.

Главная цель проекта: корректная работа с деньгами при одновременных операциях, повторных запросах и сбоях.

## Какие проблемы решены

| Ситуация | Решение |
|---|---|
| Два перевода одновременно тратят одни и те же деньги | Строки обоих счетов блокируются до проверки баланса |
| А переводит Б, и в ту же секунду Б переводит А | Счета блокируются по возрастанию `id`, поэтому взаимной блокировки нет |
| Клиент не получил ответ и повторил запрос | `Idempotency-Key`: повтор возвращает прежний результат, деньги двигаются один раз |
| Сбой посреди перевода | Списание, зачисление и запись операции выполняются в одной транзакции |
| Одновременные запросы обходят лимит в 3 счёта | Advisory lock PostgreSQL выстраивает запросы клиента в очередь |

Каждый случай проверяют тесты на настоящем PostgreSQL: [счета](src/test/java/io/github/hubertfisher/wallet/account/AccountApiTests.java), [пополнения](src/test/java/io/github/hubertfisher/wallet/operation/DepositApiTests.java), [переводы](src/test/java/io/github/hubertfisher/wallet/operation/TransferApiTests.java). Если убрать любую из блокировок, соответствующий тест падает.

Почему выбраны именно эти решения, описано в [схеме БД](docs/database.md).

## Как проходит перевод

```mermaid
sequenceDiagram
    actor Client as Клиент
    participant App as wallet-service
    participant DB as PostgreSQL
    Client->>App: POST /transfers с Idempotency-Key
    App->>DB: Начать транзакцию и занять ключ запроса
    App->>DB: Найти операцию с этим ключом
    alt Операция уже выполнена
        App-->>Client: 201, прежний результат
    else Новый запрос
        App->>DB: Заблокировать оба счёта по возрастанию id
        App->>App: Проверить владельца, статус и баланс
        App->>DB: Изменить балансы, записать операцию, завершить транзакцию
        App-->>Client: 201, новая операция
    end
```

## Стек

Java 21, Spring Boot 4, Spring Data JPA, PostgreSQL 17, Flyway, JUnit, Testcontainers, Docker, GitHub Actions.

## Запуск

Нужен только Docker:

```bash
docker compose up --build --wait
```

API доступен на `http://localhost:8080/api/v1`. Остановить сервис:

```bash
docker compose down
```

Данные сохраняются между запусками. Чтобы удалить и их, добавь `--volumes`.

## Пример

Для примера нужны `curl`, `uuidgen` и `jq`. Открываем два счёта:

```bash
API=http://localhost:8080/api/v1
CLIENT=$(uuidgen)
FROM=$(curl -s -X POST $API/accounts -H "X-Client-Id: $CLIENT" | jq -r .id)
TO=$(curl -s -X POST $API/accounts -H "X-Client-Id: $CLIENT" | jq -r .id)
```

Пополняем первый:

```bash
curl -s -X POST $API/accounts/$FROM/deposits \
  -H "X-Client-Id: $CLIENT" \
  -H "Idempotency-Key: deposit-1" \
  -H "Content-Type: application/json" \
  -d '{"amount": "10000.00"}' | jq
```

Переводим на второй. Если выполнить эту команду ещё раз, ответ будет тем же, а деньги спишутся один раз:

```bash
curl -s -X POST $API/transfers \
  -H "X-Client-Id: $CLIENT" \
  -H "Idempotency-Key: transfer-1" \
  -H "Content-Type: application/json" \
  -d "{\"fromAccountId\": \"$FROM\", \"toAccountId\": \"$TO\", \"amount\": \"2500.00\"}" | jq
```

Смотрим историю и балансы:

```bash
curl -s $API/accounts/$FROM/operations -H "X-Client-Id: $CLIENT" | jq
curl -s $API/accounts -H "X-Client-Id: $CLIENT" | jq
```

## API

| Метод и путь | Назначение |
|---|---|
| `POST /accounts` | Открыть счёт |
| `GET /accounts` | Список своих счетов |
| `GET /accounts/{accountId}` | Счёт и баланс |
| `POST /accounts/{accountId}/deposits` | Пополнить счёт |
| `POST /transfers` | Перевести деньги |
| `GET /accounts/{accountId}/operations` | История операций |

Форматы запросов, ответов и ошибок описаны в [контракте API](docs/api.md).

## Разработка

Нужны JDK 21 и запущенный Docker. Maven ставить не нужно: его скачает `./mvnw`.

База в Docker, приложение из исходников. Профиль `local` показывает в логах SQL от Hibernate:

```bash
docker compose up -d --wait postgres
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

Если сервис уже запущен в Docker целиком, сначала останови его контейнер: `docker compose stop app`. Иначе на порту 8080 окажутся две копии, и запрос может попасть не в ту.

PostgreSQL доступен на `localhost:5433`. Подключение к другой базе задают переменные `DB_URL`, `DB_USERNAME` и `DB_PASSWORD`.

Тесты сами поднимают отдельный PostgreSQL в Docker, Compose для них не нужен:

```bash
./mvnw verify
```

GitHub Actions на каждый pull request запускает тесты и проверяет, что сервис стартует в Docker.

Код разложен по бизнес-темам в пакете `io.github.hubertfisher.wallet`:

| Пакет | Что внутри |
|---|---|
| `account` | Счета: открытие, лимит, баланс |
| `operation` | Пополнения, переводы и история |
| `common` | Формат ошибок и определение текущего клиента |

## Упрощения MVP

- **Нет аутентификации.** Клиент передаётся заголовком `X-Client-Id`, это годится только для локальной разработки. Перед реальным использованием нужен JWT.
- **Пополнение имитируется.** Платёжные системы не подключены.
- **Одна валюта.** Все счета в тенге.

Полный список есть в [требованиях](docs/requirements.md).

## Документация

- [Требования к MVP](docs/requirements.md)
- [Схема БД и решения по блокировкам](docs/database.md)
- [Контракт API](docs/api.md)
