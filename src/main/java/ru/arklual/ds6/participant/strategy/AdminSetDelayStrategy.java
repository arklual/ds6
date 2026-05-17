package ru.arklual.ds6.participant.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;
import ru.arklual.ds6.participant.Participant;

@Component
public class AdminSetDelayStrategy implements ParticipantStrategy {

    private final Participant participant;

    public AdminSetDelayStrategy(Participant participant) {
        this.participant = participant;
    }

    @Override public String type() { return MessageTypes.ADMIN_SET_DELAY; }

    @Override public Message handle(Message m) {
        return participant.onAdminSetDelay(m.hook, m.delayMs);
    }
}
