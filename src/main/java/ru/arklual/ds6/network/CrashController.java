package ru.arklual.ds6.network;

public final class CrashController {

    private volatile String armed;

    public void arm(String hook) {
        this.armed = hook;
    }

    public void disarm() {
        this.armed = null;
    }

    public String armedHook() {
        return armed;
    }

    public void check(String hook) {
        String a = armed;
        if (a != null && a.equals(hook)) {
            armed = null;
            System.err.println("CRASH HOOK " + hook + " — calling System.exit(137)");
            System.exit(137);
        }
    }
}
