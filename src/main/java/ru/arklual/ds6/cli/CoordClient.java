package ru.arklual.ds6.cli;

import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.TcpClient;

public final class CoordClient {

    private final String host;
    private final int port;
    private volatile int timeoutMs = 10_000;
    private volatile int retries = 1;

    public CoordClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public Message call(Message m) {
        return TcpClient.call(host, port, m, timeoutMs, retries);
    }

    public Message call(Message m, int timeoutMs, int retries) {
        return TcpClient.call(host, port, m, timeoutMs, retries);
    }

    public void setTimeoutMs(int ms) { this.timeoutMs = ms; }
    public void setRetries(int n) { this.retries = n; }
    public String host() { return host; }
    public int port() { return port; }
}
