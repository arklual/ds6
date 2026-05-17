package ru.arklual.ds6.coordinator;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ShardAddress {

    public final String host;
    public final int port;

    public ShardAddress(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public static Map<String, ShardAddress> parseMap(String spec) {
        Map<String, ShardAddress> out = new LinkedHashMap<>();
        for (String part : spec.split(",")) {
            String[] kv = part.split("=", 2);
            if (kv.length != 2) {
                throw new IllegalArgumentException("Bad shard spec: " + part);
            }
            String[] hp = kv[1].split(":", 2);
            if (hp.length != 2) {
                throw new IllegalArgumentException("Bad host:port: " + kv[1]);
            }
            out.put(kv[0], new ShardAddress(hp[0], Integer.parseInt(hp[1])));
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("Empty shard spec");
        }
        return out;
    }
}
