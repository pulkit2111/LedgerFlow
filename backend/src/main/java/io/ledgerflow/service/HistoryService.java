package io.ledgerflow.service;

import io.ledgerflow.dto.History.*;
import io.ledgerflow.exception.ApiProblem;
import io.ledgerflow.repository.HistoryRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class HistoryService {
    private final HistoryRepository history;

    public HistoryService(HistoryRepository history) {
        this.history = history;
    }

    public Page page(UUID owner, Query q) {
        if (q.page() < 0 || q.size() < 1 || q.size() > 100) {
            throw ApiProblem.invalid("Page starts at 0 and size must be between 1 and 100");
        }
        if (invalidDate(q.from()) || invalidDate(q.to())
                || (q.from() != null && q.to() != null && q.from().isAfter(q.to()))) {
            throw ApiProblem.invalid("Use an ordered date range with years 0001 to 9999");
        }
        Long min=q.minAmountPaise(), max=q.maxAmountPaise();
        if ((min != null && min < 0) || (max != null && max < 0)
                || (min != null && max != null && min > max)) {
            throw ApiProblem.invalid("Use a nonnegative, ordered amount range in paise");
        }
        if (q.reference() != null && !q.reference().matches("LF-[1-9][0-9]{0,17}")) {
            throw ApiProblem.invalid("Use a reference such as LF-10001");
        }
        return history.page(owner,q);
    }

    private boolean invalidDate(LocalDate date) {
        return date != null && (date.getYear() < 1 || date.getYear() > 9999);
    }

    public Item detail(UUID owner, UUID id) {
        return history.detail(owner,id);
    }

    public Item byKey(UUID owner, UUID key) {
        return history.byKey(owner,key);
    }

    public List<Entry> entries(UUID owner, UUID id) {
        Item item=history.detail(owner,id);
        if (!"COMPLETED".equals(item.status())) return List.of();
        return history.entries(owner,id);
    }
}
