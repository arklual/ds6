package ru.arklual.ds6.participant.strategy;

import ru.arklual.ds6.network.Message;

public interface ParticipantStrategy {

    String type();

    Message handle(Message m);
}
