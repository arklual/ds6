package ru.arklual.ds6.coordinator.strategy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import ru.arklual.ds6.coordinator.Coordinator;
import ru.arklual.ds6.network.Message;
import ru.arklual.ds6.network.MessageTypes;

@Component
public class ArmCrashStrategy implements CoordinatorStrategy {

    private static final Logger log = LoggerFactory.getLogger(ArmCrashStrategy.class);
    private final Coordinator coord;

    public ArmCrashStrategy(Coordinator coord) {
        this.coord = coord;
    }

    @Override public String type() { return MessageTypes.CLIENT_ARM_CRASH; }

    @Override public Message handle(Message m) {
        Message resp = Message.of(MessageTypes.RESPONSE);
        if ("coord".equals(m.component)) {
            coord.crashController().arm(m.hook);
            log.info("Coordinator armed crash hook: {}", m.hook);
            resp.ok = true;
        } else if (coord.shards().containsKey(m.component)) {
            Message proxy = Message.of(MessageTypes.ADMIN_ARM_CRASH);
            proxy.hook = m.hook;
            Message r = coord.proxyToShard(m.component, proxy);
            resp.ok = r.ok;
            resp.error = r.error;
        } else {
            resp.ok = false;
            resp.error = "Unknown component: " + m.component;
        }
        return resp;
    }
}
