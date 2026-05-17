package ru.arklual.ds6;

import org.junit.jupiter.api.Test;
import ru.arklual.ds6.common.Op;
import ru.arklual.ds6.common.ShardRouter;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class Ds6ApplicationTests {

    @Test
    void opParsesAndRoundtrips() {
        Op op = Op.parse("DEBIT alice 100");
        assertEquals(Op.Kind.DEBIT, op.kind());
        assertEquals("alice", op.account());
        assertEquals(100L, op.amount());
        assertEquals("DEBIT alice 100", op.format());
    }

    @Test
    void opRejectsNonPositiveAmount() {
        assertThrows(IllegalArgumentException.class, () -> Op.parse("DEBIT alice 0"));
        assertThrows(IllegalArgumentException.class, () -> Op.parse("DEBIT alice -5"));
    }

    @Test
    void shardRouterIsStableAndDistributesDemoAccounts() {
        ShardRouter r = new ShardRouter(Map.of(
                "shardA", "x:1", "shardB", "x:2", "shardC", "x:3"));
        String a = r.shardFor("alice");
        String b = r.shardFor("bob");
        String e = r.shardFor("eve");
        assertNotEquals(a, b);
        assertNotEquals(b, e);
        assertNotEquals(a, e);
        assertEquals(a, r.shardFor("alice"));
    }
}
