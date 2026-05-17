package ru.arklual.ds6.participant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.arklual.ds6.common.Op;
import ru.arklual.ds6.network.CrashController;
import ru.arklual.ds6.network.DelayController;
import ru.arklual.ds6.network.Hooks;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;
import ru.arklual.ds6.network.TcpClient;
import ru.arklual.ds6.wal.DurableLog;
import ru.arklual.ds6.wal.WalEntry;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiFunction;
import java.util.function.Consumer;

public final class Participant {

    private static final Logger log = LoggerFactory.getLogger(Participant.class);

    private final String shardId;
    private final DurableLog wal;
    private final CrashController crash;
    private final DelayController delays;
    private final String coordHost;
    private final int coordPort;

    private final Lock lock = new ReentrantLock();
    private final Map<String, Long> balances = new HashMap<>();
    private final Map<String, Reservation> reservations = new HashMap<>();
    private final Map<String, ParticipantRecord> records = new LinkedHashMap<>();

private final Map<String, Consumer<WalEntry>> replayStrategies = new HashMap<>();

    private static final EnumMap<ParticipantState, String> VOTE_FOR_EXISTING = new EnumMap<>(ParticipantState.class);
    static {
        VOTE_FOR_EXISTING.put(ParticipantState.PREPARED,  "COMMIT");
        VOTE_FOR_EXISTING.put(ParticipantState.COMMITTED, "COMMIT");
        VOTE_FOR_EXISTING.put(ParticipantState.ABORTED,   "ABORT");
    }

    private static final EnumMap<Op.Kind, BiFunction<Long, Long, Long>> BALANCE_UPDATES =
            new EnumMap<>(Op.Kind.class);
    static {
        BALANCE_UPDATES.put(Op.Kind.DEBIT,  (bal, amt) -> bal - amt);
        BALANCE_UPDATES.put(Op.Kind.CREDIT, (bal, amt) -> bal + amt);
    }

    public Participant(String shardId,
                       DurableLog wal,
                       CrashController crash,
                       DelayController delays,
                       String coordHost,
                       int coordPort) {
        this.shardId = shardId;
        this.wal = wal;
        this.crash = crash;
        this.delays = delays;
        this.coordHost = coordHost;
        this.coordPort = coordPort;

        replayStrategies.put("PREPARED",    this::replayPrepared);
        replayStrategies.put("COMMITTED",   this::replayCommitted);
        replayStrategies.put("ABORTED",     this::replayAborted);
        replayStrategies.put("SET_BALANCE", this::replaySetBalance);
    }

    public String shardId() {
        return shardId;
    }

