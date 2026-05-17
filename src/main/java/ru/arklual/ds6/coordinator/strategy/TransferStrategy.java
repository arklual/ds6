package ru.arklual.ds6.coordinator.strategy;

import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class TransferStrategy implements CoordinatorStrategy {

    private final Coordinator coord;

    public TransferStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_TRANSFER; }

    @Override public Message handle(Message m) {
        Message resp = Message.of(MessageTypes.RESPONSE);
        if (m.from == null || m.to == null || m.amount == null) {
            resp.ok = false;
            resp.error = "transfer requires from, to, amount";
            return resp;
        }
        @SuppressWarnings("unchecked")
        List<String> feeShards = m.payload == null ? null : (List<String>) m.payload.get("feeShards");
        Coordinator.TransferResult r = coord.executeTransfer(m.from, m.to, m.amount, feeShards);
        if (!r.isOk()) {
            resp.ok = false;
            resp.error = r.error();
            return resp;
        }
        resp.ok = true;
        resp.txId = r.txId();
        resp.decision = r.decision();
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("totalMs", r.totalMs());
        p.put("phase1Ms", r.phase1Ms());
        p.put("phase2Ms", r.phase2Ms());
        resp.payload = p;
        return resp;
    }
}
