# Схема БД

СУБД: PostgreSQL. Правила `BR-*`, ошибки `ERR-*` и случаи `CON-*` описаны в [требованиях](requirements.md).

## Таблица счетов

```sql
CREATE TABLE accounts (
    id         UUID           PRIMARY KEY,
    client_id  UUID           NOT NULL,
    balance    NUMERIC(19, 2) NOT NULL DEFAULT 0,
    status     VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT chk_accounts_balance CHECK (balance >= 0),
    CONSTRAINT chk_accounts_status  CHECK (status IN ('ACTIVE', 'BLOCKED'))
);

CREATE INDEX idx_accounts_client_id ON accounts (client_id);
```

## Таблица операций

Хранит только выполненные пополнения и переводы (BR-15).

```sql
CREATE TABLE operations (
    id              UUID           PRIMARY KEY,
    client_id       UUID           NOT NULL,
    idempotency_key VARCHAR(100)   NOT NULL,
    type            VARCHAR(20)    NOT NULL,
    from_account_id UUID           REFERENCES accounts (id),
    to_account_id   UUID           NOT NULL REFERENCES accounts (id),
    amount          NUMERIC(19, 2) NOT NULL,
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now(),

    CONSTRAINT uq_operations_client_key UNIQUE (client_id, idempotency_key),
    CONSTRAINT chk_operations_type CHECK (
        (type = 'DEPOSIT'  AND from_account_id IS NULL)
     OR (type = 'TRANSFER' AND from_account_id IS NOT NULL)
    ),
    CONSTRAINT chk_operations_amount CHECK (amount >= 1.00 AND amount <= 1000000.00),
    CONSTRAINT chk_operations_different_accounts CHECK (from_account_id <> to_account_id)
);

CREATE INDEX idx_operations_from ON operations (from_account_id, created_at DESC);
CREATE INDEX idx_operations_to   ON operations (to_account_id, created_at DESC);
```

- `client_id`: клиент, который отправил запрос.
- `from_account_id`: `NULL` только у пополнения.

## Решения

### Почему одна таблица операций

Рассматривали одну таблицу `operations` или две: `deposits` и `transfers`. Выбрали одну: у пополнения и перевода почти одинаковые данные, история читается одним запросом, а ключ запроса защищён одним ограничением `UNIQUE`. Цена решения: `from_account_id` может быть пустым, поэтому его корректность проверяет `chk_operations_type`. Если данные пополнений и переводов сильно разойдутся, таблицы стоит разделить.

### Почему у операции нет статуса

Перевод выполняется в одной транзакции: либо он записан и выполнен, либо записи нет (BR-9). Статус понадобится, когда появятся внешние платёжные системы, ответа которых нужно ждать.

### Почему ключ запроса уникален в базе

Два одинаковых запроса могут одновременно проверить ключ в коде и оба его не найти. `UNIQUE` не даст вставить вторую запись (CON-3). Ключ уникален в пределах клиента, чтобы одинаковые ключи разных клиентов не конфликтовали.

## Что проверяется в коде

- Не больше 3 счетов у клиента (BR-1): `CHECK` видит только одну строку. Одновременные запросы одного клиента выстраивает в очередь блокировка, см. ниже.
- Не больше двух знаков после запятой (BR-6): `NUMERIC(19, 2)` молча округляет лишние знаки, а не отклоняет их.
- Счёт не заблокирован (BR-5).
- Счёт принадлежит клиенту (BR-7, BR-14).

## Одновременное открытие счетов

У клиента 2 счёта, одновременно приходят два запроса на открытие. Без защиты оба посчитают 2 счёта, оба пройдут проверку, и счетов станет 4.

Поэтому транзакция открытия сначала берёт advisory lock PostgreSQL по `client_id` и только потом считает счета. Второй запрос ждёт завершения первого и видит уже 3 счёта. Блокировка снимается сама в конце транзакции, запросы других клиентов не ждут.

- **Почему не `SELECT ... FOR UPDATE`.** Он блокирует существующие строки. Если счетов ещё нет, блокировать нечего, а таблицы клиентов в MVP нет.
- **Почему не `synchronized` в Java.** Он работает внутри одного экземпляра приложения, а экземпляров может быть несколько.

## Пополнение и повторные запросы

Транзакция пополнения берёт две блокировки в таком порядке:

1. **Advisory lock по клиенту и ключу запроса.** Одновременный повтор ждёт первый запрос, находит его операцию и возвращает тот же результат (CON-3). Без блокировки деньги защитил бы `UNIQUE`, но повтор получил бы ошибку `500`.
2. **Блокировка строки счёта, `SELECT ... FOR UPDATE`.** Без неё два пополнения прочитали бы один и тот же баланс, и одно из них потерялось бы.

Изменение баланса и запись операции сохраняются в одной транзакции.
