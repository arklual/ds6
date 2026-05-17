package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class ClusterDumpStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public ClusterDumpStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_CLUSTER_DUMP; }

    @Override public Message handle(Message m) {
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = true;
        Map<String, Object> p = new LinkedHashMap<>();
        Map<String, Object> shards = new LinkedHashMap<>();
        for (String id : coord.shards().keySet()) {
            Message proxy = Message.of(MessageTypes.ADMIN_DUMP);
            try {
                Message r = coord.proxyToShard(id, proxy);
                shards.put(id, r.payload);
            } catch (RuntimeException e) {
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("error", e.getMessage());
                shards.put(id, err);
            }
        }
        p.put("shards", shards);
        Map<String, Object> coordSnap = new LinkedHashMap<>();
        coordSnap.put("transactions", coord.snapshotTransactions());
        coordSnap.put("rpcTimeoutMs", coord.rpcTimeoutMs());
        coordSnap.put("rpcRetries", coord.rpcRetries());
        coordSnap.put("delays", coord.delayController().snapshot());
        coordSnap.put("armedCrash", coord.crashController().armedHook());
        p.put("coordinator", coordSnap);
        resp.payload = p;
        return resp;
    }
}
