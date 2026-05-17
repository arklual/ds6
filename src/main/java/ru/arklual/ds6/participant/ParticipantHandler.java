package ru.arklual.ds6.participant;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;
import ru.arklual.ds6.participant.strategy.ParticipantStrategy;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class ParticipantHandler {

    private final Map<String, ParticipantStrategy> byType;

    public ParticipantHandler(List<ParticipantStrategy> strategies) {
        this.byType = strategies.stream()
                .collect(Collectors.toMap(ParticipantStrategy::type, Function.identity()));
    }

    public Message handle(Message m) {
        ParticipantStrategy s = byType.get(m.type);
        if (s == null) {
            Message err = Message.of(MessageTypes.RESPONSE);
            err.ok = false;
            err.error = "Unknown type: " + m.type;
            return err;
        }
        return s.handle(m);
    }
}
