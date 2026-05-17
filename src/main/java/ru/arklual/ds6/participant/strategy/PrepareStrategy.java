package ru.arklual.ds6.participant.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;
import ru.arklual.ds6.participant.Participant;

@Component
public class PrepareStrategy implements ParticipantStrategy {

    private final Participant participant;

    public PrepareStrategy(Participant participant) {
        this.participant = participant;
    }

    @Override public String type() { return MessageTypes.PREPARE; }

    @Override public Message handle(Message m) {
        return participant.onPrepare(m.txId, m.operation);
    }
}
