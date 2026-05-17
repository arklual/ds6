# ds6 — 2PC + WAL + Recovery

Учебный прототип распределённых банковских переводов: координатор и три шарда — отдельные процессы, общаются по TCP. Атомарность даёт **2PC**, durability — **WAL на диске**, переживание `kill -9` — replay этого WAL при старте.

ТЗ — `hw.md`. Демо — `demo-scenario.md`. Бенчмарки и графики — `report.md`.

Стек: Java 21+ (компилируется в 21, рантайм может быть выше), Spring Boot 3.4, Spring Shell 3.4.

## Запуск

Собрать:
```bash
./mvnw package -DskipTests
```

Дальше — пять терминалов:

```bash
# T1 — coordinator
java -jar target/ds6-0.0.1-SNAPSHOT.jar coordinator \
    --port=18000 --data-dir=data \
    --shards=shardA=localhost:18001,shardB=localhost:18002,shardC=localhost:18003

# T2/T3/T4 — три шарда
java -jar target/ds6-0.0.1-SNAPSHOT.jar participant \
    --id=shardA --port=18001 --data-dir=data --coord-host=localhost --coord-port=18000
# (то же для shardB на 18002 и shardC на 18003)

# T5 — CLI (REPL)
java -jar target/ds6-0.0.1-SNAPSHOT.jar cli --coord-host=localhost --coord-port=18000
```

В CLI откроется prompt — вводи команды. Те же команды можно вызвать одной строкой (one-shot), передав их после `cli`:
```bash
java -jar target/ds6-0.0.1-SNAPSHOT.jar cli --coord-host=localhost --coord-port=18000 \
    transfer --from alice --to bob --amount 100
```

Убить процесс (для сценариев 5–8): `kill -9 $(pgrep -f "ds6.*coordinator")`, потом перезапустить ту же `java -jar ...` команду с тем же `--data-dir` — recovery срабатывает сам. Изнутри REPL то же самое делается через `crashCoordinator --hook <h>` или `crashParticipant --node <id> --hook <h>` — процесс зовёт `System.exit` сам.

## CLI

```
transfer --from <a> --to <b> --amount <n> [--fee-shards <csv>]
balance --account <a>
setBalance --account <a> --amount <n>
clusterDump
listTransactions
txLog [--participant <node>]
crashCoordinator --hook <after-begin|before-decision|after-decision>
crashParticipant --node <id> --hook <after-prepared|after-committed>
setDelay --component <coord|<node>> --hook <hook> --ms <ms>
setRpcTimeout --ms <n>
setRpcRetries --n <n>
compactWal [--participant <node>]
benchTransfers --tx <n> --threads <t> [--pool <n>] [--balance <n>] [--amount <n>] \
               [--fee-shards <csv>] [--local] [--scenario <s>] [--part <X>] \
               [--shard-count <n>] [--results-csv <path>]
benchReplay --shard <id> --n <n>
```

## WAL

Append-only `wal.log` у каждой ноды, одна строка — одна JSON-запись.

Координатор:
```json
{"txId":"a1b2","event":"BEGIN","plan":[{"node":"shardA","op":"DEBIT alice 100"},{"node":"shardB","op":"CREDIT bob 100"}]}
{"txId":"a1b2","event":"DECISION","decision":"COMMIT"}
```

Участник:
```json
{"txId":"a1b2","event":"PREPARED","operation":"DEBIT alice 100"}
{"txId":"a1b2","event":"COMMITTED","operation":"DEBIT alice 100"}
```

`operation` намеренно дублируется в `COMMITTED`/`ABORTED` — replay тогда линейный, без back-references.

Инвариант log-before-reply: запись на диск (`FileChannel.force(true)`) идёт **до** соответствующего сетевого действия. `VOTE_COMMIT` — после `PREPARED`. `COMMIT/ABORT` рассылка — после `DECISION`. `ACK` — после `COMMITTED/ABORTED`. Проверяется через `tail -F data/.../wal.log` параллельно с `transfer`.

