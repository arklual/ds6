package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

@Component
public class SetRpcRetriesStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public SetRpcRetriesStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_SET_RPC_RETRIES; }

    @Override public Message handle(Message m) {
        coord.setRpcRetries(m.retries == null ? 3 : m.retries);
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = true;
        return resp;
    }
}
