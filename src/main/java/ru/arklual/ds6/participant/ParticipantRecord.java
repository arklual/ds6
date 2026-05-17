package ru.arklual.ds6.participant;

public final class ParticipantRecord {

    public ParticipantState state;
    public String operation;

    public ParticipantRecord(ParticipantState state, String operation) {
        this.state = state;
        this.operation = operation;
    }
}