## Recovery

Никакой отдельной команды. При старте процесс читает свой `wal.log` и доводит начатые транзакции до конца:

- **Координатор:** `BEGIN+DECISION` → пере-разослать `COMMIT/ABORT`. `BEGIN` без `DECISION` → safe-abort: дописать `DECISION=ABORT`, разослать `ABORT`. Это единственное безопасное решение в этот момент: знать, что *все* участники проголосовали `COMMIT`, координатор не может (он упал до записи).
- **Участник:** replay восстанавливает балансы/брони из WAL. Для `PREPARED` без финала — `STATUS_QUERY` координатору. Ответ `COMMIT/ABORT` → довести; `UNKNOWN` или координатор недоступен — остаться в `PREPARED`. Это и есть blocking problem 2PC: участник *не имеет права* выбирать сам, иначе атомарность распределённой транзакции разрушится.

## Где что лежит

```
src/main/java/ru/arklual/ds6/
├── Ds6Application.java               # точка входа: coordinator | participant | cli
├── common/                            # Op, Args, JsonCodec, ShardRouter, TxIdGen
├── wal/                               # DurableLog + File/InMemory + WalEntry
├── network/                           # TcpServer, TcpClient, Message, MessageTypes,
│                                       #   Hooks, CrashController, DelayController
├── coordinator/
│   ├── Coordinator.java               # 2PC оркестратор
│   ├── CoordinatorHandler.java        # @Component, инжектит List<CoordinatorStrategy>
│   └── strategy/                      # 12 @Component стратегий — по одной на тип сообщения
├── participant/
│   ├── Participant.java               # state machine + WAL replay
│   ├── ParticipantHandler.java        # @Component, инжектит List<ParticipantStrategy>
│   └── strategy/                      # 9 @Component стратегий
└── cli/                               # CliApplication, CliCommands, BenchCommands, CoordClient

benchmarks/        # results.csv + figures/
plot-benchmarks.py # перерисовать графики из CSV
demo-scenario.md   # 8 сценариев, копипастом
report.md          # бенчмарки + trade-offs
```

## Маршрутизация

`account → shard` детерминированная, через `ShardRouter`: сумма char-кодов имени счёта по модулю числа шардов. При трёх шардах `alice/bob/eve` ложатся в `A/B/C` соответственно (специально подобрано). Если `from` и `to` попали в один шард — transfer возвращает ошибку, потому что 2PC с одним участником демо-смысла не имеет.

## Концепции

- **2PC.** `BEGIN → PREPARE → VOTE → DECISION → COMMIT/ABORT`. На phase-1 timeout — safety-first ABORT. На phase-2 timeout — ретраить; если совсем не доставить, recovery после рестарта добьёт.
- **Reservations.** `DEBIT` резервирует средства до COMMIT'а: `available = balance - sum(reservations)`. Конкурирующие DEBIT'ы на тот же счёт видят уменьшенный остаток — это «логическая блокировка» внутри фазы prepare.
- **Идемпотентность.** Любое сообщение протокола идемпотентно по `txId`. После рестарта координатор пере-разошлёт решения; участники no-op'нут уже применённые.

## Strategy через Spring DI

Wire-сообщения у координатора и участника диспатчатся через Spring DI: интерфейс `CoordinatorStrategy` (одинаково для участника — `ParticipantStrategy`), каждый тип сообщения — отдельный `@Component`-класс, который этот интерфейс реализует. Handler автовайрит `List<...Strategy>`, собирает `Map<type, strategy>` в конструкторе. Добавить новый тип = добавить один `@Component`, handler не правится.

## Тесты

```bash
./mvnw test
```

Юнит-тесты в `src/test/java/`: `WalTest` (append/readAll/rewrite, atomic move), `Ds6ApplicationTests` (Op парсинг, ShardRouter).
