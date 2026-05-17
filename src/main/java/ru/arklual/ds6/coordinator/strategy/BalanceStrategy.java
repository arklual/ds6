package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

import java.util.Map;

@Component
public class BalanceStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public BalanceStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_BALANCE; }

    @Override public Message handle(Message m) {
        String account = m.account;
        String shardId = coord.router().shardFor(account);
        Message proxy = Message.of(MessageTypes.ADMIN_DUMP);
        Message r = coord.proxyToShard(shardId, proxy);
        Long balance = 0L;
        if (Boolean.TRUE.equals(r.ok) && r.payload != null) {
            @SuppressWarnings("unchecked")
            Map<String, Object> balances = (Map<String, Object>) r.payload.get("balances");
            if (balances != null && balances.get(account) instanceof Number num) {
                balance = num.longValue();
            }
        }
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = true;
        resp.account = account;
        resp.balance = balance;
        resp.shardId = shardId;
        return resp;
    }
}
