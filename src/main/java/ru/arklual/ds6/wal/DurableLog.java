package ru.arklual.ds6.wal;

import java.util.List;

public interface DurableLog {

    void append(WalEntry entry);

    List<WalEntry> readAll();

    void rewrite(List<WalEntry> entries);
}
