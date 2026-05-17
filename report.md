# Benchmark Report

Сырые данные → [`benchmarks/results.csv`](benchmarks/results.csv).

| part | scenario               | shards | thr | totalTx | tx/s   | avg | p50 | p95 | p99 | commit | abort | extra |
|------|------------------------|-------:|----:|--------:|-------:|----:|----:|----:|----:|-------:|------:|-------|
| A    | scaling-2shards        |      3 |   8 |    2000 |   36.7 | 218 | 218 | 242 | 250 |  1.00  | 0.00  | planShards=2 |
| A    | scaling-3shards        |      3 |   8 |    2000 |   28.4 | 281 | 284 | 319 | 335 |  1.00  | 0.00  | planShards=3 |
| A    | scaling-5shards        |      5 |   8 |    2000 |   24.3 | 328 | 332 | 396 | 430 |  1.00  | 0.00  | planShards=5 |
| B    | abort-balance-1000     |      3 |   8 |    2000 |    7.7 | 156 | 155 | 217 | 238 |  0.15  | 0.85  | senderBalance=1000 |
| B    | abort-balance-100      |      3 |   8 |    2000 |    0.8 | 147 | 150 | 194 | 210 |  0.02  | 0.98  | senderBalance=100  |
| B    | abort-balance-50       |      3 |   8 |    2000 |    0.0 | 146 | 152 | 194 | 212 |  0.00  | 1.00  | senderBalance=50   |
| C    | contention-pool-50     |      3 |  16 |    2000 |   37.8 | 422 | 420 | 467 | 523 |  1.00  | 0.00  | senderPool=50 |
| C    | contention-pool-5      |      3 |  16 |    2000 |   37.9 | 421 | 422 | 467 | 486 |  1.00  | 0.00  | senderPool=5  |
| C    | contention-pool-1      |      3 |  16 |    2000 |   37.3 | 428 | 426 | 493 | 555 |  1.00  | 0.00  | senderPool=1  |
| D    | local-baseline (no 2PC)|      1 |   8 |    2000 | 2070.4 |   3 |   3 |   3 |   4 |  1.00  | 0.00  | protocol=local |
| E    | warmup-100             |      3 |   4 |     100 |   45.7 |  87 |  86 | 109 | 127 |  1.00  | 0.00  | walPopulation=100 |
| E    | replay-after-N=100     |      1 |   1 |     100 |      — |   — |   — |   — |   — |    —   |   —   | walReplayMs=134   |
| E    | warmup-10000           |      3 |  16 |   10000 |   44.7 | 357 | 357 | 397 | 444 |  1.00  | 0.00  | walPopulation=10000 |
| E    | replay-after-N=10000   |      1 |   1 |   10000 |      — |   — |   — |   — |   — |    —   |   —   | walReplayMs=213   |

---

## График 1 — Часть A. Throughput и latency vs число участников

![Part A](benchmarks/figures/part-a-scaling.png)

Critical path: `BEGIN.fsync + N × (PREPARE RTT + PREPARED.fsync) + DECISION.fsync + N × (COMMIT RTT + COMMITTED.fsync)`. Для 2 шардов это 5 fsync + 4 RTT, для 5 — 11 fsync + 10 RTT. Throughput при `threads=8` ≈ `threads/latency`, поэтому tx/s падает с 36.7 → 24.3.

---

## График 2 — Часть B. abortRatio vs начальный баланс

![Part B](benchmarks/figures/part-b-abort-ratio.png)

ABORT по VOTE «дешевле» COMMIT (146 vs 156 мс avg) — нет фазы 2 commit с её лишним fsync на каждом участнике. Цифры строго соответствуют ёмкости: pool=30, balance=1000 → максимум 300 успешных на 2000 → commit=0.15. Balance=100 → 30 успешных → commit=0.015. Balance=50 → 0 успешных → commit=0.00.

---

## График 3 — Часть C. Throughput и p95 vs размер пула отправителей

![Part C](benchmarks/figures/part-c-contention.png)

Reservation на DEBIT — это «логическая блокировка» внутри фазы prepare. При огромном балансе и быстрых хуках lock освобождается за миллисекунды, поэтому throughput почти не реагирует на размер пула (37.3–37.9 tx/s). Но при `pool=1` p95 подрос с 467 до 493 мс — это и есть видимая конкуренция на один счёт. Чтобы выпукло показать рост `abortRatio` от contention — снизить баланс близко к amount (Часть B) или добавить `setDelay shardA after-prepared 100`.

Связь с blocking problem: если координатор упал между фазами (сценарий 6), бронь висит. На горячем счёте это последовательно аборит конкурирующие DEBIT'ы, пока coord не вернётся и safe-abort не освободит бронь.

---

## График 4 — Часть D. 2PC vs локальная операция

![Part D](benchmarks/figures/part-d-2pc-vs-local.png)

2PC обходится в **~56× меньший throughput** (2070 vs 37 tx/s) и **~72× больший avg-latency** (3 vs 218 мс). Цена атомарности:
* минимум 2 RTT (PREPARE + COMMIT),
* минимум 5 fsync на 2-shard tx (BEGIN, 2×PREPARED, DECISION, 2×COMMITTED),
* в нашей реализации одно RPC = одно TCP-соединение → накладные расходы на open/close.

Взамен — атомарность распределённой транзакции и переживание `kill -9` (сценарии 5–8).

---

## График 5 — Часть E. Replay WAL vs объём WAL

![Part E](benchmarks/figures/part-e-replay.png)

100 строк → 134 мс, 10 000 строк → 213 мс. Рост сублинейный — большая часть 134 мс это constant overhead (JVM startup, открытие файла, Jackson). На полезную работу остаётся ≈80 мс на 10K строк (≈8 мкс/строка). Экстраполяция: 100K → ~1 с, 1M → ~8 с. Отсюда мотивация log compaction

---

## Итоговые trade-offs

1. **Latency 2PC растёт с числом участников.** Координатор последовательно ждёт голосов и ACK'ов; каждый шаг = RTT + fsync. Самый медленный участник диктует темп. Из цифр: 218 → 281 → 328 мс avg для 2/3/5.
2. **ABORT по голосу дешевле COMMIT.** ABORT обрывает протокол после фазы 1, COMMIT же ещё применяет операцию и пишет `COMMITTED` (доп. fsync на каждый участник). Замер: 146 vs 156 мс.
3. **Reservations создают логическую блокировку.** Резервация уменьшает available balance для всех конкурирующих транзакций. Если первая зависла в `PREPARED` — следующие DEBIT'ы с того же счёта аборятся. В Части B это и даёт abortRatio=0.85 на 30 senders × 10 max commits.
4. **2PC принципиально дороже локальной операции.** 2 RTT + 5 fsync vs 0/0. Замер: 37 vs 2070 tx/s.
5. **При долгом блокировании участника в `PREPARED`** throughput на горячем счёте → 0 commit/sec, пока кто-то не разморозит бронь (recovery координатора safe-abort'ом). Других счетов это не касается.
