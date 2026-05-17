package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

@Component
public class CompactWalStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public CompactWalStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_COMPACT_WAL; }

    @Override public Message handle(Message m) {
        Message resp = Message.of(MessageTypes.RESPONSE);
        if (m.node == null || "coord".equals(m.node)) {
            coord.compactCoordinatorWal();
            resp.ok = true;
        } else {
            Message proxy = Message.of(MessageTypes.ADMIN_COMPACT_WAL);
            Message r = coord.proxyToShard(m.node, proxy);
            resp.ok = r.ok;
            resp.error = r.error;
            resp.payload = r.payload;
        }
        return resp;
    }
}
