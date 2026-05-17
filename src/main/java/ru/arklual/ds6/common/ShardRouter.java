package ru.arklual.ds6.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class ShardRouter {

    private final List<String> shards;

    public ShardRouter(Map<String, String> shardAddresses) {
        TreeMap<String, String> sorted = new TreeMap<>(shardAddresses);
        this.shards = new ArrayList<>(sorted.keySet());
        if (shards.isEmpty()) {
            throw new IllegalArgumentException("Shard map must not be empty");
        }
    }

    public String shardFor(String account) {
        int h = stableHash(account);
        int idx = Math.floorMod(h, shards.size());
        return shards.get(idx);
    }

    public List<String> allShards() {
        return List.copyOf(shards);
    }

    public static int stableHash(String s) {
        int h = 0;
        for (int i = 0; i < s.length(); i++) {
            h += s.charAt(i);
        }
        return h;
    }
}
