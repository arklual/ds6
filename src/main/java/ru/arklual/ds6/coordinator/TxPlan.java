package ru.arklual.ds6.coordinator;

import ru.arklual.ds6.wal.WalEntry;

import java.util.ArrayList;
import java.util.List;

public final class TxPlan {

    private final List<WalEntry.PlanItem> items;

    public TxPlan(List<WalEntry.PlanItem> items) {
        this.items = List.copyOf(items);
    }

    public List<WalEntry.PlanItem> items() {
        return items;
    }

    public List<WalEntry.PlanItem> toPlanItems() {
        return new ArrayList<>(items);
    }
}
