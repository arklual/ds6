package ru.arklual.ds6.coordinator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.arklual.ds6.common.Op;
import ru.arklual.ds6.common.ShardRouter;
import ru.arklual.ds6.common.TxIdGen;
import ru.arklual.ds6.network.CrashController;
import ru.arklual.ds6.network.DelayController;
import ru.arklual.ds6.network.Hooks;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;
import ru.arklual.ds6.network.TcpClient;
import ru.arklual.ds6.wal.DurableLog;
import ru.arklual.ds6.wal.WalEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

public final class Coordinator {

    private static final Logger log = LoggerFactory.getLogger(Coordinator.class);

    private final DurableLog wal;
    private final Map<String, ShardAddress> shards;
    private final ShardRouter router;
    private final CrashController crash;
    private final DelayController delays;

    private final Map<String, TxPlan> plans = new ConcurrentHashMap<>();
    private final Map<String, TxState> states = new ConcurrentHashMap<>();

private final EnumMap<TxState, BiConsumer<String, TxPlan>> recoveryStrategies = new EnumMap<>(TxState.class);

    private static final EnumMap<TxState, String> STATUS_DECISIONS = new EnumMap<>(TxState.class);
    static {
        STATUS_DECISIONS.put(TxState.DECIDED_COMMIT, "COMMIT");
        STATUS_DECISIONS.put(TxState.DECIDED_ABORT,  "ABORT");
        STATUS_DECISIONS.put(TxState.COMPLETE,       "COMMIT");
        STATUS_DECISIONS.put(TxState.BEGUN,          "UNKNOWN");
    }

    private volatile int rpcTimeoutMs = 1500;
    private volatile int rpcRetries = 3;

    public Coordinator(DurableLog wal,
                       Map<String, ShardAddress> shards,
                       CrashController crash,
                       DelayController delays) {
        this.wal = wal;
        this.shards = Map.copyOf(shards);
        Map<String, String> dummy = new HashMap<>();
        for (var e : shards.entrySet()) {
            dummy.put(e.getKey(), e.getValue().host + ":" + e.getValue().port);
        }
        this.router = new ShardRouter(dummy);
        this.crash = crash;
        this.delays = delays;

        recoveryStrategies.put(TxState.BEGUN, (txId, plan) -> {
            log.info("Recovery: safe-abort for {} (BEGIN without DECISION)", txId);
            wal.append(WalEntry.decision(txId, "ABORT"));
            states.put(txId, TxState.DECIDED_ABORT);
            if (broadcastPhase2(txId, plan, "ABORT")) {
                wal.append(WalEntry.complete(txId));
                states.put(txId, TxState.COMPLETE);
            }
        });
        recoveryStrategies.put(TxState.DECIDED_COMMIT, (txId, plan) -> {
            log.info("Recovery: resending COMMIT for {}", txId);
            if (broadcastPhase2(txId, plan, "COMMIT")) {
                wal.append(WalEntry.complete(txId));
                states.put(txId, TxState.COMPLETE);
            }
        });
        recoveryStrategies.put(TxState.DECIDED_ABORT, (txId, plan) -> {
            log.info("Recovery: resending ABORT for {}", txId);
            if (broadcastPhase2(txId, plan, "ABORT")) {
                wal.append(WalEntry.complete(txId));
                states.put(txId, TxState.COMPLETE);
            }
        });
    }

    public void setRpcTimeout(int ms) {
        this.rpcTimeoutMs = ms;
    }

    public void setRpcRetries(int n) {
        this.rpcRetries = n;
    }

    public int rpcTimeoutMs() { return rpcTimeoutMs; }
    public int rpcRetries()   { return rpcRetries; }

    public Map<String, ShardAddress> shards() { return shards; }
    public ShardRouter router() { return router; }
    public Map<String, TxState> states() { return states; }
    public Map<String, TxPlan> plans() { return plans; }

