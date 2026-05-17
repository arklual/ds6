package ru.arklual.ds6.network;

import com.fasterxml.jackson.annotation.JsonInclude;
import ru.arklual.ds6.wal.WalEntry;

import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public final class Message {

    public String type;
    public String requestId;
    public String txId;

    public String operation;
    public String vote;
    public String kind;
    public String decision;
    public List<WalEntry.PlanItem> plan;

    public String from;
    public String to;
    public Long amount;

    public String account;
    public Long balance;

    public String component;
    public String hook;
    public Long delayMs;

    public Boolean ok;
    public String error;

    public Integer timeoutMs;
    public Integer retries;

    public String node;
    public String shardId;

    public Map<String, Object> payload;

    public Message() { }

    public static Message of(String type) {
        Message m = new Message();
        m.type = type;
        return m;
    }

    public Message tx(String txId) {
        this.txId = txId;
        return this;
    }

    public Message op(String op) {
        this.operation = op;
        return this;
    }
}
