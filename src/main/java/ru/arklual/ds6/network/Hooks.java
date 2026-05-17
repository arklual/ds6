package ru.arklual.ds6.network;

public final class Hooks {

    private Hooks() { }

    public static final String AFTER_BEGIN     = "after-begin";
    public static final String BEFORE_DECISION = "before-decision";
    public static final String AFTER_DECISION  = "after-decision";

    public static final String AFTER_PREPARED  = "after-prepared";
    public static final String AFTER_COMMITTED = "after-committed";
}
