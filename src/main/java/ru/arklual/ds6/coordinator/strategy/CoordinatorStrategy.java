package ru.arklual.ds6.coordinator.strategy;

import ru.arklual.ds6.network.Message;

public interface CoordinatorStrategy {

String type();

Message handle(Message m);
}
