package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

@Component
public class StatusQueryStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public StatusQueryStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.STATUS_QUERY; }

    @Override public Message handle(Message m) {
        return coord.handleStatusQuery(m.txId);
    }
}
