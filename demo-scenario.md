# Demo Scenarios — ds6 (HW6)

Все сценарии используют один и тот же запуск кластера. Сделайте один раз:

```bash
./mvnw package -DskipTests
```

Дальше — пять терминалов:

```bash
# T1 — coordinator
java -jar target/ds6-0.0.1-SNAPSHOT.jar coordinator \
    --port=18000 --data-dir=data \
    --shards=shardA=localhost:18001,shardB=localhost:18002,shardC=localhost:18003

# T2 — shardA
java -jar target/ds6-0.0.1-SNAPSHOT.jar participant \
    --id=shardA --port=18001 --data-dir=data --coord-host=localhost --coord-port=18000

# T3 — shardB
java -jar target/ds6-0.0.1-SNAPSHOT.jar participant \
    --id=shardB --port=18002 --data-dir=data --coord-host=localhost --coord-port=18000

# T4 — shardC
java -jar target/ds6-0.0.1-SNAPSHOT.jar participant \
    --id=shardC --port=18003 --data-dir=data --coord-host=localhost --coord-port=18000

# T5 — CLI REPL (Spring Shell)
java -jar target/ds6-0.0.1-SNAPSHOT.jar cli \
    --coord-host=localhost --coord-port=18000
```

Перед каждым новым сценарием, чтобы стартовать с чистого WAL: `Ctrl-C` во всех 4 серверных терминалах, `rm -rf data`, и запустите кластер заново.

«Kill -9» (для сценариев 5–8):
```bash
pgrep -f "ds6.*coordinator"   # PID coord
pgrep -f "ds6.*shardA"        # PID shardA  и т.д.
kill -9 <pid>
# затем запустите ту же java-команду из соответствующего терминала — это и есть recovery
```

---

## Сценарий 1 — Happy path

**Цель:** decision=COMMIT, balances `alice=100`, `bob=100`. У участника WAL содержит `PREPARED` строго перед `COMMITTED`.

**В REPL:**
```
ds6> setBalance --account alice --amount 200
ds6> setBalance --account bob   --amount 0
ds6> transfer   --from alice --to bob --amount 100
   # → txId=... decision=COMMIT payload={totalMs,phase1Ms,phase2Ms}

ds6> balance --account alice           # alice (shardA) = 100
ds6> balance --account bob             # bob   (shardB) = 100

ds6> txLog                              
ds6> txLog --participant shardA         
```

Для наблюдения log-before-reply «вживую» — в отдельном терминале:
```bash
tail -F data/coordinator/wal.log data/shardA/wal.log
# выполнить transfer в REPL и смотреть порядок строк
```

---

## Сценарий 2 — Abort по голосу участника (VOTE_ABORT)

**Цель:** недостаточный баланс → shardA голосует ABORT → decision=ABORT. В WAL shardA нет `COMMITTED`.

**В REPL:**
```
ds6> setBalance --account alice --amount 50
ds6> setBalance --account bob   --amount 0
ds6> transfer   --from alice --to bob --amount 100
   # → decision=ABORT

ds6> balance --account alice           # 50
ds6> balance --account bob             # 0
ds6> txLog --participant shardA        # ни одного COMMITTED; есть ABORTED
```

---

## Сценарий 3 — Abort по таймауту фазы 1 (safety-first)

**Цель:** shardB записал PREPARED и упал до отправки VOTE → координатор таймаутит → safety-first ABORT. После рестарта shardB replay видит `PREPARED` → `STATUS_QUERY` к координатору → `ABORTED`.

**В REPL:**
```
ds6> setBalance --account alice --amount 200
ds6> setBalance --account bob   --amount 0

ds6> setRpcTimeout --ms 500            # короткий таймаут для скорости
ds6> setRpcRetries --n 1

ds6> crashParticipant --node shardB --hook after-prepared
ds6> transfer --from alice --to bob --amount 100
   # → decision=ABORT (после ретраев и таймаута)

ds6> clusterDump                       # на shardA брони нет; shardB упал
ds6> balance --account alice           # 200
```

В терминале T3 (shardB) — процесс умер. Перезапустить той же командой:
```bash
java -jar target/ds6-0.0.1-SNAPSHOT.jar participant \
    --id=shardB --port=18002 --data-dir=data --coord-host=localhost --coord-port=18000
```

**В REPL (после рестарта shardB):**
```
ds6> txLog --participant shardB
# для этого txId должна появиться запись ABORTED (через STATUS_QUERY к coord)
```

---

## Сценарий 4 — Потеря COMMIT и ретрай фазы 2

**Цель:** растянуть приход COMMIT до shardB через `setDelay` → ретраи координатора пробивают; в итоге commit доезжает. Фаза 2 идемпотентна.

**В REPL:**
```
ds6> setBalance --account alice --amount 200
ds6> setBalance --account bob   --amount 0

ds6> setDelay --component shardB --hook after-prepared --ms 4000
ds6> transfer --from alice --to bob --amount 100
   # координатор шлёт COMMIT shardA сразу, но shardB занят на хуке;
   # ретраит фазу 2 → в итоге COMMIT добивается

ds6> balance --account alice           # 100
ds6> balance --account bob             # 100
ds6> txLog --participant shardB        # PREPARED, затем COMMITTED
```

