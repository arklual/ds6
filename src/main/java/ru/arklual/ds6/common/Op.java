package ru.arklual.ds6.common;

public record Op(Kind kind, String account, long amount) {

    public enum Kind { DEBIT, CREDIT }

    public static Op parse(String s) {
        String[] parts = s.split("\\s+");
        if (parts.length != 3) {
            throw new IllegalArgumentException("Bad operation: " + s);
        }
        Kind k = Kind.valueOf(parts[0]);
        String acc = parts[1];
        long amt = Long.parseLong(parts[2]);
        if (amt <= 0) {
            throw new IllegalArgumentException("Operation amount must be positive: " + s);
        }
        return new Op(k, acc, amt);
    }

    public String format() {
        return kind.name() + " " + account + " " + amount;
    }
}
