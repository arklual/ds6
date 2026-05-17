package ru.arklual.ds6.wal;

import ru.arklual.ds6.common.JsonCodec;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

public final class FileDurableLog implements DurableLog {

    private final Path path;
    private final Lock lock = new ReentrantLock();

    public FileDurableLog(Path path) {
        this.path = path;
        try {
            Files.createDirectories(path.getParent());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot create WAL directory: " + path.getParent(), e);
        }
    }

    @Override
    public void append(WalEntry entry) {
        byte[] line = (JsonCodec.toJson(entry) + "\n").getBytes(StandardCharsets.UTF_8);
        lock.lock();
        try (FileChannel ch = FileChannel.open(path,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
                StandardOpenOption.APPEND)) {
            ch.write(java.nio.ByteBuffer.wrap(line));
            ch.force(true);
        } catch (IOException e) {
            throw new IllegalStateException("WAL append failed: " + path, e);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public List<WalEntry> readAll() {
        if (!Files.exists(path)) {
            return List.of();
        }
        lock.lock();
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            List<WalEntry> out = new ArrayList<>(lines.size());
            for (String l : lines) {
                if (l.isBlank()) {
                    continue;
                }
                out.add(JsonCodec.fromJson(l, WalEntry.class));
            }
            return out;
        } catch (IOException e) {
            throw new IllegalStateException("WAL read failed: " + path, e);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void rewrite(List<WalEntry> entries) {
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        lock.lock();
        try {
            StringBuilder buf = new StringBuilder();
            for (WalEntry e : entries) {
                buf.append(JsonCodec.toJson(e)).append('\n');
            }
            Files.writeString(tmp, buf.toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.WRITE)) {
                ch.force(true);
            }
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("WAL rewrite failed: " + path, e);
        } finally {
            lock.unlock();
        }
    }

    public Path path() {
        return path;
    }
}