    public long replay() {
        long start = System.nanoTime();
        List<WalEntry> entries = wal.readAll();
        lock.lock();
        try {
            for (WalEntry e : entries) {
                applyReplay(e);
            }
        } finally {
            lock.unlock();
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        log.info("[{}] WAL replay: {} entries in {} ms", shardId, entries.size(), ms);
        return ms;
    }

    private void applyReplay(WalEntry e) {
        Consumer<WalEntry> strategy = replayStrategies.get(e.event);
        if (strategy == null) {
            log.warn("[{}] Unknown WAL event {} for tx {}", shardId, e.event, e.txId);
            return;
        }
        strategy.accept(e);
    }

    private void replayPrepared(WalEntry e) {
        records.put(e.txId, new ParticipantRecord(ParticipantState.PREPARED, e.operation));
        Op op = Op.parse(e.operation);
        if (op.kind() == Op.Kind.DEBIT) {
            reservations.put(e.txId, new Reservation(op.account(), op.amount()));
        }
    }

    private void replayCommitted(WalEntry e) {
        applyCommit(e.txId, Op.parse(e.operation));
        records.put(e.txId, new ParticipantRecord(ParticipantState.COMMITTED, e.operation));
    }

    private void replaySetBalance(WalEntry e) {
        balances.put(e.account, e.balance == null ? 0L : e.balance);
    }

    private void replayAborted(WalEntry e) {
        reservations.remove(e.txId);
        if (e.operation != null) {
            records.put(e.txId, new ParticipantRecord(ParticipantState.ABORTED, e.operation));
        } else if (records.containsKey(e.txId)) {
            records.get(e.txId).state = ParticipantState.ABORTED;
        }
    }

    public void recoverPreparedTransactions(int timeoutMs, int retries) {
        List<String> pending;
        lock.lock();
        try {
            pending = new ArrayList<>();
            for (var e : records.entrySet()) {
                if (e.getValue().state == ParticipantState.PREPARED) {
                    pending.add(e.getKey());
                }
            }
        } finally {
            lock.unlock();
        }
        if (pending.isEmpty()) {
            return;
        }
        log.info("[{}] PREPARED-without-final tx after replay: {}", shardId, pending);
        for (String txId : pending) {
            try {
                Message q = Message.of(MessageTypes.STATUS_QUERY);
                q.txId = txId;
                q.shardId = shardId;
                Message r = TcpClient.call(coordHost, coordPort, q, timeoutMs, retries);
                String decision = r.decision;
                if ("COMMIT".equals(decision)) {
                    onCommit(txId);
                } else if ("ABORT".equals(decision)) {
                    onAbort(txId);
                } else {
                    log.warn("[{}] STATUS_QUERY for {} returned UNKNOWN — staying PREPARED (blocking problem)",
                            shardId, txId);
                }
            } catch (RuntimeException e) {
                log.warn("[{}] STATUS_QUERY for {} failed: {} — staying PREPARED",
                        shardId, txId, e.toString());
            }
        }
    }

    public Message onPrepare(String txId, String operation) {
        Message resp = Message.of(MessageTypes.VOTE);
        resp.txId = txId;
        lock.lock();
        try {
            ParticipantRecord r = records.get(txId);
            if (r != null) {
                String vote = VOTE_FOR_EXISTING.get(r.state);
                if (vote == null) {
                    throw new IllegalStateException("Unexpected stored state: " + r.state);
                }
                resp.vote = vote;
                return resp;
            }
            Op op = Op.parse(operation);
            boolean ok = canPrepare(op);
            if (!ok) {
                wal.append(WalEntry.aborted(txId, operation));
                records.put(txId, new ParticipantRecord(ParticipantState.ABORTED, operation));
                resp.vote = "ABORT";
                log.info("[{}] PREPARE {} → VOTE_ABORT (insufficient funds)", shardId, txId);
                return resp;
            }
            if (op.kind() == Op.Kind.DEBIT) {
                reservations.put(txId, new Reservation(op.account(), op.amount()));
            }
            wal.append(WalEntry.prepared(txId, operation));
            records.put(txId, new ParticipantRecord(ParticipantState.PREPARED, operation));
            resp.vote = "COMMIT";
            log.info("[{}] PREPARE {} → VOTE_COMMIT (op={})", shardId, txId, operation);
        } finally {
            lock.unlock();
        }
        delays.apply(Hooks.AFTER_PREPARED);
        crash.check(Hooks.AFTER_PREPARED);
        return resp;
    }

    public Message onCommit(String txId) {
        Message resp = Message.of(MessageTypes.ACK);
        resp.txId = txId;
        resp.kind = "COMMITTED";
        lock.lock();
        try {
            ParticipantRecord r = records.get(txId);
            if (r == null) {
                resp.ok = false;
                resp.error = "Unknown txId (protocol violation)";
                return resp;
            }
            if (r.state == ParticipantState.COMMITTED) {
                return resp;
            }
            if (r.state == ParticipantState.ABORTED) {
                resp.ok = false;
                resp.error = "Cannot commit an aborted tx";
                return resp;
            }
            Op op = Op.parse(r.operation);
            applyCommit(txId, op);
            wal.append(WalEntry.committed(txId, r.operation));
            r.state = ParticipantState.COMMITTED;
            log.info("[{}] COMMIT {} → applied {}", shardId, txId, r.operation);
        } finally {
            lock.unlock();
        }
        delays.apply(Hooks.AFTER_COMMITTED);
        crash.check(Hooks.AFTER_COMMITTED);
        return resp;
    }

    public Message onAbort(String txId) {
        Message resp = Message.of(MessageTypes.ACK);
        resp.txId = txId;
        resp.kind = "ABORTED";
        lock.lock();
        try {
            ParticipantRecord r = records.get(txId);
            if (r == null) {
                wal.append(WalEntry.aborted(txId, null));
                records.put(txId, new ParticipantRecord(ParticipantState.ABORTED, null));
                return resp;
            }
            if (r.state == ParticipantState.ABORTED) {
                return resp;
            }
            if (r.state == ParticipantState.COMMITTED) {
                resp.ok = false;
                resp.error = "Cannot abort a committed tx";
                return resp;
            }
            reservations.remove(txId);
            wal.append(WalEntry.aborted(txId, r.operation));
            r.state = ParticipantState.ABORTED;
            log.info("[{}] ABORT {} → reservation released", shardId, txId);
        } finally {
            lock.unlock();
        }
        return resp;
    }

    private boolean canPrepare(Op op) {
        if (op.kind() == Op.Kind.CREDIT) {
            return true;
        }
        long available = balances.getOrDefault(op.account(), 0L);
        long held = sumReservations(op.account());
        return available - held >= op.amount();
    }

    private long sumReservations(String account) {
        long sum = 0L;
        for (Reservation r : reservations.values()) {
            if (r.account().equals(account)) {
                sum += r.amount();
            }
        }
        return sum;
    }

    private void applyCommit(String txId, Op op) {
        long bal = balances.getOrDefault(op.account(), 0L);
        balances.put(op.account(), BALANCE_UPDATES.get(op.kind()).apply(bal, op.amount()));
        reservations.remove(txId);
    }

    public Message onAdminSetBalance(String account, Long balance) {
        Message resp = Message.of(MessageTypes.RESPONSE);
        long value = balance == null ? 0L : balance;
        lock.lock();
        try {
            wal.append(WalEntry.setBalance(account, value));
            balances.put(account, value);
        } finally {
            lock.unlock();
        }
        resp.ok = true;
        return resp;
    }

    public Message onAdminDump() {
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = true;
        lock.lock();
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("shardId", shardId);
            payload.put("balances", new LinkedHashMap<>(balances));
            Map<String, Object> resv = new LinkedHashMap<>();
            for (var e : reservations.entrySet()) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("account", e.getValue().account());
                r.put("amount", e.getValue().amount());
                resv.put(e.getKey(), r);
            }
            payload.put("reservations", resv);
            Map<String, Object> recs = new LinkedHashMap<>();
            for (var e : records.entrySet()) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("state", e.getValue().state.name());
                r.put("operation", e.getValue().operation);
                recs.put(e.getKey(), r);
            }
            payload.put("records", recs);
            resp.payload = payload;
        } finally {
            lock.unlock();
        }
        return resp;
    }

    public Message onAdminTxLog() {
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = true;
        Map<String, Object> p = new LinkedHashMap<>();
        List<WalEntry> entries = wal.readAll();
        List<Object> list = new ArrayList<>(entries.size());
        for (WalEntry e : entries) {
            list.add(ru.arklual.ds6.common.JsonCodec.asMap(ru.arklual.ds6.common.JsonCodec.toJson(e)));
        }
        p.put("entries", list);
        resp.payload = p;
        return resp;
    }

    public Message onAdminSetDelay(String hook, Long ms) {
        delays.set(hook, ms == null ? 0L : ms);
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = true;
        return resp;
    }

    public Message onAdminArmCrash(String hook) {
        crash.arm(hook);
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = true;
        return resp;
    }

    public Message onAdminCompactWal() {
        Message resp = Message.of(MessageTypes.RESPONSE);
        lock.lock();
        try {
            List<WalEntry> kept = new ArrayList<>();
            for (var b : balances.entrySet()) {
                kept.add(WalEntry.setBalance(b.getKey(), b.getValue()));
            }
            for (var e : records.entrySet()) {
                if (e.getValue().state == ParticipantState.PREPARED) {
                    kept.add(WalEntry.prepared(e.getKey(), e.getValue().operation));
                }
            }
            wal.rewrite(kept);
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("kept", kept.size());
            resp.payload = p;
        } finally {
            lock.unlock();
        }
        resp.ok = true;
        return resp;
    }
}
