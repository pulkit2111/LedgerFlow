package io.ledgerflow.service;

import io.ledgerflow.exception.PaymentDeclined.Reason;
import io.ledgerflow.repository.RiskRepository;
import io.ledgerflow.repository.RiskRepository.*;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class RiskService {
    private final RiskRepository repo;
    private final long daily, large;
    private final int perMinute;

    public RiskService(RiskRepository repo,
            @Value("${ledgerflow.risk.daily-paise:10000000}") long daily,
            @Value("${ledgerflow.risk.large-paise:2500000}") long large,
            @Value("${ledgerflow.risk.per-minute:5}") int perMinute) {
        if (daily < 1 || large < 1 || perMinute < 1) throw new IllegalArgumentException("Positive risk thresholds required");
        this.repo=repo;
        this.daily=daily;
        this.large=large;
        this.perMinute=perMinute;
    }

    // Caller holds both wallet locks. Retried terminal attempts never reach this method.
    @Transactional(propagation=Propagation.MANDATORY)
    public Reason assess(UUID owner, UUID id, long amount) {
        var usage=repo.usage(owner);
        boolean overDay=amount > daily - usage.sentPaise();
        boolean overMinute=usage.lastMinute() >= perMinute;
        boolean high=amount >= large;
        boolean rapid=usage.lastMinute() >= 2;
        int score=overDay || overMinute ? 100 : (high ? 40 : 0) + (rapid ? 30 : 0);
        repo.save(new Check(id,usage.now(),score,high,rapid,overDay,overMinute));
        if (overDay) return Reason.DAILY_TRANSFER_LIMIT;
        return overMinute ? Reason.TRANSFER_FREQUENCY_LIMIT : null;
    }

    public record Summary(long dailyPaise, long largePaise, int perMinute, Usage usage, List<Event> flags) {}

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Summary summary(UUID owner) {
        return new Summary(daily,large,perMinute,repo.usage(owner),repo.recent(owner));
    }
}
