package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class ListTxStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public ListTxStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_LIST_TX; }

    @Override public Message handle(Message m) {
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = true;
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("transactions", coord.snapshotTransactions());
        resp.payload = p;
        return resp;
    }
}
