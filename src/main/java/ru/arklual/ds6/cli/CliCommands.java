package ru.arklual.ds6.cli;

import org.springframework.shell.standard.ShellComponent;
import org.springframework.shell.standard.ShellMethod;
import org.springframework.shell.standard.ShellOption;
import ru.arklual.ds6.common.JsonCodec;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ShellComponent
public class CliCommands {

    private final CoordClient client;

    public CliCommands(CoordClient client) {
        this.client = client;
    }

    @ShellMethod(key = "transfer", value = "Run a distributed transfer between two accounts")
    public String transfer(
            @ShellOption(value = "--from") String from,
            @ShellOption(value = "--to") String to,
            @ShellOption(value = "--amount") long amount,
            @ShellOption(value = "--fee-shards", defaultValue = "") String feeShards) {
        Message m = Message.of(MessageTypes.CLIENT_TRANSFER);
        m.from = from;
        m.to = to;
        m.amount = amount;
        if (feeShards != null && !feeShards.isBlank()) {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("feeShards", List.of(feeShards.split(",")));
            m.payload = p;
        }
        return format(client.call(m));
    }

    @ShellMethod(key = "balance", value = "Get balance of an account")
    public String balance(@ShellOption(value = "--account") String account) {
        Message m = Message.of(MessageTypes.CLIENT_BALANCE);
        m.account = account;
        Message r = client.call(m);
        return account + " (" + r.shardId + ") = " + r.balance;
    }

    @ShellMethod(key = "setBalance", value = "Set initial balance for an account (debug)")
    public String setBalance(
            @ShellOption(value = "--account") String account,
            @ShellOption(value = "--amount") long amount) {
        Message m = Message.of(MessageTypes.CLIENT_SET_BALANCE);
        m.account = account;
        m.balance = amount;
        return format(client.call(m));
    }

    @ShellMethod(key = "clusterDump", value = "Dump balances, reservations, and tx records across all shards")
    public String clusterDump() {
        Message m = Message.of(MessageTypes.CLIENT_CLUSTER_DUMP);
        Message r = client.call(m);
        return JsonCodec.toJson(r.payload);
    }

    @ShellMethod(key = "listTransactions", value = "List all known txIds with their states")
    public String listTransactions() {
        Message m = Message.of(MessageTypes.CLIENT_LIST_TX);
        Message r = client.call(m);
        return JsonCodec.toJson(r.payload);
    }

    @ShellMethod(key = "txLog", value = "Read WAL of coordinator (default) or a participant")
    public String txLog(@ShellOption(value = "--participant", defaultValue = "") String participant) {
        Message m = Message.of(MessageTypes.CLIENT_TX_LOG);
        if (participant != null && !participant.isBlank()) {
            m.node = participant;
        }
        Message r = client.call(m);
        if (Boolean.FALSE.equals(r.ok)) {
            return "ERROR: " + r.error;
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> entries = (List<Map<String, Object>>) r.payload.get("entries");
        StringBuilder sb = new StringBuilder();
        if (entries != null) {
            for (Map<String, Object> e : entries) {
                sb.append(JsonCodec.toJson(e)).append('\n');
            }
        }
        return sb.toString();
    }

    @ShellMethod(key = "crashCoordinator", value = "Arm a crash hook on the coordinator")
    public String crashCoordinator(@ShellOption(value = "--hook") String hook) {
        Message m = Message.of(MessageTypes.CLIENT_ARM_CRASH);
        m.component = "coord";
        m.hook = hook;
        return format(client.call(m));
    }

    @ShellMethod(key = "crashParticipant", value = "Arm a crash hook on a participant")
    public String crashParticipant(
            @ShellOption(value = "--node") String node,
            @ShellOption(value = "--hook") String hook) {
        Message m = Message.of(MessageTypes.CLIENT_ARM_CRASH);
        m.component = node;
        m.hook = hook;
        return format(client.call(m));
    }

    @ShellMethod(key = "setDelay", value = "Insert sleep on a hook (component = coord or shardId)")
    public String setDelay(
            @ShellOption(value = "--component") String component,
            @ShellOption(value = "--hook") String hook,
            @ShellOption(value = "--ms") long ms) {
        Message m = Message.of(MessageTypes.CLIENT_SET_DELAY);
        m.component = component;
        m.hook = hook;
        m.delayMs = ms;
        return format(client.call(m));
    }

    @ShellMethod(key = "setRpcTimeout", value = "Set coordinator RPC timeout (ms)")
    public String setRpcTimeout(@ShellOption(value = "--ms") int ms) {
        Message m = Message.of(MessageTypes.CLIENT_SET_RPC_TIMEOUT);
        m.timeoutMs = ms;
        return format(client.call(m));
    }

    @ShellMethod(key = "setRpcRetries", value = "Set coordinator RPC retries")
    public String setRpcRetries(@ShellOption(value = "--n") int n) {
        Message m = Message.of(MessageTypes.CLIENT_SET_RPC_RETRIES);
        m.retries = n;
        return format(client.call(m));
    }

    @ShellMethod(key = "compactWal", value = "Compact WAL of coordinator (default) or a participant")
    public String compactWal(@ShellOption(value = "--participant", defaultValue = "") String participant) {
        Message m = Message.of(MessageTypes.CLIENT_COMPACT_WAL);
        if (participant != null && !participant.isBlank()) {
            m.node = participant;
        }
        return format(client.call(m));
    }

    static String format(Message r) {
        if (Boolean.FALSE.equals(r.ok)) {
            return "ERROR: " + r.error;
        }
        StringBuilder sb = new StringBuilder();
        if (r.txId != null)     { append(sb, "txId=" + r.txId); }
        if (r.decision != null) { append(sb, "decision=" + r.decision); }
        if (r.shardId != null)  { append(sb, "shard=" + r.shardId); }
        if (r.balance != null)  { append(sb, "balance=" + r.balance); }
        if (r.payload != null && !r.payload.isEmpty()) {
            append(sb, "payload=" + JsonCodec.toJson(r.payload));
        }
        return sb.length() == 0 ? "ok" : sb.toString();
    }

    private static void append(StringBuilder sb, String s) {
        if (sb.length() > 0) {
            sb.append(' ');
        }
        sb.append(s);
    }
}
