package ru.arklual.ds6.wal;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public final class InMemoryDurableLog implements DurableLog {

    private final List<WalEntry> entries = new ArrayList<>();
    private final Lock lock = new ReentrantLock();

    @Override
    public void append(WalEntry entry) {
        lock.lock();
        try {
            entries.add(entry);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public List<WalEntry> readAll() {
        lock.lock();
        try {
            return List.copyOf(entries);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void rewrite(List<WalEntry> newEntries) {
        lock.lock();
        try {
            entries.clear();
            entries.addAll(newEntries);
        } finally {
            lock.unlock();
        }
    }
}
