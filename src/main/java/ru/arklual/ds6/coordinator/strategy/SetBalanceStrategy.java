package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

@Component
public class SetBalanceStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public SetBalanceStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_SET_BALANCE; }

    @Override public Message handle(Message m) {
        String account = m.account;
        String shardId = coord.router().shardFor(account);
        Message proxy = Message.of(MessageTypes.ADMIN_SET_BALANCE);
        proxy.account = account;
        proxy.balance = m.balance;
        Message r = coord.proxyToShard(shardId, proxy);
        Message resp = Message.of(MessageTypes.RESPONSE);
        resp.ok = r.ok;
        resp.error = r.error;
        resp.shardId = shardId;
        return resp;
    }
}
