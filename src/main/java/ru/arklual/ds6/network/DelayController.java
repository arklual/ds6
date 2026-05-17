package ru.arklual.ds6.network;

import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public final class DelayController {

    private final Map<String, Long> delays = new ConcurrentHashMap<>();

    public void set(String hook, long ms) {
        if (ms <= 0) {
            delays.remove(hook);
        } else {
            delays.put(hook, ms);
        }
    }

    public long get(String hook) {
        Long v = delays.get(hook);
        return v == null ? 0L : v;
    }

    public void apply(String hook) {
        long ms = get(hook);
        if (ms > 0) {
            try {
                Thread.sleep(ms);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public Map<String, Long> snapshot() {
        return Map.copyOf(delays);
    }
}