---

## Сценарий 5 — Crash координатора после DECISION (durable recovery)

**Цель:** координатор записал `DECISION=COMMIT` и упал. Перезапуск с тем же `--data-dir` → recovery читает WAL → дорассылает COMMIT.

**В REPL:**
```
ds6> setBalance --account alice --amount 200
ds6> setBalance --account bob   --amount 0

ds6> crashCoordinator --hook after-decision
ds6> transfer --from alice --to bob --amount 100
   # → ERROR: RPC ... (координатор успел System.exit после DECISION)
```

В T1 — процесс умер. Сверим WAL и перезапустим:
```bash
cat data/coordinator/wal.log
# должно быть: BEGIN, DECISION=COMMIT

java -jar target/ds6-0.0.1-SNAPSHOT.jar coordinator \
    --port=18000 --data-dir=data \
    --shards=shardA=localhost:18001,shardB=localhost:18002,shardC=localhost:18003
```

**В REPL (после рестарта):**
```
ds6> balance --account alice           # 100  (recovery дослал COMMIT)
ds6> balance --account bob             # 100
```

> Альтернатива без `crashCoordinator`: `setDelay --component coord --hook after-decision --ms 5000`, потом `transfer`, в shell вручную `kill -9 $(pgrep -f 'ds6.*coordinator')`.

---

## Сценарий 6 — Blocking problem и safe abort

**Цель:** координатор упал между сбором голосов и записью DECISION. shardA остался в `PREPARED` с висящей бронью. После рестарта координатора safe-abort снимает бронь.

**В REPL:**
```
ds6> setBalance --account alice --amount 200
ds6> setBalance --account bob   --amount 0

ds6> crashCoordinator --hook before-decision
ds6> transfer --from alice --to bob --amount 100
   # → ERROR: RPC ... (координатор упал, не успев записать DECISION)
```

В T1:
```bash
cat data/coordinator/wal.log
# только BEGIN, никакого DECISION

java -jar target/ds6-0.0.1-SNAPSHOT.jar coordinator \
    --port=18000 --data-dir=data \
    --shards=shardA=localhost:18001,shardB=localhost:18002,shardC=localhost:18003

# (после рестарта в WAL появится строка DECISION=ABORT — safe-abort)
cat data/coordinator/wal.log
```

**В REPL (после рестарта):**
```
ds6> balance --account alice           # 200  (бронь снята)
ds6> balance --account bob             # 0
ds6> clusterDump                       # reservations пусты
```

> Подчеркнуть: участник в `PREPARED` **не может** сам выбрать исход — это разрушит атомарность. До рестарта координатора брони висели бы сколь угодно долго (blocking problem).

---

## Сценарий 7 — Crash участника после PREPARED

### 7a. crash после COMMITTED, до ACK

**В REPL:**
```
ds6> setBalance --account alice --amount 200
ds6> setBalance --account bob   --amount 0

ds6> crashParticipant --node shardA --hook after-committed
ds6> transfer --from alice --to bob --amount 100
   # shardA записал COMMITTED, но упал до ACK → coord ретраит
```

В T2 — shardA умер. Сверим WAL и перезапустим:
```bash
cat data/shardA/wal.log               # PREPARED, затем COMMITTED

java -jar target/ds6-0.0.1-SNAPSHOT.jar participant \
    --id=shardA --port=18001 --data-dir=data --coord-host=localhost --coord-port=18000
```

**В REPL:**
```
ds6> balance --account alice           # 100 (баланс восстановлен из WAL)
ds6> balance --account bob             # 100 (повторный COMMIT идемпотентен)
```

### 7b. crash сразу после PREPARED (replay + STATUS_QUERY)

**В REPL (на свежем кластере):**
```
ds6> setBalance --account alice --amount 200
ds6> setBalance --account bob   --amount 0
ds6> crashParticipant --node shardA --hook after-prepared
ds6> transfer --from alice --to bob --amount 100
   # shardA в PREPARED и упал; coord по таймауту → ABORT
```

Перезапустить shardA в T2 (см. выше). **В REPL:**
```
ds6> txLog --participant shardA
# Replay видит PREPARED → STATUS_QUERY у coord → ABORTED дописан
ds6> balance --account alice           # 200 (бронь снята)
```

---

## Сценарий 8 — Durability check (replay балансов)

**Цель:** 50 переводов, kill -9 shardA в случайный момент, рестарт — балансы консистентны.

**В REPL:**
```
ds6> setBalance --account alice --amount 1000
ds6> setBalance --account bob   --amount 0

# Удобнее всего через benchTransfers (запустит 50 переводов в один поток):
ds6> benchTransfers --tx 50 --threads 1 --pool 1 --balance 1000 --amount 10 --scenario durability
```

Параллельно в shell:
```bash
kill -9 $(pgrep -f "ds6.*shardA")
# затем в T2:
java -jar target/ds6-0.0.1-SNAPSHOT.jar participant \
    --id=shardA --port=18001 --data-dir=data --coord-host=localhost --coord-port=18000
```

**В REPL:**
```
ds6> clusterDump
ds6> balance --account bs_1          
```

---

