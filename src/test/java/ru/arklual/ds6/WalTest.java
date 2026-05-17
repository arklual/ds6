package ru.arklual.ds6;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.arklual.ds6.wal.FileDurableLog;
import ru.arklual.ds6.wal.WalEntry;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WalTest {

    @Test
    void appendThenReplayRoundtrip(@TempDir Path tmp) {
        FileDurableLog log = new FileDurableLog(tmp.resolve("wal.log"));
        log.append(WalEntry.prepared("t1", "DEBIT alice 100"));
        log.append(WalEntry.committed("t1", "DEBIT alice 100"));

        List<WalEntry> read = log.readAll();
        assertEquals(2, read.size());
        assertEquals("PREPARED", read.get(0).event);
        assertEquals("COMMITTED", read.get(1).event);
        assertEquals("t1", read.get(0).txId);
        assertEquals("DEBIT alice 100", read.get(1).operation);
    }

    @Test
    void rewriteAtomicallyReplacesFile(@TempDir Path tmp) {
        FileDurableLog log = new FileDurableLog(tmp.resolve("wal.log"));
        log.append(WalEntry.prepared("t1", "DEBIT a 1"));
        log.append(WalEntry.aborted("t1", "DEBIT a 1"));
        log.append(WalEntry.prepared("t2", "CREDIT b 1"));

        log.rewrite(List.of(WalEntry.prepared("t2", "CREDIT b 1")));
        List<WalEntry> read = log.readAll();
        assertEquals(1, read.size());
        assertEquals("t2", read.get(0).txId);
    }
}
