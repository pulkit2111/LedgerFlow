package io.ledgerflow.monitoring;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class PaymentMetrics {
    private final MeterRegistry registry;

    public PaymentMetrics(MeterRegistry registry) {
        this.registry = registry;
        // Seed zeroes so a first payment can produce a rate between scrapes.
        for (String kind : List.of("DEPOSIT", "TRANSFER", "REFUND")) {
            for (String outcome : List.of("completed", "declined")) {
                registry.counter("ledgerflow.payments", "kind", kind, "outcome", outcome);
            }
        }
    }

    public void onSettlement(String kind, boolean completed) {
        var counter = registry.counter("ledgerflow.payments", "kind", kind,
                "outcome", completed ? "completed" : "declined");
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                counter.increment();
            }
        });
    }
}