    public long replay() {
        long start = System.nanoTime();
        List<WalEntry> entries = wal.readAll();
        Map<String, List<WalEntry>> grouped = new LinkedHashMap<>();
        for (WalEntry e : entries) {
            grouped.computeIfAbsent(e.txId, k -> new ArrayList<>()).add(e);
        }
        for (var entry : grouped.entrySet()) {
            String txId = entry.getKey();
            List<WalEntry> es = entry.getValue();
            WalEntry begin = null;
            WalEntry decision = null;
            boolean complete = false;
            for (WalEntry e : es) {
                if ("BEGIN".equals(e.event)) {
                    begin = e;
                } else if ("DECISION".equals(e.event)) {
                    decision = e;
                } else if ("COMPLETE".equals(e.event)) {
                    complete = true;
                }
            }
            if (begin != null) {
                plans.put(txId, new TxPlan(begin.plan));
            }
            if (complete) {
                states.put(txId, TxState.COMPLETE);
            } else if (decision != null) {
                states.put(txId, "COMMIT".equals(decision.decision) ? TxState.DECIDED_COMMIT : TxState.DECIDED_ABORT);
            } else if (begin != null) {
                states.put(txId, TxState.BEGUN);
            }
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        log.info("Coordinator WAL replay: {} entries, {} txns, {} ms",
                entries.size(), grouped.size(), ms);
        return ms;
    }

    public void rollForward() {
        int skipped = 0, replayed = 0;
        for (var e : new LinkedHashMap<>(states).entrySet()) {
            String txId = e.getKey();
            TxPlan plan = plans.get(txId);
            if (plan == null) {
                continue;
            }
            BiConsumer<String, TxPlan> action = recoveryStrategies.get(e.getValue());
            if (action == null) {
                skipped++;
                continue;
            }
            action.accept(txId, plan);
            replayed++;
        }
        if (skipped + replayed > 0) {
            log.info("Recovery: re-broadcast {} tx, skipped {} COMPLETE tx", replayed, skipped);
        }
    }

    public TransferResult executeTransfer(String from, String to, long amount, List<String> feeShards) {
        String shardFrom = router.shardFor(from);
        String shardTo = router.shardFor(to);
        if (shardFrom.equals(shardTo)) {
            return TransferResult.error("from and to map to the same shard (" + shardFrom + "); choose different accounts");
        }
        List<WalEntry.PlanItem> items = new ArrayList<>();
        items.add(new WalEntry.PlanItem(shardFrom, "DEBIT " + from + " " + amount));
        items.add(new WalEntry.PlanItem(shardTo, "CREDIT " + to + " " + amount));
        if (feeShards != null) {
            for (String fs : feeShards) {
                if (!shards.containsKey(fs)) {
                    return TransferResult.error("Unknown fee shard: " + fs);
                }
                items.add(new WalEntry.PlanItem(fs, "CREDIT fee_" + fs + " 1"));
            }
        }
        String txId = TxIdGen.next();
        TxPlan plan = new TxPlan(items);
        return executePlan(txId, plan);
    }

    public TransferResult executePlan(String txId, TxPlan plan) {
        long startMs = System.currentTimeMillis();
        plans.put(txId, plan);
        wal.append(WalEntry.begin(txId, plan.toPlanItems()));
        states.put(txId, TxState.BEGUN);
        delays.apply(Hooks.AFTER_BEGIN);
        crash.check(Hooks.AFTER_BEGIN);

        long ph1Start = System.currentTimeMillis();
        boolean allCommit = phase1(txId, plan);
        long ph1Ms = System.currentTimeMillis() - ph1Start;

        delays.apply(Hooks.BEFORE_DECISION);
        crash.check(Hooks.BEFORE_DECISION);

        String decision = allCommit ? "COMMIT" : "ABORT";
        wal.append(WalEntry.decision(txId, decision));
        states.put(txId, allCommit ? TxState.DECIDED_COMMIT : TxState.DECIDED_ABORT);

        delays.apply(Hooks.AFTER_DECISION);
        crash.check(Hooks.AFTER_DECISION);

        long ph2Start = System.currentTimeMillis();
        boolean allAck = broadcastPhase2(txId, plan, decision);
        long ph2Ms = System.currentTimeMillis() - ph2Start;

        if (allAck) {
            wal.append(WalEntry.complete(txId));
            states.put(txId, TxState.COMPLETE);
        }

        long total = System.currentTimeMillis() - startMs;
        return new TransferResult(txId, decision, null, total, ph1Ms, ph2Ms);
    }
    private boolean phase1(String txId, TxPlan plan) {
        for (WalEntry.PlanItem it : plan.items()) {
            ShardAddress addr = shards.get(it.node);
            if (addr == null) {
                log.warn("phase1: unknown shard {}", it.node);
                return false;
            }
            Message req = Message.of(MessageTypes.PREPARE);
            req.txId = txId;
            req.operation = it.op;
            try {
                Message resp = TcpClient.call(addr.host, addr.port, req, rpcTimeoutMs, rpcRetries);
                if (!"COMMIT".equals(resp.vote)) {
                    log.info("phase1: {} → {} on {}", txId, resp.vote, it.node);
                    return false;
                }
            } catch (RuntimeException e) {
                log.warn("phase1: PREPARE timeout for {} on {} ({}): safety-first ABORT", txId, it.node, e.getMessage());
                return false;
            }
        }
        return true;
    }
    private boolean broadcastPhase2(String txId, TxPlan plan, String decision) {
        String type = "COMMIT".equals(decision) ? MessageTypes.COMMIT : MessageTypes.ABORT;
        boolean allAck = true;
        for (WalEntry.PlanItem it : plan.items()) {
            ShardAddress addr = shards.get(it.node);
            if (addr == null) {
                allAck = false;
                continue;
            }
            Message req = Message.of(type);
            req.txId = txId;
            try {
                TcpClient.call(addr.host, addr.port, req, rpcTimeoutMs, rpcRetries);
            } catch (RuntimeException e) {
                allAck = false;
                log.warn("phase2: failed to deliver {} to {} for {}: {} (recovery will retry)",
                        type, it.node, txId, e.getMessage());
            }
        }
        return allAck;
    }

    public Message handleStatusQuery(String txId) {
        Message resp = Message.of(MessageTypes.STATUS_RESPONSE);
        resp.txId = txId;
        TxState st = states.get(txId);
        resp.decision = st == null ? "UNKNOWN" : STATUS_DECISIONS.get(st);
        return resp;
    }

    public Message proxyToShard(String shardId, Message m) {
        ShardAddress addr = shards.get(shardId);
        if (addr == null) {
            Message err = Message.of(MessageTypes.RESPONSE);
            err.ok = false;
            err.error = "Unknown shard: " + shardId;
            return err;
        }
        return TcpClient.call(addr.host, addr.port, m, rpcTimeoutMs, rpcRetries);
    }

    public DurableLog wal() {
        return wal;
    }

    public CrashController crashController() {
        return crash;
    }

    public DelayController delayController() {
        return delays;
    }

    public void compactCoordinatorWal() {
        List<WalEntry> kept = new ArrayList<>();
        for (var e : states.entrySet()) {
            TxState st = e.getValue();
            if (st == TxState.COMPLETE) {
                continue;
            }
            TxPlan p = plans.get(e.getKey());
            if (p == null) {
                continue;
            }
            kept.add(WalEntry.begin(e.getKey(), p.toPlanItems()));
            if (st == TxState.DECIDED_COMMIT) {
                kept.add(WalEntry.decision(e.getKey(), "COMMIT"));
            } else if (st == TxState.DECIDED_ABORT) {
                kept.add(WalEntry.decision(e.getKey(), "ABORT"));
            }
        }
        wal.rewrite(kept);
    }

    public record TransferResult(String txId, String decision, String error,
                                 long totalMs, long phase1Ms, long phase2Ms) {

        public static TransferResult error(String msg) {
            return new TransferResult(null, "ERROR", msg, 0, 0, 0);
        }

        public boolean isOk() {
            return error == null;
        }

        public boolean isCommit() {
            return "COMMIT".equals(decision);
        }
    }

    public List<Map<String, Object>> snapshotTransactions() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (var e : states.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("txId", e.getKey());
            row.put("state", e.getValue().name());
            TxPlan p = plans.get(e.getKey());
            row.put("planSize", p == null ? 0 : p.items().size());
            out.add(row);
        }
        Collections.reverse(out);
        return out;
    }
}
