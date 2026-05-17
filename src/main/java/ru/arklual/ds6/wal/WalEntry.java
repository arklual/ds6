package ru.arklual.ds6.wal;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.NON_NULL)
public final class WalEntry {

    public String txId;
    public String event;
    public List<PlanItem> plan;
    public String decision;
    public String operation;
    public String account;
    public Long balance;

    public WalEntry() { }

    public static WalEntry setBalance(String account, long balance) {
        WalEntry e = new WalEntry();
        e.event = "SET_BALANCE";
        e.account = Objects.requireNonNull(account);
        e.balance = balance;
        return e;
    }

    public static WalEntry begin(String txId, List<PlanItem> plan) {
        WalEntry e = new WalEntry();
        e.txId = Objects.requireNonNull(txId);
        e.event = "BEGIN";
        e.plan = Objects.requireNonNull(plan);
        return e;
    }

    public static WalEntry decision(String txId, String decision) {
        WalEntry e = new WalEntry();
        e.txId = Objects.requireNonNull(txId);
        e.event = "DECISION";
        e.decision = Objects.requireNonNull(decision);
        return e;
    }

    public static WalEntry prepared(String txId, String operation) {
        WalEntry e = new WalEntry();
        e.txId = Objects.requireNonNull(txId);
        e.event = "PREPARED";
        e.operation = Objects.requireNonNull(operation);
        return e;
    }

    public static WalEntry committed(String txId, String operation) {
        WalEntry e = new WalEntry();
        e.txId = Objects.requireNonNull(txId);
        e.event = "COMMITTED";
        e.operation = Objects.requireNonNull(operation);
        return e;
    }

    public static WalEntry aborted(String txId, String operation) {
        WalEntry e = new WalEntry();
        e.txId = Objects.requireNonNull(txId);
        e.event = "ABORTED";
        e.operation = operation;
        return e;
    }

    public static WalEntry complete(String txId) {
        WalEntry e = new WalEntry();
        e.txId = Objects.requireNonNull(txId);
        e.event = "COMPLETE";
        return e;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class PlanItem {
        public String node;
        public String op;

        public PlanItem() { }

        public PlanItem(String node, String op) {
            this.node = node;
            this.op = op;
        }
    }
}
