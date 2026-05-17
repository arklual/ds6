package ru.arklual.ds6.coordinator;

public enum TxState {
    BEGUN,
    DECIDED_COMMIT,
    DECIDED_ABORT,
    COMPLETE
}
