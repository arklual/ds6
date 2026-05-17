package ru.arklual.ds6.common;

import java.util.concurrent.atomic.AtomicLong;

public final class TxIdGen {

    private static final AtomicLong COUNTER = new AtomicLong(0);
    private static final char[] ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789".toCharArray();

    private TxIdGen() { }

    public static String next() {
        long n = COUNTER.incrementAndGet();
        StringBuilder sb = new StringBuilder(8);
        long bits = n ^ System.nanoTime();
        for (int i = 0; i < 4; i++) {
            sb.append(ALPHABET[(int) Math.floorMod(bits, ALPHABET.length)]);
            bits /= ALPHABET.length;
        }
        sb.append(Long.toString(n, 36));
        return sb.toString();
    }
}
