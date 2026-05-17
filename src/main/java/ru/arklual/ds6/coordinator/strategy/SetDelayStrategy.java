package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

@Component
public class SetDelayStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public SetDelayStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_SET_DELAY; }

    @Override public Message handle(Message m) {
        Message resp = Message.of(MessageTypes.RESPONSE);
        if ("coord".equals(m.component)) {
            coord.delayController().set(m.hook, m.delayMs == null ? 0L : m.delayMs);
            resp.ok = true;
        } else if (coord.shards().containsKey(m.component)) {
            Message proxy = Message.of(MessageTypes.ADMIN_SET_DELAY);
            proxy.hook = m.hook;
            proxy.delayMs = m.delayMs;
            Message r = coord.proxyToShard(m.component, proxy);
            resp.ok = r.ok;
            resp.error = r.error;
        } else {
            resp.ok = false;
            resp.error = "Unknown component: " + m.component;
        }
        return resp;
    }
}
