package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

@Component
public class SetRpcTimeoutStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public SetRpcTimeoutStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_SET_RPC_TIMEOUT; }

    @Override public Message handle(Message m) {
        coord.setRpcTimeout(m.timeoutMs == null ? 1500 : m.timeoutMs);
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = true;
        return resp;
    }
}
