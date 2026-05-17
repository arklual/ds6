package ru.arklual.ds6.coordinator;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.strategy.CoordinatorStrategy;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class CoordinatorHandler {

    private final Map<String, CoordinatorStrategy> byType;

    public CoordinatorHandler(List<CoordinatorStrategy> strategies) {
        this.byType = strategies.stream()
                .collect(Collectors.toMap(CoordinatorStrategy::type, Function.identity()));
    }

    public Message handle(Message m) {
        CoordinatorStrategy s = byType.get(m.type);
        if (s == null) {
            Message err = Message.of(MessageTypes.RESPONSE);
            err.ok = false;
            err.error = "Unknown type: " + m.type;
            return err;
        }
        return s.handle(m);
    }
}
