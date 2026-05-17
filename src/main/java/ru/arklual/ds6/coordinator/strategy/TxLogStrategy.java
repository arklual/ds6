package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.common.JsonCodec;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;
import ru.arklual.ds6.wal.WalEntry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class TxLogStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public TxLogStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_TX_LOG; }

    @Override public Message handle(Message m) {
        Message resp = Message.of(MessageTypes.RESPONSE);
        Map<String, Object> p = new LinkedHashMap<>();
        if (m.node == null) {
            List<WalEntry> entries = coord.wal().readAll();
            List<Object> list = new ArrayList<>(entries.size());
            for (WalEntry e : entries) {
                list.add(JsonCodec.asMap(JsonCodec.toJson(e)));
            }
            p.put("entries", list);
            resp.ok = true;
        } else {
            Message proxy = Message.of(MessageTypes.ADMIN_TX_LOG);
            Message r = coord.proxyToShard(m.node, proxy);
            resp.ok = r.ok;
            resp.error = r.error;
            if (r.payload != null) {
                p.putAll(r.payload);
            }
        }
        resp.payload = p;
        return resp;
    }
}
