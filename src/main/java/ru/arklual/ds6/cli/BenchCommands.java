package ru.arklual.ds6.cli;

import org.springframework.shell.standard.ShellComponent;
import org.springframework.shell.standard.ShellMethod;
import org.springframework.shell.standard.ShellOption;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@ShellComponent
public class BenchCommands {

    private final CoordClient client;

    public BenchCommands(CoordClient client) {
        this.client = client;
    }

    @ShellMethod(key = "benchTransfers", value = "Run a parallel transfer benchmark")
    public String benchTransfers(
            @ShellOption(value = "--tx", defaultValue = "1000") int tx,
            @ShellOption(value = "--threads", defaultValue = "8") int threads,
            @ShellOption(value = "--pool", defaultValue = "20") int pool,
            @ShellOption(value = "--balance", defaultValue = "100000") long balance,
            @ShellOption(value = "--amount", defaultValue = "100") long amount,
            @ShellOption(value = "--plan-shards", defaultValue = "2") int planShards,
            @ShellOption(value = "--fee-shards", defaultValue = "") String feeShardsCsv,
            @ShellOption(value = "--local", defaultValue = "false") boolean local,
            @ShellOption(value = "--scenario", defaultValue = "default") String scenario,
            @ShellOption(value = "--part", defaultValue = "Z") String part,
            @ShellOption(value = "--shard-count", defaultValue = "3") int shardCount,
            @ShellOption(value = "--results-csv", defaultValue = "benchmarks/results.csv") String resultsCsv,
            @ShellOption(value = "--extra-metric-name", defaultValue = "") String extraName,
            @ShellOption(value = "--extra-metric-value", defaultValue = "") String extraValue) throws IOException {

        List<String> senders = local ? List.of() : pickNames("bs_", pool, 0, shardCount);
        List<String> receivers = local ? List.of() : pickNames("br_", tx, 1, shardCount);
        for (String s : senders) {
            Message setB = Message.of(MessageTypes.CLIENT_SET_BALANCE);
            setB.account = s;
            setB.balance = balance;
            client.call(setB);
        }

        List<String> feeShards = feeShardsCsv == null || feeShardsCsv.isBlank()
                ? List.of() : Arrays.asList(feeShardsCsv.split(","));

        long[] latencies = new long[tx];
        AtomicInteger committed = new AtomicInteger();
        AtomicInteger aborted = new AtomicInteger();
        AtomicInteger errored = new AtomicInteger();
        AtomicInteger idx = new AtomicInteger();

        ExecutorService pool2 = Executors.newFixedThreadPool(threads);
        CountDownLatch latch = new CountDownLatch(tx);
        long t0 = System.currentTimeMillis();

        for (int i = 0; i < tx; i++) {
            pool2.submit(() -> {
                int myIdx = idx.getAndIncrement();
                long start = System.currentTimeMillis();
                try {
                    if (local) {
                        Message m = Message.of(MessageTypes.CLIENT_SET_BALANCE);
                        m.account = "local_dst_" + (myIdx % 8);
                        m.balance = amount;
                        client.call(m);
                        committed.incrementAndGet();
                    } else {
                        String from = senders.get(myIdx % senders.size());
                        String to = receivers.get(myIdx);
                        Message m = Message.of(MessageTypes.CLIENT_TRANSFER);
                        m.from = from;
                        m.to = to;
                        m.amount = amount;
                        if (!feeShards.isEmpty()) {
                            Map<String, Object> p = new LinkedHashMap<>();
                            p.put("feeShards", feeShards);
                            m.payload = p;
                        }
                        Message r = client.call(m);
                        if (Boolean.FALSE.equals(r.ok)) {
                            errored.incrementAndGet();
                        } else if ("COMMIT".equals(r.decision)) {
                            committed.incrementAndGet();
                        } else {
                            aborted.incrementAndGet();
                        }
                    }
                } catch (RuntimeException e) {
                    errored.incrementAndGet();
                } finally {
                    long lat = System.currentTimeMillis() - start;
                    latencies[myIdx] = lat;
                    latch.countDown();
                }
            });
        }
        try {
            latch.await();
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        pool2.shutdown();
        long elapsedMs = Math.max(1, System.currentTimeMillis() - t0);

        long[] sorted = latencies.clone();
        Arrays.sort(sorted);
        long avg = 0;
        for (long l : sorted) {
            avg += l;
        }
        avg = avg / Math.max(1, sorted.length);
        long p50 = percentile(sorted, 50);
        long p95 = percentile(sorted, 95);
        long p99 = percentile(sorted, 99);
        double commitRatio = (double) committed.get() / Math.max(1, tx);
        double abortRatio = (double) aborted.get() / Math.max(1, tx);
        double throughput = committed.get() / (elapsedMs / 1000.0);

        appendCsv(Paths.get(resultsCsv), part, scenario, shardCount, threads, tx,
                throughput, avg, p50, p95, p99, commitRatio, abortRatio,
                extraName, extraValue);

        return String.format(
                "part=%s scenario=%s tx=%d threads=%d shardCount=%d planShards=%d local=%b%n" +
                        "  throughput=%.1f tx/s, avg=%dms p50=%dms p95=%dms p99=%dms%n" +
                        "  commit=%d abort=%d error=%d (commitRatio=%.3f abortRatio=%.3f)",
                part, scenario, tx, threads, shardCount, planShards, local,
                throughput, avg, p50, p95, p99,
                committed.get(), aborted.get(), errored.get(), commitRatio, abortRatio);
    }

    @ShellMethod(key = "benchReplay", value = "Snapshot WAL size for replay benchmark (Part E)")
    public String benchReplay(
            @ShellOption(value = "--shard", defaultValue = "shardA") String shard,
            @ShellOption(value = "--n", defaultValue = "100") int n,
            @ShellOption(value = "--results-csv", defaultValue = "benchmarks/results.csv") String resultsCsv)
            throws IOException {

        Message dump = Message.of(MessageTypes.CLIENT_TX_LOG);
        dump.node = shard;
        Message r = client.call(dump);
        if (!Boolean.TRUE.equals(r.ok)) {
            return "ERROR: " + r.error;
        }
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> entries =
                r.payload == null ? List.of() : (List<Map<String, Object>>) r.payload.get("entries");
        long size = entries == null ? 0 : entries.size();

        appendCsv(Paths.get(resultsCsv), "E", "replay-after-N=" + n, 1, 1, n,
                0, 0, 0, 0, 0, 0, 0,
                "walEntries", String.valueOf(size));

        return "shard=" + shard + " walEntries=" + size
                + " (replayMs visible in participant log on next restart)";
    }

    private static List<String> pickNames(String prefix, int n, int targetMod, int shardCount) {
        List<String> out = new ArrayList<>(n);
        int candidate = 0;
        while (out.size() < n && candidate < 5_000_000) {
            String name = prefix + candidate++;
            int h = ru.arklual.ds6.common.ShardRouter.stableHash(name);
            if (Math.floorMod(h, shardCount) == targetMod) {
                out.add(name);
            }
        }
        if (out.size() < n) {
            throw new IllegalStateException("Could not generate " + n + " names for shard " + targetMod);
        }
        return out;
    }

    private static long percentile(long[] sorted, int p) {
        if (sorted.length == 0) {
            return 0;
        }
        int idx = Math.min(sorted.length - 1, (int) Math.ceil(p / 100.0 * sorted.length) - 1);
        return sorted[Math.max(0, idx)];
    }

    private static void appendCsv(Path path,
                                  String part, String scenario, int shardCount, int threads, int totalTx,
                                  double throughput, long avg, long p50, long p95, long p99,
                                  double commitRatio, double abortRatio,
                                  String extraName, String extraValue) throws IOException {
        Files.createDirectories(path.getParent());
        boolean exists = Files.exists(path) && Files.size(path) > 0;
        StringBuilder sb = new StringBuilder();
        if (!exists) {
            sb.append("part,scenario,shardCount,threads,totalTx,throughputTxPerSec,avgMs,p50Ms,p95Ms,p99Ms,")
              .append("commitRatio,abortRatio,extraMetricName,extraMetricValue\n");
        }
        sb.append(part).append(',')
          .append(scenario).append(',')
          .append(shardCount).append(',')
          .append(threads).append(',')
          .append(totalTx).append(',')
          .append(String.format(java.util.Locale.ROOT, "%.2f", throughput)).append(',')
          .append(avg).append(',')
          .append(p50).append(',')
          .append(p95).append(',')
          .append(p99).append(',')
          .append(String.format(java.util.Locale.ROOT, "%.4f", commitRatio)).append(',')
          .append(String.format(java.util.Locale.ROOT, "%.4f", abortRatio)).append(',')
          .append(extraName).append(',')
          .append(extraValue).append('\n');
        Files.writeString(path, sb.toString(),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
    }
}
